package usecase

import (
	"context"
	"crypto/hmac"
	"crypto/sha256"
	"errors"
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// widePrefixFactor is how much more than one /64 a whole IPv6 /48 may do.
const widePrefixFactor = 4

// rateKeySecret derives the key that rate-limit subjects are hashed with from
// the server's secret.
func rateKeySecret(key []byte) []byte {
	mac := hmac.New(sha256.New, key)
	mac.Write([]byte("tunnelwand rate limit keys"))
	return mac.Sum(nil)
}

// allNetworksFactor is how many times LoginEmail an address may be tried from
// all networks together.
const allNetworksFactor = 10

// rateKey names a counter. It is a keyed hash, so that a copy of the database
// alone cannot be used to check whether an email address is in it.
func (s *Service) rateKey(bucket, subject string) []byte {
	mac := hmac.New(sha256.New, s.rateSecret)
	mac.Write([]byte(bucket + "\x00" + subject))
	return mac.Sum(nil)
}

// allow counts one event and returns a *domain.RateLimitError once the limit is
// passed. A database failure is returned as is, so the caller fails closed.
func (s *Service) allow(ctx context.Context, bucket, subject string, limit domain.Limit) error {
	now := s.now()
	hits, start, err := s.repo.Hit(ctx, s.rateKey(bucket, subject), limit.Window, now)
	if err != nil {
		return err
	}
	if hits > limit.Max {
		return &domain.RateLimitError{RetryAfter: max(start.Add(limit.Window).Sub(now), time.Second)}
	}
	return nil
}

// allowIP applies a per-IP limit to each network the client is counted in, as
// given by clientip.RateLimitKeys. A request refused by a narrow network is not
// counted against a wider one, so one blocked host does not block its
// neighbours.
func (s *Service) allowIP(ctx context.Context, bucket string, ipKeys []string, limit domain.Limit) error {
	for i, key := range ipKeys {
		l := limit
		if i > 0 {
			l.Max *= widePrefixFactor
		}
		if err := s.allow(ctx, bucket, key, l); err != nil {
			return err
		}
	}
	return nil
}

// allowMail counts one message against a server-wide cap.
func (s *Service) allowMail(ctx context.Context, bucket string, limit domain.Limit) error {
	err := s.allow(ctx, bucket, "all", limit)
	var limited *domain.RateLimitError
	if errors.As(err, &limited) {
		return domain.ErrMailBusy
	}
	return err
}
