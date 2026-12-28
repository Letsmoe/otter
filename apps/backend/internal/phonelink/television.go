package phonelink

import (
	"bufio"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/netip"
	"slices"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/Letsmoe/otter/internal/vpn"
)

const (
	statusTimeout = 2 * time.Second
	// statusLifetime is how long a status is reused: it is asked for before every stream request.
	statusLifetime = 3 * time.Second
	// tunnelTimeout covers the phone's own 30 s to reach the site.
	tunnelTimeout = 35 * time.Second
)

var (
	// ErrPhoneUnreachable means the phone is away, off, or Otter doesn't run on it.
	ErrPhoneUnreachable = errors.New("your phone can't be reached: check that Otter runs on it and both are on the same Wi-Fi")
	errNoPhone          = errors.New("no phone is paired")
	errOutdated         = errors.New("the phone started a new epoch")
)

// Phone is the paired phone as the TV shows it.
type Phone struct {
	Name      string
	Enabled   bool
	Reachable bool
}

// phoneStatus is the phone's last answer, or that it gave none.
type phoneStatus struct {
	at        time.Time
	reachable bool
	address   string
	epoch     string
	vpn       vpn.Status
}

// televisionSide sends a TV's connections through its phone.
type televisionSide struct {
	service *Service

	// asking lets one caller ask the phone while the others wait for its answer.
	asking sync.Mutex
	mutex  sync.Mutex
	last   phoneStatus
	// Kept apart from last, which is replaced when the phone goes away.
	lastSearch time.Time
	// signIn is the last attempt to sign in through the phone; nil without one.
	signIn *signInAttempt
	// Replaced by tests, which neither wait long nor search the real network.
	signInInterval time.Duration
	localAddresses func() []netip.Addr
}

func newTelevisionSide(service *Service) *televisionSide {
	return &televisionSide{service: service, signInInterval: 2 * time.Second, localAddresses: vpn.LocalAddresses}
}

// Active implements vpn.Relay.
func (service *Service) Active() bool {
	service.mutex.Lock()
	defer service.mutex.Unlock()
	return service.stored.Phone != nil && service.stored.Phone.Enabled
}

// Status implements vpn.Relay: how the phone's traffic leaves; an unreachable phone has no VPN.
func (service *Service) Status() vpn.Status {
	return service.television.status().vpn
}

// Phone is the phone this TV is paired with, or nil.
func (service *Service) Phone() *Phone {
	paired := service.current().Phone
	if paired == nil {
		return nil
	}
	return &Phone{Name: paired.Name, Enabled: paired.Enabled, Reachable: service.television.status().reachable}
}

// SetEnabled turns streaming through the paired phone on or off.
func (service *Service) SetEnabled(ctx context.Context, enabled bool) error {
	if service.current().Phone == nil {
		return errNoPhone
	}
	return service.change(ctx, func(next *pairings) {
		if next.Phone != nil {
			next.Phone.Enabled = enabled
		}
	})
}

// ForgetPhone ends the pairing on the TV.
func (service *Service) ForgetPhone(ctx context.Context) error {
	if err := service.change(ctx, func(next *pairings) { next.Phone = nil }); err != nil {
		return err
	}
	service.television.forget()
	return nil
}

// forget drops what is known about the phone, e.g. after pairing another one.
func (television *televisionSide) forget() {
	television.mutex.Lock()
	defer television.mutex.Unlock()
	television.last = phoneStatus{}
	television.lastSearch = time.Time{}
	television.cancelSignInLocked()
}

func (television *televisionSide) lastStatus() phoneStatus {
	television.mutex.Lock()
	defer television.mutex.Unlock()
	return television.last
}

func (television *televisionSide) setStatus(status phoneStatus) {
	status.at = time.Now()
	television.mutex.Lock()
	defer television.mutex.Unlock()
	television.last = status
}

// status is the phone's answer from the last seconds, or a fresh one.
func (television *televisionSide) status() phoneStatus {
	television.asking.Lock()
	defer television.asking.Unlock()
	last := television.lastStatus()
	if time.Since(last.at) < statusLifetime {
		return last
	}
	return television.refresh(last.address)
}

// refresh asks the phone where it was last, then at its other known addresses,
// then looks for it on the home network.
func (television *televisionSide) refresh(lastAddress string) phoneStatus {
	phone := television.service.current().Phone
	if phone == nil {
		return phoneStatus{}
	}
	addresses := phone.Addresses
	if lastAddress != "" {
		addresses = append([]string{lastAddress}, slices.DeleteFunc(addresses, func(address string) bool { return address == lastAddress })...)
	}
	status := askFirst(*phone, addresses)
	if !status.reachable && television.maySearch() {
		status = television.search(*phone)
	}
	television.setStatus(status)
	return status
}

// askFirst asks every address at once and returns the first genuine answer.
func askFirst(phone phoneRecord, addresses []string) phoneStatus {
	ctx, cancel := context.WithTimeout(context.Background(), statusTimeout)
	defer cancel()
	answers := make(chan phoneStatus, len(addresses))
	for _, address := range addresses {
		go func() {
			status, err := askStatus(ctx, phone, address)
			if err != nil {
				status = phoneStatus{}
			}
			answers <- status
		}()
	}
	for range addresses {
		if status := <-answers; status.reachable {
			return status
		}
	}
	return phoneStatus{}
}

// lanClient talks to the phone directly, never through a proxy.
var lanClient = &http.Client{Transport: &http.Transport{
	Proxy:           nil,
	IdleConnTimeout: 30 * time.Second,
}}

