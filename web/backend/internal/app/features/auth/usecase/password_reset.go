package usecase

import (
	"context"
	"log/slog"
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

const resetPasswordTTL = 30 * time.Minute

// ForgotPassword queues a reset email if the address has an account. The caller
// learns nothing either way: the lookup happens after the response.
func (s *Service) ForgotPassword(ctx context.Context, email string, ipKeys []string) error {
	if err := s.allowIP(ctx, "forgot:ip", ipKeys, s.limits.ForgotIP); err != nil {
		return err
	}
	if s.mailer == nil {
		return domain.ErrMailUnavailable
	}
	email, ok := domain.NormalizeEmail(email)
	if !ok {
		return &domain.InputError{Message: "Enter a valid email address"}
	}
	if err := s.allow(ctx, "forgot:email", email, s.limits.ForgotEmail); err != nil {
		return err
	}
	// Whether there is room does not depend on the address.
	if !s.resetQueue.add(func(ctx context.Context) { s.sendReset(ctx, email) }) {
		return domain.ErrMailBusy
	}
	return nil
}

// ResetPassword sets a new password with an emailed token, signs the account out
// everywhere and unlinks Google: whoever reads the address takes the account
// over, and must not share it with a Google account linked before. It reports
// whether Google was linked.
func (s *Service) ResetPassword(ctx context.Context, token, password string, ipKeys []string) (bool, error) {
	if err := s.allowIP(ctx, "reset:ip", ipKeys, s.limits.ResetIP); err != nil {
		return false, err
	}
	if token == "" {
		return false, domain.ErrInvalidEmailToken
	}
	if err := domain.CheckNewPassword(password); err != nil {
		return false, err
	}
	// Checked before hashing, so that a bad token costs little.
	userID, err := s.repo.EmailTokenOwner(ctx, domain.PurposeResetPassword, tokenHash(token), s.now())
	if err != nil {
		return false, err
	}
	hash, err := s.hasher.Hash(password)
	if err != nil {
		return false, err
	}
	email, unlinked, err := s.resetPassword(ctx, userID, tokenHash(token), hash, s.now())
	if err != nil {
		return false, err
	}
	if err := s.repo.ClearHits(ctx, s.rateKey("login:email", email)); err != nil {
		slog.Error("clearing login counter failed", "error", err)
	}
	slog.Info("password reset", "user_id", userID)
	return unlinked, nil
}

// resetPassword consumes a reset token, sets the new hash, unlinks Google and
// revokes every session. Receiving the token proves ownership of the address, so
// it also counts as verification. It returns the account's email and whether
// Google was linked to it.
func (s *Service) resetPassword(ctx context.Context, userID string, tokenHash []byte, passwordHash string, now time.Time) (string, bool, error) {
	var email string
	var unlinked bool
	err := s.repo.InTx(ctx, func(tx Tx) error {
		linked, found, err := tx.LockGoogleLinked(ctx, userID)
		if err != nil {
			return err
		}
		if !found {
			return domain.ErrInvalidEmailToken
		}
		unlinked = linked
		email, found, err = tx.ResetPassword(ctx, userID, passwordHash, now)
		if err != nil {
			return err
		}
		if !found {
			return domain.ErrInvalidEmailToken
		}
		if err := consumeEmailToken(ctx, tx, domain.PurposeResetPassword, tokenHash, now); err != nil {
			return err
		}
		if err := tx.RevokeUserSessions(ctx, userID, now); err != nil {
			return err
		}
		return tx.DeleteOtherEmailTokens(ctx, userID, tokenHash)
	})
	return email, unlinked, err
}

func (s *Service) sendReset(ctx context.Context, email string) {
	u, found, err := s.repo.UserByEmail(ctx, email)
	if err != nil {
		slog.Error("password reset lookup failed", "error", err)
		return
	}
	if !found {
		return
	}
	// Before a token is issued, which would void the one already in the mail.
	bucket, limit := "mail:reset", s.limits.ResetMail
	if !u.Verified {
		bucket, limit = "mail:reset-unverified", s.limits.UnverifiedResetMail
	}
	if err := s.allowMail(ctx, bucket, limit); err != nil {
		slog.Warn("no password reset email sent", "user_id", u.ID, "error", err)
		return
	}
	// Said before the link is used, as using it is what removes Google.
	warning := ""
	if u.GoogleSubject != "" {
		warning = "\nSetting a new password also removes Google sign-in from this account. To use Google again, " +
			"sign in with the new password and connect it from the desktop app's Profile page.\n"
	}
	token, err := s.newEmailToken(ctx, u.ID, domain.PurposeResetPassword, resetPasswordTTL)
	if err == nil {
		err = s.mailer.Send(ctx, Message{
			To:      u.Email,
			Subject: "Reset your TunnelWand password",
			Body: "Open this link to choose a new password:\n\n" +
				s.emailLink("reset-password", token) +
				"\n\nThe link works once and expires in 30 minutes.\n" +
				"If you did not ask for it, ignore this email. Your password is unchanged.\n" + warning,
		})
	}
	if err != nil {
		slog.Error("sending password reset email failed", "user_id", u.ID, "error", err)
	}
}
