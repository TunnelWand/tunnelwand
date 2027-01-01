package usecase_test

import (
	"context"
	"errors"
	"slices"
	"testing"

	"tunnelwand-backend/internal/app/features/auth/domain"
	"tunnelwand-backend/internal/app/features/auth/usecase"
)

const (
	address  = "a@example.com"
	password = "correct horse"
)

var (
	caller = domain.Principal{UserID: "user", SessionID: "session", Email: address, HasPassword: true}
	ipKeys = []string{"ip"}
)

// flow is one request, and the state under which it succeeds.
type flow struct {
	name     string
	identity domain.GoogleIdentity
	arrange  func(*fixture)
	run      func(context.Context, *usecase.Service) error
}

func flows() []flow {
	gmail := domain.GoogleIdentity{Subject: "sub", Email: address, EmailVerified: true, Authoritative: true}
	withPassword := func(f *fixture) {
		account := domain.Account{ID: "user", Email: address, PasswordHash: "stored", Verified: true}
		f.repo.accounts[address], f.repo.byID = account, account
		f.hasher.match = true
	}
	signIn := func(ctx context.Context, s *usecase.Service) error {
		_, err := s.SignInWithGoogle(ctx, domain.GoogleProof{Nonce: "n"}, "web", "ip", ipKeys)
		return err
	}
	return []flow{
		{name: "sign up", run: func(ctx context.Context, s *usecase.Service) error {
			_, err := s.Signup(ctx, address, "someone", password, "web", "ip", ipKeys)
			return err
		}},
		{name: "log in", arrange: withPassword, run: func(ctx context.Context, s *usecase.Service) error {
			_, err := s.Login(ctx, address, password, "web", "ip", ipKeys)
			return err
		}},
		{name: "refresh", run: func(ctx context.Context, s *usecase.Service) error {
			_, err := s.Refresh(ctx, "token", "ip", ipKeys)
			return err
		}},
		{name: "authenticate", run: func(ctx context.Context, s *usecase.Service) error {
			_, err := s.Authenticate(ctx, "access")
			return err
		}},
		{name: "log out", run: func(ctx context.Context, s *usecase.Service) error {
			return s.Logout(ctx, "access", "refresh", ipKeys)
		}},
		{name: "list sessions", run: func(ctx context.Context, s *usecase.Service) error {
			_, err := s.Sessions(ctx, caller)
			return err
		}},
		{name: "revoke session", run: func(ctx context.Context, s *usecase.Service) error {
			return s.RevokeSession(ctx, caller, "00000000-0000-0000-0000-000000000001")
		}},
		{name: "resend verification", run: func(ctx context.Context, s *usecase.Service) error {
			_, err := s.ResendVerification(ctx, caller, ipKeys)
			return err
		}},
		{name: "verify email", arrange: withPassword, run: func(ctx context.Context, s *usecase.Service) error {
			return s.VerifyEmail(ctx, "token", password, ipKeys)
		}},
		{name: "forgot password", run: func(ctx context.Context, s *usecase.Service) error {
			return s.ForgotPassword(ctx, address, ipKeys)
		}},
		{name: "reset password", run: func(ctx context.Context, s *usecase.Service) error {
			_, err := s.ResetPassword(ctx, "token", password, ipKeys)
			return err
		}},
		{name: "delete account", arrange: withPassword, run: func(ctx context.Context, s *usecase.Service) error {
			return s.DeleteAccount(ctx, caller, password, ipKeys)
		}},
		{name: "delete account with Google", identity: gmail,
			arrange: func(f *fixture) { f.repo.byID = domain.Account{ID: "user", GoogleSubject: "sub"} },
			run: func(ctx context.Context, s *usecase.Service) error {
				return s.DeleteAccountWithGoogle(ctx, caller, domain.GoogleProof{Nonce: "n"}, ipKeys)
			}},
		{name: "connect Google", identity: gmail, arrange: withPassword,
			run: func(ctx context.Context, s *usecase.Service) error {
				return s.LinkGoogle(ctx, caller, password, domain.GoogleProof{Nonce: "n"}, ipKeys)
			}},
		{name: "start Google sign-in", run: func(ctx context.Context, s *usecase.Service) error {
			_, err := s.StartGoogleSignIn(ctx, "web", ipKeys)
			return err
		}},
		{name: "first Google sign-in", identity: gmail, run: signIn},
		{name: "Google sign-in that links", identity: gmail, arrange: withPassword, run: signIn},
		{name: "returning Google sign-in", identity: gmail,
			arrange: func(f *fixture) { f.repo.bySubject = &domain.Account{ID: "user", GoogleSubject: "sub"} },
			run:     signIn},
	}
}

func (fl flow) fixture(t *testing.T) *fixture {
	t.Helper()
	f := newFixture(t, fakeGoogle{identity: fl.identity}, nil)
	if fl.arrange != nil {
		fl.arrange(f)
	}
	return f
}

