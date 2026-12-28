package phonelink

import (
	"context"
	"encoding/json"
	"fmt"
	"net"
	"net/http"
	"net/netip"
	"slices"
	"sync"
	"time"

	"github.com/Letsmoe/otter/internal/db"
	"github.com/Letsmoe/otter/internal/secrets"
	"github.com/Letsmoe/otter/internal/vpn"
)

const settingKey = "phonelink"

// phoneRecord is the phone a TV is paired with.
type phoneRecord struct {
	ID        string   `json:"id"`
	Name      string   `json:"name"`
	Key       []byte   `json:"key"`
	Addresses []string `json:"addresses"`
	// Enabled sends the TV's streams through the phone; off keeps the pairing.
	Enabled bool `json:"enabled"`
}

// Television is a TV paired with this phone.
type Television struct {
	ID       string    `json:"id"`
	Name     string    `json:"name"`
	Key      []byte    `json:"key"`
	PairedAt time.Time `json:"pairedAt"`
}

// pairings is everything stored, sealed because of the keys.
type pairings struct {
	Phone       *phoneRecord `json:"phone,omitempty"`
	Televisions []Television `json:"televisions,omitempty"`
}

// Service holds this device's pairings: it is a vpn.Relay on a TV and serves
// Handler on a phone.
type Service struct {
	database   *db.DB
	box        *secrets.Box
	deviceName string
	lanPort    string
	// forwarded is an "ip:port" on another machine that leads here, if any.
	forwarded string
	// account is nil until SetAccount: then nothing is signed in through the phone.
	account Account

	mutex  sync.Mutex
	stored pairings
	// offered is the link the TV shows right now.
	offered *offeredLink

	television *televisionSide
	phone      *phoneSide
}

// NewService loads the pairings. lanPort is the LAN port both sides are reached at.
func NewService(ctx context.Context, database *db.DB, box *secrets.Box, deviceName, lanPort string) (*Service, error) {
	service := &Service{database: database, box: box, deviceName: deviceName, lanPort: lanPort}
	service.television = newTelevisionSide(service)
	service.phone = newPhoneSide(service)
	if err := service.load(ctx); err != nil {
		return nil, err
	}
	return service, nil
}

// SetForwardedAddress adds an "ip:port" that leads to this device's LAN port
// without being its own, e.g. the desktop's for a TV emulator. Call it before serving.
func (service *Service) SetForwardedAddress(address string) {
	service.forwarded = address
}

// Handler serves the LAN port's RoutePrefix: pairing for a TV, status, tunnels and sign-ins for a phone.
func (service *Service) Handler() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("POST "+pairPath, service.handlePair)
	mux.HandleFunc("GET "+statusPath, service.phone.handleStatus)
	mux.HandleFunc("GET "+tunnelPath, service.phone.handleTunnel)
	mux.HandleFunc("POST "+signInPath, service.phone.handleSignIn)
	return mux
}

func (service *Service) load(ctx context.Context) error {
	row, err := service.database.QueryRow(ctx, "SELECT value FROM setting WHERE key = $key", db.Vars{"key": settingKey})
	if err != nil || row == nil {
		return err
	}
	value, _ := row["value"].(map[string]any)
	sealed, _ := value["sealed"].(string)
	plaintext, err := service.box.Open(sealed)
	if err != nil {
		// The key is gone (e.g. a restored backup): the devices have to be paired again.
		return nil
	}
	if plaintext == "" {
		return nil
	}
	if err := json.Unmarshal([]byte(plaintext), &service.stored); err != nil {
		return fmt.Errorf("decode phone pairings: %w", err)
	}
	return nil
}

// change applies edit to the pairings and stores them; nothing changes when storing fails.
func (service *Service) change(ctx context.Context, edit func(*pairings)) error {
	service.mutex.Lock()
	defer service.mutex.Unlock()
	next := clonePairings(service.stored)
	edit(&next)
	if err := service.save(ctx, next); err != nil {
		return err
	}
	service.stored = next
	return nil
}

func (service *Service) save(ctx context.Context, next pairings) error {
	plaintext, err := json.Marshal(next)
	if err != nil {
		return err
	}
	sealed, err := service.box.Seal(string(plaintext))
	if err != nil {
		return err
	}
	encoded, err := json.Marshal(map[string]string{"sealed": sealed})
	if err != nil {
		return err
	}
	_, err = service.database.Exec(ctx,
		`INSERT INTO setting (key, value) VALUES ($key, $value)
		 ON CONFLICT (key) DO UPDATE SET value = excluded.value`,
		db.Vars{"key": settingKey, "value": string(encoded)})
	if err != nil {
		return fmt.Errorf("save phone pairings: %w", err)
	}
	return nil
}

func clonePairings(original pairings) pairings {
	copied := pairings{Televisions: slices.Clone(original.Televisions)}
	if original.Phone != nil {
		phone := *original.Phone
		phone.Addresses = slices.Clone(phone.Addresses)
		copied.Phone = &phone
	}
	return copied
}

func (service *Service) current() pairings {
	service.mutex.Lock()
	defer service.mutex.Unlock()
	return clonePairings(service.stored)
}

// localAddresses are the "ip:port" entries other devices at home reach this one at.
func (service *Service) localAddresses() []string {
	addresses := withPort(vpn.LocalAddresses(), service.lanPort)
	if service.forwarded == "" {
		return addresses
	}
	return append(addresses, service.forwarded)
}

func withPort(addresses []netip.Addr, port string) []string {
	joined := make([]string, 0, len(addresses))
	for _, address := range addresses {
		joined = append(joined, net.JoinHostPort(address.String(), port))
	}
	return joined
}
