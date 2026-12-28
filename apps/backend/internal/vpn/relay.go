package vpn

import (
	"context"
	"errors"
	"net"
	"net/netip"
	"syscall"
)

// Relay carries the connections to streaming sites through another device,
// e.g. a TV's through the phone it is paired with (package phonelink).
type Relay interface {
	// Active reports whether connections go through the relay. While it is
	// true nothing falls back to this device, even when the relay fails.
	Active() bool
	// Status is how the other device's traffic leaves.
	Status() Status
	// DialContext connects from the other device; requireVPN refuses to while no VPN is up there.
	DialContext(ctx context.Context, network, address string, requireVPN bool) (net.Conn, error)
}

// ErrNotPublic refuses a relayed connection into the relaying device or its home network.
var ErrNotPublic = errors.New("only public internet addresses can be reached through the phone")

var relay Relay

// SetRelay sets the relay to use while it is active; call it once at start.
func SetRelay(newRelay Relay) {
	relay = newRelay
}

func activeRelay() Relay {
	if relay == nil || !relay.Active() {
		return nil
	}
	return relay
}

func isLoopbackHost(address string) bool {
	host, _, err := net.SplitHostPort(address)
	if err != nil {
		return false
	}
	if host == "localhost" {
		return true
	}
	ip, err := netip.ParseAddr(host)
	return err == nil && ip.Unmap().IsLoopback()
}

// DialPublic connects for another device: to public addresses only, and only
// through the VPN when the other device or this one requires it.
func DialPublic(ctx context.Context, network, address string, requireVPN bool) (net.Conn, error) {
	mustUseVPN := requireVPN || required()
	controlLookup := func(_ context.Context, _ string, address string, _ syscall.RawConn) error {
		if !mustUseVPN {
			return nil
		}
		return checkDestination(address)
	}
	control := func(ctx context.Context, network string, address string, raw syscall.RawConn) error {
		if err := checkPublic(address); err != nil {
			return err
		}
		return controlLookup(ctx, network, address, raw)
	}
	connection, err := dialVetted(ctx, network, address, control, controlLookup)
	if err != nil {
		return nil, err
	}
	if !mustUseVPN {
		return connection, nil
	}
	if err := checkLeavesThroughVPN(connection); err != nil {
		connection.Close()
		return nil, err
	}
	return connection, nil
}

// carrierGradeNAT (RFC 6598) is private in practice; VPNs such as Tailscale use it too.
var carrierGradeNAT = netip.MustParsePrefix("100.64.0.0/10")

func checkPublic(address string) error {
	destination, err := netip.ParseAddrPort(address)
	if err != nil {
		return ErrNotPublic
	}
	ip := destination.Addr().Unmap()
	if !ip.IsGlobalUnicast() || ip.IsPrivate() || carrierGradeNAT.Contains(ip) {
		return ErrNotPublic
	}
	return nil
}

// LocalAddresses are this device's IPv4 addresses on the home network (Wi-Fi
// or Ethernet), without VPN and mobile data ones.
func LocalAddresses() []netip.Addr {
	interfaces, err := host.interfaces()
	if err != nil {
		return nil
	}
	var found []netip.Addr
	for index := range interfaces {
		if isHomeInterface(interfaces[index]) {
			found = append(found, privateIPv4(&interfaces[index])...)
		}
	}
	return found
}

// isHomeInterface leaves out tunnels and mobile data, which can't broadcast.
func isHomeInterface(candidate net.Interface) bool {
	isUp := candidate.Flags&net.FlagUp != 0
	canBroadcast := candidate.Flags&net.FlagBroadcast != 0
	return isUp && canBroadcast && !isVPNInterface(candidate)
}

func privateIPv4(candidate *net.Interface) []netip.Addr {
	addresses, err := host.addresses(candidate)
	if err != nil {
		return nil
	}
	var found []netip.Addr
	for _, assigned := range addresses {
		prefix, err := netip.ParsePrefix(assigned.String())
		if err == nil && prefix.Addr().Unmap().Is4() && prefix.Addr().Unmap().IsPrivate() {
			found = append(found, prefix.Addr().Unmap())
		}
	}
	return found
}
