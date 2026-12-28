package phonelink

import (
	"bufio"
	"context"
	"encoding/json"
	"errors"
	"io"
	"log"
	"net"
	"net/http"
	"strconv"
	"sync"

	"github.com/Letsmoe/otter/internal/vpn"
)

const (
	headerTelevision = "X-Otter-Television"
	headerEpoch      = "X-Otter-Epoch"
	headerNonce      = "X-Otter-Nonce"
	headerTarget     = "X-Otter-Target"
	headerRequireVPN = "X-Otter-Require-Vpn"
	headerSignature  = "X-Otter-Signature"
)

const tunnelProtocol = "otter-tunnel"

// maxNonces is how many tunnels one epoch serves before its nonces are forgotten and a new one starts.
const maxNonces = 10_000

const maxNonceLength = 64

// statusAnswer tells a TV how the phone's traffic leaves. The epoch goes into
// every tunnel request's signature, so a recorded request can't be replayed.
type statusAnswer struct {
	Epoch     string `json:"epoch"`
	Connected bool   `json:"connected"`
	Bypassed  bool   `json:"bypassed"`
	Signature string `json:"signature"`
}

func (answer statusAnswer) signedParts(nonce string) []string {
	return []string{"status", nonce, answer.Epoch, strconv.FormatBool(answer.Connected), strconv.FormatBool(answer.Bypassed)}
}

// phoneSide serves the paired TVs.
type phoneSide struct {
	service *Service
	// Replaced by tests.
	dial   func(ctx context.Context, network, address string, requireVPN bool) (net.Conn, error)
	status func() vpn.Status

	mutex   sync.Mutex
	epoch   string
	nonces  map[string]bool
	tunnels map[*tunnel]bool
	// streaming is told whenever the number of open tunnels turns to or from zero.
	streaming *latest[bool]
	// signIns are the last questions of the TVs, by their ID; offers is told of every change.
	signIns map[string]askedSignIn
	offers  *latest[*SignInOffer]
}

// tunnel is one connection of a TV to a site.
type tunnel struct {
	televisionID string
	television   net.Conn
	site         net.Conn
}

func (open *tunnel) close() {
	open.television.Close()
	open.site.Close()
}

func newPhoneSide(service *Service) *phoneSide {
	return &phoneSide{
		service:   service,
		dial:      vpn.DialPublic,
		status:    vpn.CheckDevice,
		epoch:     randomText(idBytes),
		nonces:    map[string]bool{},
		tunnels:   map[*tunnel]bool{},
		streaming: newLatest[bool](),
		signIns:   map[string]askedSignIn{},
		offers:    newLatest[*SignInOffer](),
	}
}

func (phone *phoneSide) television(request *http.Request) (Television, bool) {
	id := request.Header.Get(headerTelevision)
	for _, television := range phone.service.Televisions() {
		if television.ID == id {
			return television, true
		}
	}
	return Television{}, false
}

func (phone *phoneSide) handleStatus(writer http.ResponseWriter, request *http.Request) {
	television, paired := phone.television(request)
	nonce := request.Header.Get(headerNonce)
	if !paired || nonce == "" || len(nonce) > maxNonceLength {
		http.Error(writer, "not paired", http.StatusForbidden)
		return
	}
	status := phone.status()
	answer := statusAnswer{Epoch: phone.currentEpoch(), Connected: status.Connected, Bypassed: status.Bypassed}
	answer.Signature = sign(television.Key, answer.signedParts(nonce)...)
	writer.Header().Set("Content-Type", "application/json")
	_ = json.NewEncoder(writer).Encode(answer)
}

func (phone *phoneSide) currentEpoch() string {
	phone.mutex.Lock()
	defer phone.mutex.Unlock()
	return phone.epoch
}

// tunnelParts is what a tunnel request's signature covers.
func tunnelParts(header http.Header) []string {
	return []string{"tunnel", header.Get(headerEpoch), header.Get(headerNonce), header.Get(headerTarget), header.Get(headerRequireVPN)}
}

