package phonelink

import (
	"context"
	"errors"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"net/netip"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"github.com/Letsmoe/otter/internal/db"
	"github.com/Letsmoe/otter/internal/secrets"
	"github.com/Letsmoe/otter/internal/vpn"
)

const homeCaller = "192.168.1.30:50000"

func newDevice(t *testing.T, name string) *Service {
	t.Helper()
	database, err := db.Open(t.Context(), filepath.Join(t.TempDir(), "otter.db"))
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { database.Close() })
	box, err := secrets.New(randomBytes(32))
	if err != nil {
		t.Fatal(err)
	}
	service, err := NewService(t.Context(), database, box, name, "47834")
	if err != nil {
		t.Fatal(err)
	}
	// No test searches the real network.
	service.television.localAddresses = func() []netip.Addr { return nil }
	return service
}

// offer shows a link on television, as if it were at home on 192.168.1.40.
func offer(television *Service) string {
	link := newPairingLink(television.deviceName, []string{"192.168.1.40:47834"})
	television.offered = &offeredLink{link: link, expires: time.Now().Add(time.Minute)}
	return link.String()
}

func postPairing(television *Service, body string) int {
	request := httptest.NewRequest(http.MethodPost, pairPath, strings.NewReader(body))
	request.RemoteAddr = homeCaller
	recorder := httptest.NewRecorder()
	television.Handler().ServeHTTP(recorder, request)
	return recorder.Code
}

// household is a TV paired with a phone whose LAN port really listens.
type household struct {
	television *Service
	phone      *Service
	phonePort  *httptest.Server
	id         string
}

func pairedHousehold(t *testing.T) household {
	t.Helper()
	television, phone := newDevice(t, "Living room"), newDevice(t, "Pixel")
	answer, err := phone.AcceptPairing(t.Context(), offer(television))
	if err != nil {
		t.Fatal(err)
	}
	if code := postPairing(television, answer.Body); code != http.StatusNoContent {
		t.Fatalf("pairing answered %d", code)
	}
	phone.phone.status = func() vpn.Status { return vpn.Status{Connected: true} }
	phone.phone.dial = func(ctx context.Context, network, address string, _ bool) (net.Conn, error) {
		return (&net.Dialer{}).DialContext(ctx, network, address)
	}
	phonePort := httptest.NewServer(phone.Handler())
	t.Cleanup(phonePort.Close)
	television.stored.Phone.Addresses = []string{phonePort.Listener.Addr().String()}
	return household{television: television, phone: phone, phonePort: phonePort, id: answer.Television.ID}
}

func siteClient(television *Service, requireVPN bool) *http.Client {
	return &http.Client{Transport: &http.Transport{
		DisableKeepAlives: true,
		DialContext: func(ctx context.Context, network, address string) (net.Conn, error) {
			return television.DialContext(ctx, network, address, requireVPN)
		},
	}}
}

func newSite(t *testing.T) *httptest.Server {
	t.Helper()
	site := httptest.NewServer(http.HandlerFunc(func(writer http.ResponseWriter, _ *http.Request) {
		_, _ = io.WriteString(writer, strings.Repeat("film", 100_000))
	}))
	t.Cleanup(site.Close)
	return site
}

func TestThePairedTVReachesASiteThroughThePhone(t *testing.T) {
	home := pairedHousehold(t)
	response, err := siteClient(home.television, true).Get(newSite(t).URL)
	if err != nil {
		t.Fatal(err)
	}
	defer response.Body.Close()
	body, err := io.ReadAll(response.Body)
	if err != nil || len(body) != 400_000 {
		t.Fatalf("read %d bytes, %v", len(body), err)
	}
	if !home.television.Active() || !home.television.Status().Connected {
		t.Fatal("the TV doesn't use the phone's VPN")
	}
	if name := home.television.Phone().Name; name != "Pixel" {
		t.Fatalf("phone name = %q", name)
	}
}