func askStatus(ctx context.Context, phone phoneRecord, address string) (phoneStatus, error) {
	request, err := http.NewRequestWithContext(ctx, http.MethodGet, "http://"+address+statusPath, nil)
	if err != nil {
		return phoneStatus{}, err
	}
	nonce := randomText(idBytes)
	request.Header.Set(headerTelevision, phone.ID)
	request.Header.Set(headerNonce, nonce)
	response, err := lanClient.Do(request)
	if err != nil {
		return phoneStatus{}, err
	}
	defer response.Body.Close()
	if response.StatusCode != http.StatusOK {
		return phoneStatus{}, fmt.Errorf("the phone answered %s", response.Status)
	}
	var answer statusAnswer
	if err := json.NewDecoder(io.LimitReader(response.Body, maxPairBodyBytes)).Decode(&answer); err != nil {
		return phoneStatus{}, err
	}
	if !signatureMatches(answer.Signature, phone.Key, answer.signedParts(nonce)...) {
		return phoneStatus{}, errors.New("the answer is not from the paired phone")
	}
	return phoneStatus{
		reachable: true,
		address:   address,
		epoch:     answer.Epoch,
		vpn:       vpn.Status{Connected: answer.Connected, Bypassed: answer.Bypassed},
	}, nil
}

// DialContext implements vpn.Relay: a connection to address that leaves from the phone.
func (service *Service) DialContext(ctx context.Context, network, address string, requireVPN bool) (net.Conn, error) {
	if !strings.HasPrefix(network, "tcp") {
		return nil, fmt.Errorf("%s connections can't go through the phone", network)
	}
	phone := service.current().Phone
	if phone == nil {
		return nil, errNoPhone
	}
	status := service.television.status()
	if !status.reachable {
		return nil, ErrPhoneUnreachable
	}
	connection, err := openTunnel(ctx, *phone, status, address, requireVPN)
	if !errors.Is(err, errOutdated) {
		return connection, err
	}
	status = service.television.askAgain()
	if !status.reachable {
		return nil, ErrPhoneUnreachable
	}
	return openTunnel(ctx, *phone, status, address, requireVPN)
}

// askAgain asks the phone right now, for its new epoch.
func (television *televisionSide) askAgain() phoneStatus {
	television.asking.Lock()
	defer television.asking.Unlock()
	return television.refresh(television.lastStatus().address)
}

func openTunnel(ctx context.Context, phone phoneRecord, status phoneStatus, target string, requireVPN bool) (net.Conn, error) {
	ctx, cancel := context.WithTimeout(ctx, tunnelTimeout)
	defer cancel()
	dialer := net.Dialer{Timeout: statusTimeout, KeepAlive: 30 * time.Second}
	connection, err := dialer.DialContext(ctx, "tcp", status.address)
	if err != nil {
		return nil, fmt.Errorf("%w (%v)", ErrPhoneUnreachable, err)
	}
	// Reading ignores ctx; closing the connection ends it.
	stopWatching := context.AfterFunc(ctx, func() { connection.Close() })
	tunnelled, err := requestTunnel(connection, phone, status, target, requireVPN)
	if !stopWatching() && err == nil {
		err = ctx.Err()
	}
	if err != nil {
		connection.Close()
		return nil, err
	}
	return tunnelled, nil
}

func requestTunnel(connection net.Conn, phone phoneRecord, status phoneStatus, target string, requireVPN bool) (net.Conn, error) {
	request, err := http.NewRequest(http.MethodGet, "http://"+status.address+tunnelPath, nil)
	if err != nil {
		return nil, err
	}
	nonce := randomText(idBytes)
	request.Header.Set("Connection", "Upgrade")
	request.Header.Set("Upgrade", tunnelProtocol)
	request.Header.Set(headerTelevision, phone.ID)
	request.Header.Set(headerEpoch, status.epoch)
	request.Header.Set(headerNonce, nonce)
	request.Header.Set(headerTarget, target)
	request.Header.Set(headerRequireVPN, strconv.FormatBool(requireVPN))
	request.Header.Set(headerSignature, sign(phone.Key, tunnelParts(request.Header)...))
	if err := request.Write(connection); err != nil {
		return nil, err
	}
	reader := bufio.NewReader(connection)
	response, err := http.ReadResponse(reader, request)
	if err != nil {
		return nil, err
	}
	if response.StatusCode != http.StatusSwitchingProtocols {
		defer response.Body.Close()
		return nil, refusal(response)
	}
	if !signatureMatches(response.Header.Get(headerSignature), phone.Key, "opened", nonce) {
		return nil, errors.New("the answer is not from the paired phone")
	}
	return &bufferedConnection{Conn: connection, reader: reader}, nil
}

func refusal(response *http.Response) error {
	reason, _ := io.ReadAll(io.LimitReader(response.Body, 1<<10))
	switch response.StatusCode {
	case http.StatusPreconditionFailed:
		return errOutdated
	case http.StatusServiceUnavailable:
		return vpn.ErrBypassed
	}
	return fmt.Errorf("through the phone: %s", strings.TrimSpace(string(reason)))
}

// bufferedConnection first reads what arrived together with the phone's answer.
type bufferedConnection struct {
	net.Conn
	reader *bufio.Reader
}

func (connection *bufferedConnection) Read(buffer []byte) (int, error) {
	return connection.reader.Read(buffer)
}
