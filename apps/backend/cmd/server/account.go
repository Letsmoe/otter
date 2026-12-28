package main

import (
	"context"

	"github.com/Letsmoe/otter/internal/neoworks"
)

// linkedAccount is the Neoworks account as phonelink signs it in, on a TV through its phone.
type linkedAccount struct {
	neoworks *neoworks.Service
}

func (account linkedAccount) SignedIn(ctx context.Context) (bool, error) {
	status, err := account.neoworks.Status(ctx)
	return status.SignedIn, err
}

// StartSignIn returns the page whose callback opens in the phone app, as the phone's own sign-in does.
func (account linkedAccount) StartSignIn(ctx context.Context) (string, error) {
	return account.neoworks.StartSignIn(ctx, "")
}

func (account linkedAccount) FinishSignIn(ctx context.Context, code, state string) error {
	_, err := account.neoworks.CompleteSignIn(ctx, code, state)
	return err
}

func (account linkedAccount) IsSignInPage(page string) bool {
	return account.neoworks.IsSignInPage(page)
}
