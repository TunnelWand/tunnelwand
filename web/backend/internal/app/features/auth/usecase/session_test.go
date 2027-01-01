package usecase_test

import (
	"context"
	"errors"
	"slices"
	"testing"
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

func (f *fixture) refresh() error {
	_, err := f.service.Refresh(context.Background(), "token", "ip", []string{"ip"})
	return err
}

func TestRefreshReuseCommitsTheRevocation(t *testing.T) {
	f := newFixture(t, nil, nil)
	f.tx.tokenUsed = true

	if err := f.refresh(); !errors.Is(err, domain.ErrRefreshTokenReused) {
		t.Fatalf("err = %v", err)
	}
	if want := []string{"lock session", "use token", "revoke session"}; !slices.Equal(f.tx.ops, want) {
		t.Errorf("ops = %q, want %q", f.tx.ops, want)
	}
	if !f.tx.committed {
		t.Error("the revocation was rolled back")
	}
}

// A refused refresh must leave the token usable: marking it used is rolled back.
func TestRefreshOverTheSessionLimitRollsBack(t *testing.T) {
	limit := domain.Limit{Max: 3, Window: time.Minute}
	f := newFixture(t, nil, func(l *domain.Limits) { l.RefreshSession = limit })
	f.tx.issued, f.tx.oldest = limit.Max, now.Add(-20*time.Second)

	var limited *domain.RateLimitError
	if err := f.refresh(); !errors.As(err, &limited) || limited.RetryAfter != 40*time.Second {
		t.Fatalf("err = %#v", err)
	}
	if f.tx.committed || slices.Contains(f.tx.ops, "insert token") {
		t.Errorf("committed = %v, ops = %q", f.tx.committed, f.tx.ops)
	}
}

// A blocked host must not use up what its wider network may do.
func TestRefusedRequestIsNotCountedAgainstTheWiderNetwork(t *testing.T) {
	f := newFixture(t, nil, func(l *domain.Limits) { l.LogoutIP = domain.Limit{Max: 1, Window: time.Minute} })
	logout := func() error {
		return f.service.Logout(context.Background(), "", "", []string{"narrow", "wide"})
	}
	// Nothing to sign out of, so a request that is let through ends here.
	if err := logout(); !errors.Is(err, domain.ErrUnauthenticated) {
		t.Fatalf("err = %v", err)
	}
	var limited *domain.RateLimitError
	if err := logout(); !errors.As(err, &limited) {
		t.Fatalf("err = %v", err)
	}
	total := 0
	for _, n := range f.repo.hits {
		total += n
	}
	// Narrow and wide once, then narrow only.
	if total != 3 {
		t.Errorf("counted %d times, want 3", total)
	}
}