// Every storage call of every request is failed in turn. Before anything is
// committed the failure has to reach the caller, as itself and not as "wrong
// password" or "not signed in", with nothing committed. Once the change is
// made, a failure of what follows must not report it as not made.
func TestStorageFailures(t *testing.T) {
	for _, fl := range flows() {
		t.Run(fl.name, func(t *testing.T) {
			clean := fl.fixture(t)
			if err := fl.run(context.Background(), clean.service); err != nil {
				t.Fatalf("without a failure: %v", err)
			}
			clean.service.Flush()
			calls := clean.repo.calls
			commit := slices.Index(calls, "commit")

			for i, name := range calls {
				f := fl.fixture(t)
				f.repo.failAt = i
				err := fl.run(context.Background(), f.service)
				f.service.Flush()
				switch {
				case commit >= 0 && i > commit:
					if err != nil {
						t.Errorf("%s (call %d) failing after the commit: err = %v", name, i, err)
					}
				case !errors.Is(err, errBoom):
					t.Errorf("%s (call %d) failing: err = %v", name, i, err)
				case f.tx.committed:
					t.Errorf("%s (call %d) failing: committed anyway", name, i)
				}
			}
		})
	}
}

func TestSignupSurvivesAMailFailure(t *testing.T) {
	f := newFixture(t, nil, nil)
	f.mailer.err = errBoom
	creds, err := f.service.Signup(context.Background(), address, "someone", password, "web", "ip", ipKeys)
	f.service.Flush()
	if err != nil || creds == nil || len(f.mailer.sent) != 1 {
		t.Fatalf("creds = %v, err = %v, sent %d", creds, err, len(f.mailer.sent))
	}
}

// A link must not be mailed if its token could not be stored.
func TestNoMailWithoutAStoredToken(t *testing.T) {
	for _, call := range []string{"begin", "LockUser", "DeleteEmailTokens", "InsertEmailToken", "commit", "UserByEmail"} {
		t.Run(call, func(t *testing.T) {
			f := newFixture(t, nil, nil)
			f.repo.accounts[address] = domain.Account{ID: "user", Email: address, Verified: true}
			f.repo.failJob = call
			if err := f.service.ForgotPassword(context.Background(), address, ipKeys); err != nil {
				t.Fatalf("the answer depends on the account: %v", err)
			}
			f.service.Flush()
			if len(f.mailer.sent) != 0 {
				t.Errorf("sent %q", f.mailer.sent[0].Subject)
			}
		})
	}
}

// The account changing underneath a Google sign-in makes it decide again, and
// give up in the end.
func TestGoogleSignInRetriesWhenTheAccountChanges(t *testing.T) {
	identity := domain.GoogleIdentity{Subject: "sub", Email: address, EmailVerified: true, Authoritative: true}
	f := newFixture(t, fakeGoogle{identity: identity}, nil)
	f.repo.accounts[address] = domain.Account{ID: "user", Email: address, Verified: true}
	f.tx.linkErr = domain.ErrAccountChanged

	_, err := f.service.SignInWithGoogle(context.Background(), domain.GoogleProof{Nonce: "n"}, "web", "ip", ipKeys)
	if err != nil || !slices.Equal(f.tx.ops, []string{"link google", "insert session"}) {
		t.Fatalf("err = %v, ops = %q", err, f.tx.ops)
	}

	// Made by another request, but never found by subject: no success to report.
	f.repo.accounts[address] = domain.Account{ID: "user", Email: address, GoogleSubject: "sub"}
	_, err = f.service.SignInWithGoogle(context.Background(), domain.GoogleProof{Nonce: "n"}, "web", "ip", ipKeys)
	if err == nil {
		t.Fatal("signed in to an account that kept changing")
	}
}

func TestVerifierAndHasherFailuresReachTheCaller(t *testing.T) {
	f := newFixture(t, fakeGoogle{err: domain.ErrGoogleUnavailable}, nil)
	f.repo.byID = domain.Account{PasswordHash: "stored"}
	f.hasher.match = true
	ctx, proof := context.Background(), domain.GoogleProof{Nonce: "n"}

	// An outage is not the caller's sign-in failing.
	for name, err := range map[string]error{
		"connect": f.service.LinkGoogle(ctx, caller, password, proof, ipKeys),
		"delete":  f.service.DeleteAccountWithGoogle(ctx, caller, proof, ipKeys),
	} {
		if !errors.Is(err, domain.ErrGoogleUnavailable) {
			t.Errorf("%s: err = %v", name, err)
		}
	}

	f.hasher.err = errBoom
	if _, err := f.service.Signup(ctx, address, "someone", password, "web", "ip", ipKeys); !errors.Is(err, errBoom) {
		t.Errorf("sign up: err = %v", err)
	}
	if len(f.tx.ops) != 0 {
		t.Errorf("ops = %q", f.tx.ops)
	}
}
