package usecase_test

import (
	"context"
	"errors"
	"slices"
	"testing"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// What a first Google sign-in does with an account that already has the
// address.
func TestGoogleSignInForAnExistingAddress(t *testing.T) {
	const email = "a@example.com"
	for name, tc := range map[string]struct {
		account       domain.Account
		authoritative bool
		err           error
		ops           []string
	}{
		"Google does not run the mailbox": {
			account: domain.Account{Verified: true},
			err:     domain.ErrGoogleLink,
		},
		"verified and connected to another Google account": {
			account:       domain.Account{Verified: true, GoogleSubject: "other"},
			authoritative: true,
			err:           domain.ErrGoogleLink,
		},
		"verified": {
			account:       domain.Account{Verified: true},
			authoritative: true,
			ops:           []string{"link google", "insert session"},
		},
		"never verified": {
			account:       domain.Account{},
			authoritative: true,
			ops:           []string{"delete unverified user", "insert user", "insert session"},
		},
	} {
		t.Run(name, func(t *testing.T) {
			f := newFixture(t, fakeGoogle{identity: domain.GoogleIdentity{
				Subject: "sub", Email: email, EmailVerified: true, Authoritative: tc.authoritative,
			}}, nil)
			tc.account.ID = "existing"
			f.repo.accounts[email] = tc.account

			_, err := f.service.SignInWithGoogle(context.Background(),
				domain.GoogleProof{Nonce: "nonce"}, "web", "ip", []string{"ip"})
			if !errors.Is(err, tc.err) {
				t.Errorf("err = %v, want %v", err, tc.err)
			}
			if !slices.Equal(f.tx.ops, tc.ops) {
				t.Errorf("ops = %q, want %q", f.tx.ops, tc.ops)
			}
		})
	}
}
