package phonelink

import (
	"context"
	"net/http"
)

// A TV has no browser to sign in to Neoworks with, so its phone does: the TV
// asks the phone, again and again, to open the TV's own sign-in page, and the
// answer finally carries the code the page returned. The code is worthless to
// anyone else, as only the TV holds the PKCE verifier that belongs to it.

const signInPath = RoutePrefix + "sign-in"

// Account is this device's Neoworks account (internal/neoworks), which syncs
// profiles and what they watched.
type Account interface {
	SignedIn(ctx context.Context) (bool, error)
	// StartSignIn returns the page to open in a browser.
	StartSignIn(ctx context.Context) (string, error)
	// FinishSignIn takes what the page returned.
	FinishSignIn(ctx context.Context, code, state string) error
	// IsSignInPage tells whether page is one StartSignIn may return.
	IsSignInPage(page string) bool
}

// SetAccount lets a paired phone sign this TV in, and this phone its TVs. Call it before serving.
func (service *Service) SetAccount(account Account) {
	service.account = account
}

type signInOutcome string

const (
	signInWaiting  signInOutcome = "waiting"
	signInDeclined signInOutcome = "declined"
	signInAnswered signInOutcome = "answered"
)

// signInQuestion is what a TV posts to signInPath.
type signInQuestion struct {
	Page string `json:"page"`
}

// questionParts is what a sign-in question's signature covers.
func questionParts(header http.Header, page string) []string {
	return []string{"sign-in", header.Get(headerEpoch), header.Get(headerNonce), page}
}

// signInAnswer is the phone's reply; Code is set once it is answered.
type signInAnswer struct {
	Outcome   signInOutcome `json:"outcome"`
	Code      string        `json:"code,omitempty"`
	Signature string        `json:"signature"`
}

func (answer signInAnswer) signedParts(nonce string) []string {
	return []string{"sign-in-answer", nonce, string(answer.Outcome), answer.Code}
}
