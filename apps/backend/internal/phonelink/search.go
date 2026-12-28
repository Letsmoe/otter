package phonelink

import (
	"context"
	"net"
	"net/netip"
	"slices"
	"sync"
	"time"
)

const (
	// searchInterval spaces out searches while the phone is away.
	searchInterval    = 30 * time.Second
	searchConnections = 64
	knockTimeout      = 400 * time.Millisecond
)

func (television *televisionSide) maySearch() bool {
	television.mutex.Lock()
	defer television.mutex.Unlock()
	if time.Since(television.lastSearch) < searchInterval {
		return false
	}
	television.lastSearch = time.Now()
	return true
}

// search finds a phone the router gave another address: it knocks on the LAN
// port of every neighbour and asks the ones that open. Multicast would be
// quicker, but phones drop it with the screen off.
func (television *televisionSide) search(phone phoneRecord) phoneStatus {
	port := television.service.lanPort
	open := knock(withPort(neighbours(television.localAddresses()), port))
	if len(open) == 0 {
		return phoneStatus{}
	}
	status := askFirst(phone, open)
	if status.reachable {
		television.remember(status.address)
	}
	return status
}

// remember keeps the found address for the next start; failing to only costs another search.
func (television *televisionSide) remember(address string) {
	_ = television.service.change(context.Background(), func(next *pairings) {
		if next.Phone == nil || slices.Contains(next.Phone.Addresses, address) {
			return
		}
		next.Phone.Addresses = []string{address}
	})
}

// neighbours are the other addresses of each address's /24, as home routers hand them out.
func neighbours(own []netip.Addr) []netip.Addr {
	var found []netip.Addr
	for _, address := range own {
		network := address.As4()
		for last := 1; last < 255; last++ {
			network[3] = byte(last)
			candidate := netip.AddrFrom4(network)
			if candidate != address {
				found = append(found, candidate)
			}
		}
	}
	return found
}

// knock returns the addresses that accept a connection.
func knock(addresses []string) []string {
	var (
		group sync.WaitGroup
		mutex sync.Mutex
		open  []string
	)
	slots := make(chan struct{}, searchConnections)
	for _, address := range addresses {
		slots <- struct{}{}
		group.Go(func() {
			defer func() { <-slots }()
			connection, err := net.DialTimeout("tcp", address, knockTimeout)
			if err != nil {
				return
			}
			connection.Close()
			mutex.Lock()
			defer mutex.Unlock()
			open = append(open, address)
		})
	}
	group.Wait()
	return open
}