func TestTheLinkKeyNeverCrossesTheNetwork(t *testing.T) {
	television, phone := newDevice(t, "TV"), newDevice(t, "Phone")
	link := offer(television)
	answer, err := phone.AcceptPairing(t.Context(), link)
	if err != nil {
		t.Fatal(err)
	}
	parsed, _ := parsePairingLink(link)
	if strings.Contains(answer.Body, sign(parsed.key)) || strings.Contains(link, answer.Body) {
		t.Fatal("the answer gives the key away")
	}
	_, key, _ := strings.Cut(link, "k=")
	key, _, _ = strings.Cut(key, "&")
	if strings.Contains(answer.Body, key) {
		t.Fatal("the answer contains the key")
	}
}

func TestAScannedCodeWorksOnce(t *testing.T) {
	television, phone := newDevice(t, "TV"), newDevice(t, "Phone")
	answer, err := phone.AcceptPairing(t.Context(), offer(television))
	if err != nil {
		t.Fatal(err)
	}
	if code := postPairing(television, answer.Body); code != http.StatusNoContent {
		t.Fatalf("first answer: %d", code)
	}
	if code := postPairing(television, answer.Body); code != http.StatusForbidden {
		t.Fatalf("second answer: %d", code)
	}
}

func TestScanningTheSameCodeAgainKeepsThePairing(t *testing.T) {
	television, phone := newDevice(t, "TV"), newDevice(t, "Phone")
	link := offer(television)
	if _, err := phone.AcceptPairing(t.Context(), link); err != nil {
		t.Fatal(err)
	}
	if _, err := phone.AcceptPairing(t.Context(), link); !errors.Is(err, errAlreadyPaired) {
		t.Fatalf("second scan: %v", err)
	}
	if len(phone.Televisions()) != 1 {
		t.Fatalf("%d TVs are paired", len(phone.Televisions()))
	}
}

func TestAnExpiredOrForgedAnswerIsRefused(t *testing.T) {
	television, phone := newDevice(t, "TV"), newDevice(t, "Phone")
	answer, err := phone.AcceptPairing(t.Context(), offer(television))
	if err != nil {
		t.Fatal(err)
	}
	if code := postPairing(television, strings.Replace(answer.Body, "Phone", "Thief", 1)); code != http.StatusForbidden {
		t.Fatalf("forged answer: %d", code)
	}
	television.offered.expires = time.Now().Add(-time.Second)
	if code := postPairing(television, answer.Body); code != http.StatusForbidden {
		t.Fatalf("expired answer: %d", code)
	}
	if television.Phone() != nil {
		t.Fatal("the TV paired anyway")
	}
}

func TestOtherLinksAreNotPairingCodes(t *testing.T) {
	phone := newDevice(t, "Phone")
	outside := newPairingLink("TV", []string{"203.0.113.9:80"}).String()
	for _, link := range []string{"", "https://example.com/pair/#i=1", linkPage + "#i=1&k=short&a=192.168.1.4:1", outside} {
		if _, err := phone.AcceptPairing(t.Context(), link); err == nil {
			t.Errorf("%q was accepted", link)
		}
	}
	if len(phone.Televisions()) != 0 {
		t.Fatal("a TV was stored")
	}
}

func TestARecordedTunnelRequestCannotBeReplayed(t *testing.T) {
	phone := newDevice(t, "Phone").phone
	if !phone.useNonce(phone.epoch, "one") {
		t.Fatal("a fresh nonce was refused")
	}
	if phone.useNonce(phone.epoch, "one") || phone.useNonce("other epoch", "two") {
		t.Fatal("a replayed request passed")
	}
}

func TestTunnelsGoOnWhenThePhoneRestarts(t *testing.T) {
	home := pairedHousehold(t)
	home.television.Status()
	// Otter restarted on the phone: the epoch the TV knows is gone.
	home.phone.phone.epoch = "after the restart"
	response, err := siteClient(home.television, true).Get(newSite(t).URL)
	if err != nil {
		t.Fatal(err)
	}
	response.Body.Close()
}

func TestATVWithTheWrongKeyGetsNoTunnel(t *testing.T) {
	home := pairedHousehold(t)
	status := home.television.television.status()
	stranger := *home.television.stored.Phone
	stranger.Key = randomBytes(keyBytes)
	if _, err := openTunnel(t.Context(), stranger, status, "example.com:443", true); err == nil {
		t.Fatal("a tunnel opened")
	}
}

