package postgres

import (
	"context"
	"errors"
	"testing"
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
	"tunnelwand-backend/internal/app/features/auth/usecase"
)

var (
	first = domain.Account{ID: "00000000-0000-0000-0000-000000000001", Email: "a@example.com",
		Username: "first", GoogleSubject: "taken-subject"}
	second = domain.Account{ID: "00000000-0000-0000-0000-000000000002", Email: "b@example.com",
		Username: "second", PasswordHash: "hash", Verified: true}
)

func inTx(r *Repository, fn func(usecase.Tx) error) error {
	return r.InTx(context.Background(), fn)
}

func seeded(t *testing.T) *Repository {
	t.Helper()
	r := New(purgeTestDB(t))
	for _, u := range []domain.Account{first, second} {
		if err := inTx(r, func(tx usecase.Tx) error { return tx.InsertUser(context.Background(), u, time.Now()) }); err != nil {
			t.Fatal(err)
		}
	}
	return r
}

// The use cases act on these errors, so the constraint names have to match.
func TestConstraintViolationsBecomeDomainErrors(t *testing.T) {
	r := seeded(t)
	ctx := context.Background()
	third := domain.Account{ID: "00000000-0000-0000-0000-000000000003", Email: "c@example.com",
		Username: "third", PasswordHash: "hash"}
	insert := func(change func(*domain.Account)) func(usecase.Tx) error {
		u := third
		change(&u)
		return func(tx usecase.Tx) error { return tx.InsertUser(ctx, u, time.Now()) }
	}
	for name, tc := range map[string]struct {
		step func(usecase.Tx) error
		want error
	}{
		"email":    {insert(func(u *domain.Account) { u.Email = first.Email }), domain.ErrEmailTaken},
		"username": {insert(func(u *domain.Account) { u.Username = first.Username }), domain.ErrUsernameTaken},
		"google subject": {insert(func(u *domain.Account) { u.GoogleSubject = first.GoogleSubject }),
			domain.ErrAccountChanged},
		// Connected to another account between the lookup and the link.
		"linking a verified account": {func(tx usecase.Tx) error {
			_, err := tx.LinkVerifiedGoogle(ctx, second.ID, first.GoogleSubject, time.Now())
			return err
		}, domain.ErrAccountChanged},
		"linking a signed-in account": {func(tx usecase.Tx) error {
			_, err := tx.LinkGoogle(ctx, second.ID, first.GoogleSubject, time.Now())
			return err
		}, domain.ErrGoogleAlreadyLinked},
	} {
		if err := inTx(r, tc.step); !errors.Is(err, tc.want) {
			t.Errorf("%s: err = %v, want %v", name, err, tc.want)
		}
	}
}

func TestInTxRollsBack(t *testing.T) {
	r := seeded(t)
	ctx := context.Background()
	failed := errors.New("failed")
	remove := func(tx usecase.Tx) {
		if err := tx.DeleteUser(ctx, first.ID); err != nil {
			t.Fatal(err)
		}
	}
	present := func(after string) {
		t.Helper()
		if _, found, err := r.UserByID(ctx, first.ID); err != nil || !found {
			t.Errorf("after %s: found = %v, err = %v", after, found, err)
		}
	}

	if err := inTx(r, func(tx usecase.Tx) error { remove(tx); return failed }); !errors.Is(err, failed) {
		t.Errorf("err = %v", err)
	}
	present("an error")

	func() {
		defer func() { _ = recover() }()
		_ = inTx(r, func(tx usecase.Tx) error { remove(tx); panic("handler") })
	}()
	present("a panic")
}

// A query that could not run must not read as "no such row".
func TestFailedQueriesAreNotEmptyResults(t *testing.T) {
	r := seeded(t)
	ctx, cancel := context.WithCancel(context.Background())
	cancel()
	now := time.Now()

	for name, query := range map[string]func() error{
		"user": func() error { _, _, err := r.UserByEmail(ctx, first.Email); return err },
		"session": func() error {
			_, _, err := r.ActiveSession(ctx, first.ID, first.ID, now)
			return err
		},
		"sessions": func() error { _, err := r.Sessions(ctx, first.ID, now); return err },
		"email token": func() error {
			_, err := r.EmailTokenOwner(ctx, domain.PurposeResetPassword, []byte{1}, now)
			return err
		},
		"nonce": func() error { _, err := r.ConsumeNonce(ctx, []byte{1}, now); return err },
		"purge": func() error { return r.Purge(ctx, now, time.Hour) },
	} {
		if err := query(); !errors.Is(err, context.Canceled) {
			t.Errorf("%s: err = %v", name, err)
		}
	}
}
