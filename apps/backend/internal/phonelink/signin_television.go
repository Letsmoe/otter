package phonelink

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log"
	"net/http"
	"time"
)

const (
	// signInPatience is a little shorter than Neoworks keeps a started sign-in.
	signInPatience = 25 * time.Minute
	signInTimeout  = 5 * time.Second
)

var errNoAccount = errors.New("this server has no Neoworks account")

// SignInProgress is how signing the TV in through its phone goes.
type SignInProgress struct {
	Waiting bool
	// Failure is why it ended without an account; empty while waiting and when it worked.
	Failure string
}

// signInAttempt is one page the phone is asked to open.
type signInAttempt struct {
	cancel   context.CancelFunc
	progress SignInProgress
}

// SignInThroughPhone asks the paired phone to sign this TV in to Neoworks and
// keeps asking in the background; SignInProgress tells how it goes.
func (service *Service) SignInThroughPhone(ctx context.Context) error {
	if service.current().Phone == nil {
		return errNoPhone
	}
	if service.account == nil {
		return errNoAccount
	}
	signedIn, err := service.account.SignedIn(ctx)
	if err != nil || signedIn {
		return err
	}
	page, err := service.account.StartSignIn(ctx)
	if err != nil {
		return err
	}
	service.television.startSignIn(page)
	return nil
}

// SignInProgress is the last attempt's; nil without one.
func (service *Service) SignInProgress() *SignInProgress {
	television := service.television
	television.mutex.Lock()
	defer television.mutex.Unlock()
	if television.signIn == nil {
		return nil
	}
	progress := television.signIn.progress
	return &progress
}

// startSignIn replaces an attempt that still runs.
func (television *televisionSide) startSignIn(page string) {
	ctx, cancel := context.WithTimeout(context.Background(), signInPatience)
	attempt := &signInAttempt{cancel: cancel, progress: SignInProgress{Waiting: true}}
	television.mutex.Lock()
	television.cancelSignInLocked()
	television.signIn = attempt
	television.mutex.Unlock()
	go func() {
		defer cancel()
		failure := ""
		if err := television.signInWith(ctx, page); err != nil {
			log.Printf("phonelink: signing in through the phone: %v", err)
			failure = err.Error()
		}
		television.mutex.Lock()
		defer television.mutex.Unlock()
		attempt.progress = SignInProgress{Failure: failure}
	}()
}

func (television *televisionSide) cancelSignInLocked() {
	if television.signIn != nil {
		television.signIn.cancel()
		television.signIn = nil
	}
}

func (television *televisionSide) signInWith(ctx context.Context, page string) error {
	code, err := television.awaitCode(ctx, page)
	if err != nil {
		return err
	}
	return television.service.account.FinishSignIn(ctx, code, stateOf(page))
}

// awaitCode asks until the phone has an answer. A phone that is away for a
// while, e.g. because Android stopped Otter, is simply asked again.
func (television *televisionSide) awaitCode(ctx context.Context, page string) (string, error) {
	ticker := time.NewTicker(television.signInInterval)
	defer ticker.Stop()
	for {
		answer, err := television.askSignIn(ctx, page)
		if err == nil && answer.Outcome == signInDeclined {
			return "", errors.New("declined on the phone")
		}
		if err == nil && answer.Outcome == signInAnswered {
			return answer.Code, nil
		}
		select {
		case <-ctx.Done():
			return "", errors.New("nobody confirmed on the phone")
		case <-ticker.C:
		}
	}
}

func (television *televisionSide) askSignIn(ctx context.Context, page string) (signInAnswer, error) {
	phone := television.service.current().Phone
	if phone == nil {
		return signInAnswer{}, errNoPhone
	}
	status := television.status()
	if !status.reachable {
		return signInAnswer{}, ErrPhoneUnreachable
	}
	answer, err := postSignIn(ctx, *phone, status, page)
	if errors.Is(err, errOutdated) {
		return postSignIn(ctx, *phone, television.askAgain(), page)
	}
	return answer, err
}

func postSignIn(ctx context.Context, phone phoneRecord, status phoneStatus, page string) (signInAnswer, error) {
	ctx, cancel := context.WithTimeout(ctx, signInTimeout)
	defer cancel()
	body, err := json.Marshal(signInQuestion{Page: page})
	if err != nil {
		return signInAnswer{}, err
	}
	request, err := http.NewRequestWithContext(ctx, http.MethodPost, "http://"+status.address+signInPath, bytes.NewReader(body))
	if err != nil {
		return signInAnswer{}, err
	}
	nonce := randomText(idBytes)
	request.Header.Set("Content-Type", "application/json")
	request.Header.Set(headerTelevision, phone.ID)
	request.Header.Set(headerEpoch, status.epoch)
	request.Header.Set(headerNonce, nonce)
	request.Header.Set(headerSignature, sign(phone.Key, questionParts(request.Header, page)...))
	response, err := lanClient.Do(request)
	if err != nil {
		return signInAnswer{}, err
	}
	defer response.Body.Close()
	if response.StatusCode != http.StatusOK {
		return signInAnswer{}, refusal(response)
	}
	var answer signInAnswer
	if err := json.NewDecoder(io.LimitReader(response.Body, maxPairBodyBytes)).Decode(&answer); err != nil {
		return signInAnswer{}, fmt.Errorf("the phone's answer: %w", err)
	}
	if !signatureMatches(answer.Signature, phone.Key, answer.signedParts(nonce)...) {
		return signInAnswer{}, errors.New("the answer is not from the paired phone")
	}
	return answer, nil
}
