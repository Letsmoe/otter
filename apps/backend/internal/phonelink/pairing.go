package phonelink

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"log"
	"net"
	"net/http"
	"slices"
	"strings"
	"time"
)

// offerLifetime is how long a shown QR code can be scanned.
const offerLifetime = 10 * time.Minute

const maxPairBodyBytes = 16 << 10

var (
	errNoNetwork = errors.New("connect this TV to your home network first")
	// Only the Android apps open the LAN port.
	errNoLANPort     = errors.New("pairing needs the Otter app: this server has no LAN port")
	errAlreadyPaired = errors.New("this phone is already paired with that TV")
)

// offeredLink is a link the TV shows until a phone answers it.
type offeredLink struct {
	link    pairingLink
	expires time.Time
}

// pairRequest is the phone's answer to a scanned link. It is signed with the
// link's key, which it doesn't contain.
type pairRequest struct {
	ID        string   `json:"id"`
	Name      string   `json:"name"`
	Addresses []string `json:"addresses"`
	Signature string   `json:"signature"`
}

func (request pairRequest) signedParts() []string {
	return []string{"pair", request.ID, request.Name, strings.Join(request.Addresses, ",")}
}

// OfferPairing starts pairing on a TV and returns the link to show as a QR
// code. It replaces an earlier link; the first phone to answer uses it up.
func (service *Service) OfferPairing() (string, error) {
	if service.lanPort == "" {
		return "", errNoLANPort
	}
	addresses := service.localAddresses()
	if len(addresses) == 0 {
		return "", errNoNetwork
	}
	link := newPairingLink(service.deviceName, addresses)
	service.mutex.Lock()
	defer service.mutex.Unlock()
	service.offered = &offeredLink{link: link, expires: time.Now().Add(offerLifetime)}
	return link.String(), nil
}

// handlePair is the TV's side of a scan: the phone introduces itself.
func (service *Service) handlePair(writer http.ResponseWriter, request *http.Request) {
	var answer pairRequest
	if err := json.NewDecoder(io.LimitReader(request.Body, maxPairBodyBytes)).Decode(&answer); err != nil {
		http.Error(writer, "invalid request", http.StatusBadRequest)
		return
	}
	link, accepted := service.takeOffer(answer)
	if !accepted {
		http.Error(writer, "this code is no longer valid", http.StatusForbidden)
		return
	}
	phone := phoneRecord{ID: link.id, Name: answer.Name, Key: link.key, Addresses: service.phoneAddresses(answer, request), Enabled: true}
	if err := service.change(request.Context(), func(next *pairings) { next.Phone = &phone }); err != nil {
		log.Printf("phonelink: %v", err)
		http.Error(writer, "saving the pairing failed", http.StatusInternalServerError)
		return
	}
	service.television.forget()
	service.signInAfterPairing(request.Context())
	writer.WriteHeader(http.StatusNoContent)
}

// signInAfterPairing lets one scan set up both streaming and sync.
func (service *Service) signInAfterPairing(ctx context.Context) {
	if service.account == nil {
		return
	}
	if err := service.SignInThroughPhone(ctx); err != nil {
		log.Printf("phonelink: signing in after pairing: %v", err)
	}
}

// takeOffer returns the shown link when answer proves knowing its key, and uses it up.
func (service *Service) takeOffer(answer pairRequest) (pairingLink, bool) {
	service.mutex.Lock()
	defer service.mutex.Unlock()
	offered := service.offered
	if offered == nil || time.Now().After(offered.expires) || answer.ID != offered.link.id {
		return pairingLink{}, false
	}
	if !signatureMatches(answer.Signature, offered.link.key, answer.signedParts()...) {
		return pairingLink{}, false
	}
	service.offered = nil
	return offered.link, true
}

// phoneAddresses are the addresses the phone named and the one it called from.
func (service *Service) phoneAddresses(answer pairRequest, request *http.Request) []string {
	addresses := homeAddresses(answer.Addresses)
	host, _, err := net.SplitHostPort(request.RemoteAddr)
	if err != nil {
		return addresses
	}
	caller := net.JoinHostPort(host, service.lanPort)
	if slices.Contains(addresses, caller) {
		return addresses
	}
	return append(addresses, homeAddresses([]string{caller})...)
}

// PairAnswer is what the phone app posts to one of URLs, over the home network, to finish pairing.
type PairAnswer struct {
	Television Television
	URLs       []string
	Body       string
}

// AcceptPairing is the phone's side of a scan: it stores the TV and returns
// the answer to send it. The app sends it, as only the app can reach the home
// network around a VPN that captures it; when the TV refuses, call Unpair.
func (service *Service) AcceptPairing(ctx context.Context, scanned string) (PairAnswer, error) {
	if service.lanPort == "" {
		return PairAnswer{}, errNoLANPort
	}
	link, err := parsePairingLink(scanned)
	if err != nil {
		return PairAnswer{}, err
	}
	// The TV refuses a used code, after which the app would unpair the working TV.
	if service.phone.isPaired(link.id) {
		return PairAnswer{}, errAlreadyPaired
	}
	request := pairRequest{ID: link.id, Name: service.deviceName, Addresses: service.localAddresses()}
	request.Signature = sign(link.key, request.signedParts()...)
	body, err := json.Marshal(request)
	if err != nil {
		return PairAnswer{}, err
	}
	television := Television{ID: link.id, Name: link.name, Key: link.key, PairedAt: time.Now().UTC()}
	err = service.change(ctx, func(next *pairings) {
		next.Televisions = append(next.Televisions, television)
	})
	if err != nil {
		return PairAnswer{}, err
	}
	answer := PairAnswer{Television: television, Body: string(body)}
	for _, address := range link.addresses {
		answer.URLs = append(answer.URLs, "http://"+address+pairPath)
	}
	return answer, nil
}

// Televisions are the TVs paired with this phone, oldest first.
func (service *Service) Televisions() []Television {
	return service.current().Televisions
}

// Unpair removes a TV from this phone and cuts its open connections.
func (service *Service) Unpair(ctx context.Context, televisionID string) error {
	err := service.change(ctx, func(next *pairings) {
		next.Televisions = withoutTelevision(next.Televisions, televisionID)
	})
	if err != nil {
		return err
	}
	service.phone.closeTunnels(televisionID)
	service.phone.forgetSignIn(televisionID)
	return nil
}

func withoutTelevision(televisions []Television, id string) []Television {
	return slices.DeleteFunc(televisions, func(television Television) bool { return television.ID == id })
}
