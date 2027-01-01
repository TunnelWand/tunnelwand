package usecase

import (
	"context"
	"log/slog"
	"strings"

	"github.com/google/uuid"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// Signup creates an account and signs it in.
func (s *Service) Signup(ctx context.Context, email, username, password, platform, ip string, ipKeys []string) (*domain.Credentials, error) {
	if err := s.allowIP(ctx, "signup:ip", ipKeys, s.limits.SignupIP); err != nil {
		return nil, err
	}
	email, ok := domain.NormalizeEmail(email)
	if !ok {
		return nil, &domain.InputError{Message: "Enter a valid email address"}
	}
	username = strings.TrimSpace(username)
	if err := domain.CheckUsername(username); err != nil {
		return nil, err
	}
	if err := domain.CheckNewPassword(password); err != nil {
		return nil, err
	}
	platform, err := domain.NormalizePlatform(platform)
	if err != nil {
		return nil, err
	}
	if err := s.allow(ctx, "signup:email", email, s.limits.SignupEmail); err != nil {
		return nil, err
	}

	hash, err := s.hasher.Hash(password)
	if err != nil {
		return nil, err
	}
	refresh, err := randomToken()
	if err != nil {
		return nil, err
	}
	u := domain.Account{ID: uuid.NewString(), Email: email, Username: username, PasswordHash: hash}
	now := s.now()
	var sessionID string
	err = s.repo.InTx(ctx, func(tx Tx) error {
		if err := tx.InsertUser(ctx, u, now); err != nil {
			return err
		}
		sessionID, err = tx.InsertSession(ctx, u.ID, platform, ip, tokenHash(refresh), now, now.Add(s.refreshTTL))
		return err
	})
	if err != nil {
		return nil, err
	}

	// The account exists either way; the address can be verified later.
	if s.mailer == nil {
		slog.Warn("email is not configured, no verification email sent", "user_id", u.ID)
	} else if err := s.queueVerification(ctx, u.ID, u.Email); err != nil {
		slog.Warn("no verification email sent", "user_id", u.ID, "error", err)
	}
	return s.credentials(u, sessionID, platform, refresh), nil
}