func TestThePhoneWithoutAVPNRefusesTheTV(t *testing.T) {
	home := pairedHousehold(t)
	var asked bool
	home.phone.phone.dial = func(_ context.Context, _, _ string, requireVPN bool) (net.Conn, error) {
		asked = requireVPN
		return nil, vpn.ErrBypassed
	}
	_, err := home.television.DialContext(t.Context(), "tcp", "example.com:443", true)
	if !errors.Is(err, vpn.ErrBypassed) || !asked {
		t.Fatalf("err = %v, VPN required = %v", err, asked)
	}
}

func TestAnUnreachablePhoneFailsInsteadOfGoingAround(t *testing.T) {
	home := pairedHousehold(t)
	home.phonePort.Close()
	vpn.SetRelay(home.television)
	t.Cleanup(func() { vpn.SetRelay(nil) })
	// 192.0.2.0/24 is never routed: a direct connection would time out differently.
	_, err := vpn.DialContext(t.Context(), "tcp", "192.0.2.1:443")
	if !errors.Is(err, ErrPhoneUnreachable) {
		t.Fatalf("err = %v, want ErrPhoneUnreachable", err)
	}
	if vpn.Check().Connected {
		t.Fatal("an unreachable phone counts as VPN")
	}
}

func TestUnpairingCutsOpenTunnels(t *testing.T) {
	home := pairedHousehold(t)
	silent, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer silent.Close()
	connection, err := home.television.DialContext(t.Context(), "tcp", silent.Addr().String(), true)
	if err != nil {
		t.Fatal(err)
	}
	defer connection.Close()
	if err := home.phone.Unpair(t.Context(), home.id); err != nil {
		t.Fatal(err)
	}
	_ = connection.SetReadDeadline(time.Now().Add(5 * time.Second))
	if _, err := connection.Read(make([]byte, 1)); err == nil || errors.Is(err, context.DeadlineExceeded) || isTimeout(err) {
		t.Fatalf("the tunnel stayed open: %v", err)
	}
	home.television.television.forget()
	home.television.television.lastSearch = time.Now()
	if home.television.Phone().Reachable {
		t.Fatal("the phone still answers the unpaired TV")
	}
}

func isTimeout(err error) bool {
	var networkError net.Error
	return errors.As(err, &networkError) && networkError.Timeout()
}

func TestStreamingFollowsTheTunnels(t *testing.T) {
	home := pairedHousehold(t)
	streaming := home.phone.Streaming(t.Context())
	expect := func(want bool) {
		t.Helper()
		select {
		case got := <-streaming:
			if got != want {
				t.Fatalf("streaming = %v, want %v", got, want)
			}
		case <-time.After(5 * time.Second):
			t.Fatalf("streaming never became %v", want)
		}
	}
	expect(false)
	site := newSite(t)
	connection, err := home.television.DialContext(t.Context(), "tcp", site.Listener.Addr().String(), true)
	if err != nil {
		t.Fatal(err)
	}
	expect(true)
	connection.Close()
	expect(false)
}

func TestPairingsSurviveARestart(t *testing.T) {
	home := pairedHousehold(t)
	if err := home.television.SetEnabled(t.Context(), false); err != nil {
		t.Fatal(err)
	}
	restarted, err := NewService(t.Context(), home.television.database, home.television.box, "Living room", "47834")
	if err != nil {
		t.Fatal(err)
	}
	if restarted.current().Phone == nil || restarted.Active() {
		t.Fatalf("restarted with %+v", restarted.current().Phone)
	}
	row, err := home.television.database.QueryRow(t.Context(), "SELECT value FROM setting WHERE key = $key", db.Vars{"key": settingKey})
	if err != nil || row == nil {
		t.Fatalf("row = %v, %v", row, err)
	}
	if value := row["value"].(map[string]any); len(value) != 1 || strings.Contains(value["sealed"].(string), "Pixel") {
		t.Fatal("the pairing is stored in the open")
	}
}
