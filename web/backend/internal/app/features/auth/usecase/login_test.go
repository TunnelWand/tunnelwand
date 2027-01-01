package usecase_test

import (
	"context"
	"errors"
	"slices"
	"testing"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// An unknown address and an account that only uses Google must cost as much as
// a wrong password, or they could be told apart.
func TestLoginAlwaysVerifiesAHash(t *testing.T) {
	for name, tc := range map[string]struct {
		account  *domain.Account
		verified string
	}{
		"unknown address":     {nil, "dummy"},
		"google-only account": {&domain.Account{GoogleSubject: "sub"}, "dummy"},
		"wrong password":      {&domain.Account{PasswordHash: "stored"}, "stored"},
	} {
		t.Run(name, func(t *testing.T) {
			f := newFixture(t, nil, nil)
			if tc.account != nil {
				f.repo.accounts["a@example.com"] = *tc.account
			}
			_, err := f.service.Login(context.Background(), "a@example.com", "password", "web", "ip", []string{"ip"})
			if !errors.Is(err, domain.ErrInvalidCredentials) {
				t.Errorf("err = %v", err)
			}
			if !slices.Equal(f.hasher.verified, []string{tc.verified}) {
				t.Errorf("verified %q, want %q once", f.hasher.verified, tc.verified)
			}
		})
	}
}
