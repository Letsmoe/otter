package phonelink

import (
	"context"
	"net/http"
	"strings"
	"sync"
	"testing"
	"time"
)

const testSignInPage = "https://oauth.example/oauth/authorize?"

// fakeAccount signs in with the code "right code".
type fakeAccount struct {
	mutex    sync.Mutex
	signedIn bool
	page     string
	finished []string
}

func (account *fakeAccount) SignedIn(context.Context) (bool, error) {
	account.mutex.Lock()
	defer account.mutex.Unlock()
	return account.signedIn, nil
}

func (account *fakeAccount) StartSignIn(context.Context) (string, error) {
	return account.page, nil
}

func (account *fakeAccount) FinishSignIn(_ context.Context, code, state string) error {
	account.mutex.Lock()
	defer account.mutex.Unlock()
	account.finished = append(account.finished, code+" for "+state)
	account.signedIn = true
	return nil
}

func (account *fakeAccount) IsSignInPage(page string) bool {
	return strings.HasPrefix(page, testSignInPage)
}

func householdWithAccounts(t *testing.T) (household, *fakeAccount) {
	t.Helper()
	home := pairedHousehold(t)
	account := &fakeAccount{page: testSignInPage + "state=app.tv"}
	home.television.SetAccount(account)
	home.television.television.signInInterval = 5 * time.Millisecond
	home.phone.SetAccount(&fakeAccount{})
	t.Cleanup(home.television.television.forget)
	return home, account
}

func nextOffer(t *testing.T, offers <-chan *SignInOffer, wanted func(*SignInOffer) bool) *SignInOffer {
	t.Helper()
	timeout := time.After(5 * time.Second)
	for {
		select {
		case offer := <-offers:
			if wanted(offer) {
				return offer
			}
		case <-timeout:
			t.Fatal("the phone never offered the expected sign-in")
		}
	}
}

func isOffer(offer *SignInOffer) bool { return offer != nil }
func isGone(offer *SignInOffer) bool  { return offer == nil }

func awaitProgress(t *testing.T, television *Service) SignInProgress {
	t.Helper()
	deadline := time.Now().Add(5 * time.Second)
	for time.Now().Before(deadline) {
		progress := television.SignInProgress()
		if progress != nil && !progress.Waiting {
			return *progress
		}
		time.Sleep(5 * time.Millisecond)
	}
	t.Fatal("the sign-in never ended")
	return SignInProgress{}
}

func TestThePhoneSignsTheTVIn(t *testing.T) {
	home, account := householdWithAccounts(t)
	if err := home.television.SignInThroughPhone(t.Context()); err != nil {
		t.Fatal(err)
	}
	offers := home.phone.SignInOffers(t.Context())
	offer := nextOffer(t, offers, isOffer)
	if offer.Page != account.page || offer.Television.Name != "Living room" {
		t.Fatalf("offer = %+v", offer)
	}
	if television := home.phone.AnswerSignIn("right code", "app.phone"); television != nil {
		t.Fatal("the phone's own sign-in went to the TV")
	}
	if television := home.phone.AnswerSignIn("right code", "app.tv"); television == nil || television.ID != home.id {
		t.Fatalf("television = %v", television)
	}
	if progress := awaitProgress(t, home.television); progress.Failure != "" {
		t.Fatalf("failure = %q", progress.Failure)
	}
	if len(account.finished) != 1 || account.finished[0] != "right code for app.tv" {
		t.Fatalf("finished = %v", account.finished)
	}
	nextOffer(t, offers, isGone)
}

func TestADeclinedSignInEndsOnTheTVAndCanBeAskedAgain(t *testing.T) {
	home, account := householdWithAccounts(t)
	if err := home.television.SignInThroughPhone(t.Context()); err != nil {
		t.Fatal(err)
	}
	offers := home.phone.SignInOffers(t.Context())
	nextOffer(t, offers, isOffer)
	home.phone.DeclineSignIn(home.id)
	if progress := awaitProgress(t, home.television); progress.Failure == "" || len(account.finished) != 0 {
		t.Fatalf("progress = %+v, finished = %v", progress, account.finished)
	}
	account.page = testSignInPage + "state=app.again"
	if err := home.television.SignInThroughPhone(t.Context()); err != nil {
		t.Fatal(err)
	}
	nextOffer(t, offers, isOffer)
}

func TestPairingAsksForTheSignInOnlyWhileSignedOut(t *testing.T) {
	for _, signedIn := range []bool{false, true} {
		television, phone := newDevice(t, "TV"), newDevice(t, "Phone")
		television.SetAccount(&fakeAccount{page: testSignInPage + "state=app.tv", signedIn: signedIn})
		t.Cleanup(television.television.forget)
		answer, err := phone.AcceptPairing(t.Context(), offer(television))
		if err != nil {
			t.Fatal(err)
		}
		if code := postPairing(television, answer.Body); code != http.StatusNoContent {
			t.Fatalf("pairing answered %d", code)
		}
		if asked := television.SignInProgress() != nil; asked == signedIn {
			t.Fatalf("signed in: %v, asked the phone: %v", signedIn, asked)
		}
	}
}

func TestThePhoneOnlyOpensSignInPagesOfItsTVs(t *testing.T) {
	home, _ := householdWithAccounts(t)
	status := home.television.television.status()
	if _, err := postSignIn(t.Context(), *home.television.stored.Phone, status, "https://elsewhere.example/"); err == nil {
		t.Fatal("any page was accepted")
	}
	stranger := *home.television.stored.Phone
	stranger.Key = randomBytes(keyBytes)
	if _, err := postSignIn(t.Context(), stranger, status, testSignInPage+"state=x"); err == nil {
		t.Fatal("a stranger was accepted")
	}
	if offer := <-home.phone.SignInOffers(t.Context()); offer != nil {
		t.Fatalf("offer = %+v", offer)
	}
}

func TestUnpairingWithdrawsTheSignIn(t *testing.T) {
	home, _ := householdWithAccounts(t)
	if err := home.television.SignInThroughPhone(t.Context()); err != nil {
		t.Fatal(err)
	}
	offers := home.phone.SignInOffers(t.Context())
	nextOffer(t, offers, isOffer)
	if err := home.phone.Unpair(t.Context(), home.id); err != nil {
		t.Fatal(err)
	}
	nextOffer(t, offers, isGone)
	if err := home.television.ForgetPhone(t.Context()); err != nil {
		t.Fatal(err)
	}
	if home.television.SignInProgress() != nil {
		t.Fatal("the TV still waits for a phone it forgot")
	}
}
