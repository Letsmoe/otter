package phonelink

import (
	"context"
	"encoding/json"
	"io"
	"net/http"
	"net/url"
)

// SignInOffer is a TV waiting for this phone to sign it in to Neoworks.
type SignInOffer struct {
	Television Television
	// Page is the TV's sign-in page, for the phone's browser.
	Page string
}

// askedSignIn is a TV's question and what became of it.
type askedSignIn struct {
	page    string
	outcome signInOutcome
	code    string
}

func (phone *phoneSide) handleSignIn(writer http.ResponseWriter, request *http.Request) {
	television, paired := phone.television(request)
	var question signInQuestion
	err := json.NewDecoder(io.LimitReader(request.Body, maxPairBodyBytes)).Decode(&question)
	if err != nil || !paired || !signatureMatches(request.Header.Get(headerSignature), television.Key, questionParts(request.Header, question.Page)...) {
		http.Error(writer, "not paired", http.StatusForbidden)
		return
	}
	nonce := request.Header.Get(headerNonce)
	if !phone.useNonce(request.Header.Get(headerEpoch), nonce) {
		http.Error(writer, "outdated request", http.StatusPreconditionFailed)
		return
	}
	// The page opens in the phone's browser, so a TV doesn't get to pick just any.
	account := phone.service.account
	if account == nil || !account.IsSignInPage(question.Page) {
		http.Error(writer, "not a sign-in page", http.StatusBadRequest)
		return
	}
	asked := phone.noteQuestion(television.ID, question.Page)
	answer := signInAnswer{Outcome: asked.outcome, Code: asked.code}
	answer.Signature = sign(television.Key, answer.signedParts(nonce)...)
	writer.Header().Set("Content-Type", "application/json")
	_ = json.NewEncoder(writer).Encode(answer)
}

// noteQuestion returns what became of the question; a new page starts a new one.
func (phone *phoneSide) noteQuestion(televisionID, page string) askedSignIn {
	phone.mutex.Lock()
	defer phone.mutex.Unlock()
	asked, known := phone.signIns[televisionID]
	if known && asked.page == page {
		return asked
	}
	asked = askedSignIn{page: page, outcome: signInWaiting}
	phone.signIns[televisionID] = asked
	phone.offers.tell(phone.signInOfferLocked())
	return asked
}

// signInOfferLocked is the longest paired TV that waits, or nil.
func (phone *phoneSide) signInOfferLocked() *SignInOffer {
	for _, television := range phone.service.Televisions() {
		asked, known := phone.signIns[television.ID]
		if known && asked.outcome == signInWaiting {
			return &SignInOffer{Television: television, Page: asked.page}
		}
	}
	return nil
}

func (phone *phoneSide) settleSignIn(televisionID string, outcome signInOutcome, code string) {
	phone.mutex.Lock()
	defer phone.mutex.Unlock()
	asked, known := phone.signIns[televisionID]
	if !known {
		return
	}
	asked.outcome = outcome
	asked.code = code
	phone.signIns[televisionID] = asked
	phone.offers.tell(phone.signInOfferLocked())
}

func (phone *phoneSide) forgetSignIn(televisionID string) {
	phone.mutex.Lock()
	defer phone.mutex.Unlock()
	delete(phone.signIns, televisionID)
	phone.offers.tell(phone.signInOfferLocked())
}

// SignInOffers are the TV to sign in on this phone, or nil, now and on every change until ctx ends.
func (service *Service) SignInOffers(ctx context.Context) <-chan *SignInOffer {
	phone := service.phone
	phone.mutex.Lock()
	defer phone.mutex.Unlock()
	return phone.offers.listen(ctx, phone.signInOfferLocked())
}

// AnswerSignIn keeps the code of a finished sign-in for the TV that started
// it. It returns nil when no TV did: then the sign-in is the phone's own.
func (service *Service) AnswerSignIn(code, state string) *Television {
	for _, television := range service.Televisions() {
		if service.phone.waitsFor(television.ID, state) {
			service.phone.settleSignIn(television.ID, signInAnswered, code)
			return &television
		}
	}
	return nil
}

func (phone *phoneSide) waitsFor(televisionID, state string) bool {
	phone.mutex.Lock()
	defer phone.mutex.Unlock()
	asked, known := phone.signIns[televisionID]
	return known && state != "" && stateOf(asked.page) == state
}

// stateOf is what the sign-in page hands back next to the code.
func stateOf(page string) string {
	address, err := url.Parse(page)
	if err != nil {
		return ""
	}
	return address.Query().Get("state")
}

// DeclineSignIn tells the TV that nobody signs it in.
func (service *Service) DeclineSignIn(televisionID string) {
	service.phone.settleSignIn(televisionID, signInDeclined, "")
}
