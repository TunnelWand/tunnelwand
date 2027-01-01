package usecase

import (
	"context"
	"log/slog"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// Login signs in. A wrong password and an unknown email are indistinguishable,
// in the answer and in the work done to produce it.
func (s *Service) Login(ctx context.Context, email, password, platform, ip string, ipKeys []string) (*domain.Credentials, error) {
	if err := s.allowIP(ctx, "login:ip", ipKeys, s.limits.LoginIP); err != nil {
		return nil, err
	}
	email, validEmail := domain.NormalizeEmail(email)
	if email == "" || password == "" {
		return nil, &domain.InputError{Message: "Email and password are required"}
	}
	platform, err := domain.NormalizePlatform(platform)
	if err != nil {
		return nil, err
	}
	// No account has such an address, and Postgres rejects some of them (a NUL
	// byte) with an error.
	if !validEmail || len(password) > domain.MaxPasswordBytes {
		return nil, domain.ErrInvalidCredentials
	}
	// The strict limit counts an address per client network, so a stranger who
	// knows the address cannot lock its owner out. The higher limit across all
	// networks still bounds guessing spread over many of them.
	pair := email + "\x00" + ipKeys[len(ipKeys)-1]
	if err := s.allow(ctx, "login:pair", pair, s.limits.LoginEmail); err != nil {
		return nil, err
	}
	everywhere := s.limits.LoginEmail
	everywhere.Max *= allNetworksFactor
	if err := s.allow(ctx, "login:email", email, everywhere); err != nil {
		return nil, err
	}

	// u is empty if no account has the address.
	u, _, err := s.repo.UserByEmail(ctx, email)
	if err != nil {
		return nil, err
	}
	// Neither an unknown address nor an account that only uses Google has a
	// hash. Both must cost as much as a wrong password, or they could be told
	// apart.
	hash := u.PasswordHash
	if hash == "" {
		hash = s.hasher.Dummy()
	}
	if !s.hasher.Verify(hash, password) || u.PasswordHash == "" {
		return nil, domain.ErrInvalidCredentials
	}

	refresh, err := randomToken()
	if err != nil {
		return nil, err
	}
	now := s.now()
	var sessionID string
	err = s.repo.InTx(ctx, func(tx Tx) error {
		ok, err := tx.PasswordUnchanged(ctx, u.ID, u.PasswordHash, LockShare)
		if err != nil {
			return err
		}
		if !ok {
			return domain.ErrInvalidCredentials
		}
		sessionID, err = tx.InsertSession(ctx, u.ID, platform, ip, tokenHash(refresh), now, now.Add(s.refreshTTL))
		return err
	})
	if err != nil {
		return nil, err
	}
	for _, key := range [][]byte{s.rateKey("login:pair", pair), s.rateKey("login:email", email)} {
		if err := s.repo.ClearHits(ctx, key); err != nil {
			slog.Error("clearing login counter failed", "error", err)
		}
	}
	return s.credentials(u, sessionID, platform, refresh), nil
}
