package vpn

import (
	"context"
	"errors"
	"net"
	"net/netip"
	"testing"
)

type fakeRelay struct {
	active bool
	dialed []string
}

var errRelayed = errors.New("relayed")

func (relay *fakeRelay) Active() bool   { return relay.active }
func (relay *fakeRelay) Status() Status { return Status{Connected: true, Interface: "phone"} }

func (relay *fakeRelay) DialContext(_ context.Context, _, address string, _ bool) (net.Conn, error) {
	relay.dialed = append(relay.dialed, address)
	return nil, errRelayed
}

func useRelay(t *testing.T, active bool) *fakeRelay {
	t.Helper()
	fake := &fakeRelay{active: active}
	SetRelay(fake)
	t.Cleanup(func() { SetRelay(nil) })
	return fake
}

func TestAnActiveRelayTakesConnectionsAndStatus(t *testing.T) {
	fakeHost(t, false, wifiAddress)
	requireVPN(t)
	fake := useRelay(t, true)
	if _, err := DialContext(context.Background(), "tcp", "example.com:443"); !errors.Is(err, errRelayed) {
		t.Fatalf("err = %v", err)
	}
	if len(fake.dialed) != 1 || !Check().Connected {
		t.Fatalf("dialed %v, status %+v", fake.dialed, Check())
	}
	if CheckDevice().Connected {
		t.Fatal("the device itself has no VPN")
	}
}

func TestAnInactiveRelayChangesNothing(t *testing.T) {
	fakeHost(t, false, wifiAddress)
	requireVPN(t)
	fake := useRelay(t, false)
	if _, err := DialContext(context.Background(), "tcp", "203.0.113.7:443"); !errors.Is(err, ErrBypassed) {
		t.Fatalf("err = %v, want ErrBypassed", err)
	}
	if len(fake.dialed) != 0 || Check().Connected {
		t.Fatal("the relay was used")
	}
}

func TestOnlyPublicAddressesAreReachableForATV(t *testing.T) {
	fakeHost(t, true, tunnelAddress)
	private := []string{"127.0.0.1:47833", "192.168.1.1:80", "10.2.0.1:53", "169.254.1.1:80", "100.100.100.100:80", "[::1]:80", "[fd00::1]:80", "0.0.0.0:80"}
	for _, address := range private {
		if _, err := DialPublic(context.Background(), "tcp", address, false); !errors.Is(err, ErrNotPublic) {
			t.Errorf("%s: err = %v, want ErrNotPublic", address, err)
		}
	}
	if err := checkPublic("203.0.113.7:443"); err != nil {
		t.Errorf("a public address was refused: %v", err)
	}
}

func TestATVsVPNRequirementHoldsOnThePhone(t *testing.T) {
	// The phone's own setting is off; the TV asked for a VPN.
	fakeHost(t, false, wifiAddress)
	if _, err := DialPublic(context.Background(), "tcp", "203.0.113.7:443", true); !errors.Is(err, ErrBypassed) {
		t.Fatalf("err = %v, want ErrBypassed", err)
	}
}

func TestLocalAddressesLeaveOutTunnelsAndMobileData(t *testing.T) {
	original := host
	t.Cleanup(func() { host = original })
	addresses := map[string]string{"wlan0": "192.168.1.20/24", "tun0": "10.2.0.2/32", "rmnet0": "10.90.1.7/30"}
	host.interfaces = func() ([]net.Interface, error) {
		broadcast := net.FlagUp | net.FlagBroadcast
		return []net.Interface{{Name: "wlan0", Flags: broadcast}, {Name: "tun0", Flags: broadcast}, {Name: "rmnet0", Flags: net.FlagUp}}, nil
	}
	host.addresses = func(candidate *net.Interface) ([]net.Addr, error) {
		ip, network, _ := net.ParseCIDR(addresses[candidate.Name])
		network.IP = ip
		return []net.Addr{network}, nil
	}
	found := LocalAddresses()
	if len(found) != 1 || found[0] != netip.MustParseAddr("192.168.1.20") {
		t.Fatalf("addresses = %v", found)
	}
}
