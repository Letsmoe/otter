package graphql

import (
	"context"
	"time"

	"github.com/Letsmoe/otter/internal/api/graphql/model"
	"github.com/Letsmoe/otter/internal/phonelink"
)

func linkedTelevisionModel(television phonelink.Television) *model.LinkedTelevision {
	return &model.LinkedTelevision{
		ID:       television.ID,
		Name:     television.Name,
		PairedAt: television.PairedAt.UTC().Format(time.RFC3339),
	}
}

func phoneSignInModel(progress *phonelink.SignInProgress) *model.PhoneSignIn {
	if progress == nil {
		return nil
	}
	signIn := &model.PhoneSignIn{Waiting: progress.Waiting}
	if progress.Failure != "" {
		signIn.Failure = &progress.Failure
	}
	return signIn
}

// televisionSignInModels ends with offers, which ends with the subscription's context.
func televisionSignInModels(ctx context.Context, offers <-chan *phonelink.SignInOffer) <-chan *model.TelevisionSignIn {
	models := make(chan *model.TelevisionSignIn)
	go func() {
		defer close(models)
		for offer := range offers {
			select {
			case models <- televisionSignInModel(offer):
			case <-ctx.Done():
				return
			}
		}
	}()
	return models
}

func televisionSignInModel(offer *phonelink.SignInOffer) *model.TelevisionSignIn {
	if offer == nil {
		return nil
	}
	return &model.TelevisionSignIn{Television: linkedTelevisionModel(offer.Television), Page: offer.Page}
}

// linkedPhoneModel is nil for a TV without a phone.
func linkedPhoneModel(phone *phonelink.Phone) *model.LinkedPhone {
	if phone == nil {
		return nil
	}
	return &model.LinkedPhone{Name: phone.Name, Enabled: phone.Enabled, Reachable: phone.Reachable}
}
