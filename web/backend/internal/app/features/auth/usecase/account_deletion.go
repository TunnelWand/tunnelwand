package usecase

import (
	"context"
	"errors"
	"log/slog"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// DeleteAccount removes the caller's account after checking the password again.
func (s *Service) DeleteAccount(ctx context.Context, p domain.Principal, password string, ipKeys []string) error {
	if err := s.allowIP(ctx, "delete:ip", ipKeys, s.limits.DeleteIP); err != nil {
		return err
	}
	if password == "" {
		return &domain.InputError{Message: "Password is required"}
	}
	if err := s.allow(ctx, "delete:email", p.Email, s.limits.DeleteEmail); err != nil {
		return err
	}
	u, found, err := s.repo.UserByID(ctx, p.UserID)
	if err != nil {
		return err
	}
	if !found {
		return domain.ErrUnauthenticated
	}
	if u.PasswordHash == "" {
		return domain.ErrNoPassword
	}
	if len(password) > domain.MaxPasswordBytes || !s.hasher.Verify(u.PasswordHash, password) {
		return domain.ErrWrongPassword
	}
	return s.deleteAccount(ctx, u, func(tx Tx) error {
		ok, err := tx.PasswordUnchanged(ctx, u.ID, u.PasswordHash, LockUpdate)
		if err == nil && !ok {
			return domain.ErrWrongPassword
		}
		return err
	})
}

// DeleteAccountWithGoogle removes the caller's account after a fresh Google
// sign-in to the Google account linked to it.
func (s *Service) DeleteAccountWithGoogle(ctx context.Context, p domain.Principal, proof domain.GoogleProof, ipKeys []string) error {
	if err := s.allowIP(ctx, "delete:ip", ipKeys, s.limits.DeleteIP); err != nil {
		return err
	}
	if err := s.allow(ctx, "delete:email", p.Email, s.limits.DeleteEmail); err != nil {
		return err
	}
	// The nonce is what makes the sign-in fresh: it was handed out at most
	// googleNonceTTL ago and has not been used.
	id, err := s.googleIdentify(ctx, proof)
	if errors.Is(err, domain.ErrGoogleToken) || errors.Is(err, domain.ErrGoogleEmail) {
		slog.Warn("account deletion not confirmed", "user_id", p.UserID, "error", err)
		return domain.ErrGoogleConfirm
	}
	if err != nil {
		return err
	}
	u, found, err := s.repo.UserByID(ctx, p.UserID)
	if err != nil {
		return err
	}
	if !found {
		return domain.ErrUnauthenticated
	}
	if u.GoogleSubject != id.Subject {
		return domain.ErrGoogleConfirm
	}
	return s.deleteAccount(ctx, u, func(tx Tx) error {
		ok, err := tx.GoogleSubjectUnchanged(ctx, u.ID, id.Subject, LockUpdate)
		if err == nil && !ok {
			return domain.ErrGoogleConfirm
		}
		return err
	})
}

// deleteAccount removes u once confirm, run in the same transaction, has locked
// the account and found the proof still good.
func (s *Service) deleteAccount(ctx context.Context, u domain.Account, confirm func(Tx) error) error {
	// The counters of the account's own actions go with it. Those that stop
	// an address being mailed repeatedly stay until their window ends:
	// otherwise deleting and signing up again would reset them.
	var counters [][]byte
	for _, bucket := range []string{"login:email", "verify:email", "delete:email", "link:email"} {
		counters = append(counters, s.rateKey(bucket, u.Email))
	}
	if err := s.deleteUser(ctx, u.ID, counters, confirm); err != nil {
		return err
	}
	slog.Info("account deleted", "user_id", u.ID)
	return nil
}

// deleteUser removes the account and the given rate-limit counters; sessions
// and tokens go with the account. confirm runs first, in the same transaction,
// and locks the account.
func (s *Service) deleteUser(ctx context.Context, userID string, counters [][]byte, confirm func(Tx) error) error {
	return s.repo.InTx(ctx, func(tx Tx) error {
		if err := confirm(tx); err != nil {
			return err
		}
		for _, key := range counters {
			if err := tx.DeleteRateLimit(ctx, key); err != nil {
				return err
			}
		}
		return tx.DeleteUser(ctx, userID)
	})
}
