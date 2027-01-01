package usecase

import (
	"context"
	"errors"
	"log/slog"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// LinkGoogle connects Google sign-in to the caller's account. The caller proves
// the account with its password, so that a stolen session cannot add a way in,
// and the Google account has to be one of the account's own email address. An
// address Google does not run must have been verified first.
func (s *Service) LinkGoogle(ctx context.Context, p domain.Principal, password string, proof domain.GoogleProof, ipKeys []string) error {
	if err := s.allowIP(ctx, "link:ip", ipKeys, s.limits.LinkIP); err != nil {
		return err
	}
	if password == "" {
		return &domain.InputError{Message: "Password is required"}
	}
	if err := s.allow(ctx, "link:email", p.Email, s.limits.LinkEmail); err != nil {
		return err
	}
	u, found, err := s.repo.UserByID(ctx, p.UserID)
	if err != nil {
		return err
	}
	if !found {
		return domain.ErrUnauthenticated
	}
	// Only an account that already signs in with Google has no password.
	if u.PasswordHash == "" {
		return domain.ErrGoogleAlreadyLinked
	}
	if len(password) > domain.MaxPasswordBytes || !s.hasher.Verify(u.PasswordHash, password) {
		return domain.ErrWrongPassword
	}
	id, err := s.googleIdentify(ctx, proof)
	if errors.Is(err, domain.ErrGoogleToken) || errors.Is(err, domain.ErrGoogleEmail) {
		slog.Warn("connecting Google refused", "user_id", p.UserID, "error", err)
		return domain.ErrGoogleLinkFailed
	}
	if err != nil {
		return err
	}
	if id.Email != u.Email {
		return domain.ErrGoogleOtherEmail
	}
	if !u.Verified && !id.Authoritative {
		return domain.ErrEmailUnverified
	}
	now := s.now()
	err = s.repo.InTx(ctx, func(tx Tx) error {
		ok, err := tx.PasswordUnchanged(ctx, u.ID, u.PasswordHash, LockUpdate)
		if err != nil {
			return err
		}
		if !ok {
			return domain.ErrWrongPassword
		}
		// This proves the address: it was checked above that Google vouches for
		// it or that it was verified before.
		linked, err := tx.LinkGoogle(ctx, u.ID, id.Subject, now)
		if err == nil && !linked {
			return domain.ErrGoogleAlreadyLinked
		}
		return err
	})
	if err != nil {
		return err
	}
	if u.GoogleSubject == "" {
		s.queueGoogleNotice(ctx, u.ID, u.Email, googleLinked)
	}
	return nil
}
