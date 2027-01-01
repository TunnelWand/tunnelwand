// Package usecase adds sign-ups to the waiting list.
package usecase

import (
	"context"
	"crypto/hmac"
	"crypto/sha256"
	"time"

	account "tunnelwand-backend/internal/app/features/auth/domain"
	"tunnelwand-backend/internal/app/features/waitlist/domain"
)

// widePrefixFactor is how much more than one /64 a whole IPv6 /48 may do, as in
// auth.
const widePrefixFactor = 4

// Repository stores the waiting list. There is deliberately nothing to read it
// with.
type Repository interface {
	// Save adds s, or replaces the entry with its email address.
	Save(ctx context.Context, s domain.Signup, now time.Time) error
}

// Counter counts events in fixed windows.
type Counter interface {
	// Hit counts one event against key and returns how many the current window
	// has had and when it started.
	Hit(ctx context.Context, key []byte, window time.Duration, now time.Time) (int, time.Time, error)
}

// Options configure a Service.
type Options struct {
	Repo    Repository
	Counter Counter
	// Key is the server's secret, which rate-limit keys are derived from.
	Key    []byte
	Limits domain.Limits
	// Now is the clock.
	Now func() time.Time
}

// Service is the waiting list's logic.
type Service struct {
	o          Options
	rateSecret []byte
}

// New builds a Service.
func New(o Options) *Service {
	mac := hmac.New(sha256.New, o.Key)
	mac.Write([]byte("tunnelwand waitlist rate limit keys"))
	return &Service{o: o, rateSecret: mac.Sum(nil)}
}

// Join puts s on the list. It succeeds alike for a new address and a listed one.
// ipKeys are the caller's rate-limit networks, as given by
// clientip.RateLimitKeys.
func (s *Service) Join(ctx context.Context, signup domain.Signup, ipKeys []string) error {
	for i, ip := range ipKeys {
		limit := s.o.Limits.IP
		if i > 0 {
			limit.Max *= widePrefixFactor
		}
		if err := s.allow(ctx, "ip", ip, limit); err != nil {
			return err
		}
	}
	signup, err := signup.Validate()
	if err != nil {
		return err
	}
	if err := s.allow(ctx, "email", signup.Email, s.o.Limits.Email); err != nil {
		return err
	}
	return s.o.Repo.Save(ctx, signup, s.o.Now())
}

// allow counts one event. The counter is named by a keyed hash, so no address is
// stored in it. A failing counter refuses the request.
func (s *Service) allow(ctx context.Context, bucket, subject string, limit account.Limit) error {
	mac := hmac.New(sha256.New, s.rateSecret)
	mac.Write([]byte(bucket + "\x00" + subject))
	now := s.o.Now()
	hits, start, err := s.o.Counter.Hit(ctx, mac.Sum(nil), limit.Window, now)
	if err != nil {
		return err
	}
	if hits > limit.Max {
		return &account.RateLimitError{RetryAfter: max(start.Add(limit.Window).Sub(now), time.Second)}
	}
	return nil
}