func (phone *phoneSide) handleTunnel(writer http.ResponseWriter, request *http.Request) {
	television, paired := phone.television(request)
	if !paired || !signatureMatches(request.Header.Get(headerSignature), television.Key, tunnelParts(request.Header)...) {
		http.Error(writer, "not paired", http.StatusForbidden)
		return
	}
	nonce := request.Header.Get(headerNonce)
	if !phone.useNonce(request.Header.Get(headerEpoch), nonce) {
		// The TV asks for the new epoch and tries again.
		http.Error(writer, "outdated request", http.StatusPreconditionFailed)
		return
	}
	requireVPN := request.Header.Get(headerRequireVPN) == "true"
	site, err := phone.dial(request.Context(), "tcp", request.Header.Get(headerTarget), requireVPN)
	if err != nil {
		refuseTunnel(writer, err)
		return
	}
	phone.carry(writer, television, site, sign(television.Key, "opened", nonce))
}

func refuseTunnel(writer http.ResponseWriter, err error) {
	if errors.Is(err, vpn.ErrBypassed) {
		http.Error(writer, "no VPN on the phone", http.StatusServiceUnavailable)
		return
	}
	http.Error(writer, err.Error(), http.StatusBadGateway)
}

// useNonce accepts each nonce once per epoch.
func (phone *phoneSide) useNonce(epoch, nonce string) bool {
	phone.mutex.Lock()
	defer phone.mutex.Unlock()
	if epoch != phone.epoch || nonce == "" || len(nonce) > maxNonceLength || phone.nonces[nonce] {
		return false
	}
	phone.nonces[nonce] = true
	if len(phone.nonces) >= maxNonces {
		phone.epoch = randomText(idBytes)
		phone.nonces = map[string]bool{}
	}
	return true
}

// carry takes the request's connection over and passes bytes until one side closes.
func (phone *phoneSide) carry(writer http.ResponseWriter, television Television, site net.Conn, signature string) {
	connection, buffered, err := http.NewResponseController(writer).Hijack()
	if err != nil {
		site.Close()
		log.Printf("phonelink: taking over a connection: %v", err)
		http.Error(writer, "tunnels are not available", http.StatusInternalServerError)
		return
	}
	open := &tunnel{televisionID: television.ID, television: connection, site: site}
	phone.add(open)
	defer phone.remove(open)
	defer open.close()
	// Unpaired while the site was being dialed: closeTunnels didn't know this one yet.
	if !phone.isPaired(television.ID) {
		return
	}
	_, err = io.WriteString(connection, "HTTP/1.1 101 Switching Protocols\r\nConnection: Upgrade\r\nUpgrade: "+tunnelProtocol+
		"\r\n"+headerSignature+": "+signature+"\r\n\r\n")
	if err != nil {
		return
	}
	passBothWays(connection, buffered.Reader, site)
}

func (phone *phoneSide) isPaired(televisionID string) bool {
	for _, television := range phone.service.Televisions() {
		if television.ID == televisionID {
			return true
		}
	}
	return false
}

// passBothWays returns when either direction ends; the caller closes both.
func passBothWays(television net.Conn, fromTelevision *bufio.Reader, site net.Conn) {
	ended := make(chan struct{}, 2)
	go func() {
		_, _ = io.Copy(site, fromTelevision)
		ended <- struct{}{}
	}()
	go func() {
		_, _ = io.Copy(television, site)
		ended <- struct{}{}
	}()
	<-ended
}

func (phone *phoneSide) add(open *tunnel) {
	phone.mutex.Lock()
	defer phone.mutex.Unlock()
	phone.tunnels[open] = true
	if len(phone.tunnels) == 1 {
		phone.streaming.tell(true)
	}
}

func (phone *phoneSide) remove(open *tunnel) {
	phone.mutex.Lock()
	defer phone.mutex.Unlock()
	delete(phone.tunnels, open)
	if len(phone.tunnels) == 0 {
		phone.streaming.tell(false)
	}
}

func (phone *phoneSide) closeTunnels(televisionID string) {
	phone.mutex.Lock()
	defer phone.mutex.Unlock()
	for open := range phone.tunnels {
		if open.televisionID == televisionID {
			open.close()
		}
	}
}

// Streaming tells whether a TV streams through this phone, now and on every change until ctx ends.
func (service *Service) Streaming(ctx context.Context) <-chan bool {
	phone := service.phone
	phone.mutex.Lock()
	defer phone.mutex.Unlock()
	return phone.streaming.listen(ctx, len(phone.tunnels) > 0)
}
