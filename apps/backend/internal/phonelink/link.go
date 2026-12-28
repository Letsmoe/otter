// Package phonelink pairs a TV with a phone, so the TV's connections to
// streaming sites leave from the phone, and with it through the phone's VPN.
//
// The TV shows a link as a QR code. It holds a random key, which never crosses
// the network: both sides prove they know it with an HMAC over each message.
// Once paired, the TV opens one tunnel per connection on the phone's LAN port:
// a request naming the site, after which the bytes pass both ways untouched.
//
// Both sides are this package: a Service is a TV when it has a phone, and a
// phone when it has televisions.
package phonelink

import (
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"errors"
	"net/netip"
	"net/url"
	"strings"
)

// RoutePrefix is where the LAN port serves Handler.
const RoutePrefix = "/api/phone/"

const (
	pairPath   = RoutePrefix + "pair"
	statusPath = RoutePrefix + "status"
	tunnelPath = RoutePrefix + "tunnel"
)

// linkPage opens in the phone app (an Android App Link). The pairing sits in
// the fragment, which a browser never sends to the site.
const linkPage = "https://otter.letsmoe.com/pair/"

const (
	keyBytes = 32
	idBytes  = 16
)

var errInvalidLink = errors.New("this is not a pairing code from Otter on a TV")

// pairingLink is what the TV's QR code says.
type pairingLink struct {
	id        string
	key       []byte
	name      string
	addresses []string
}

func newPairingLink(name string, addresses []string) pairingLink {
	return pairingLink{id: randomText(idBytes), key: randomBytes(keyBytes), name: name, addresses: addresses}
}

func (link pairingLink) String() string {
	values := url.Values{
		"i": {link.id},
		"k": {base64.RawURLEncoding.EncodeToString(link.key)},
		"n": {link.name},
		"a": {strings.Join(link.addresses, ",")},
	}
	return linkPage + "#" + values.Encode()
}

func parsePairingLink(text string) (pairingLink, error) {
	fragment, found := strings.CutPrefix(text, linkPage+"#")
	if !found {
		return pairingLink{}, errInvalidLink
	}
	values, err := url.ParseQuery(fragment)
	if err != nil {
		return pairingLink{}, errInvalidLink
	}
	key, err := base64.RawURLEncoding.DecodeString(values.Get("k"))
	if err != nil || len(key) != keyBytes || values.Get("i") == "" {
		return pairingLink{}, errInvalidLink
	}
	addresses := homeAddresses(strings.Split(values.Get("a"), ","))
	if len(addresses) == 0 {
		return pairingLink{}, errInvalidLink
	}
	return pairingLink{id: values.Get("i"), key: key, name: values.Get("n"), addresses: addresses}, nil
}

// homeAddresses keeps the "ip:port" entries inside a home network: a link or
// a pairing request must not point the other device at the internet.
func homeAddresses(candidates []string) []string {
	var kept []string
	for _, candidate := range candidates {
		address, err := netip.ParseAddrPort(candidate)
		if err == nil && address.Addr().Unmap().IsPrivate() {
			kept = append(kept, candidate)
		}
	}
	return kept
}

// sign authenticates a message's parts; escaping keeps the line breaks between them unambiguous.
func sign(key []byte, parts ...string) string {
	mac := hmac.New(sha256.New, key)
	for _, part := range parts {
		mac.Write([]byte(url.QueryEscape(part)))
		mac.Write([]byte{'\n'})
	}
	return base64.RawURLEncoding.EncodeToString(mac.Sum(nil))
}

func signatureMatches(signature string, key []byte, parts ...string) bool {
	return hmac.Equal([]byte(signature), []byte(sign(key, parts...)))
}

func randomBytes(count int) []byte {
	// crypto/rand.Read never fails (it aborts the program instead).
	bytes := make([]byte, count)
	_, _ = rand.Read(bytes)
	return bytes
}

func randomText(count int) string {
	return base64.RawURLEncoding.EncodeToString(randomBytes(count))
}
