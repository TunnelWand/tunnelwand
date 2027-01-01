package usecase

import (
	"context"
	"log/slog"
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

const verifyEmailTTL = 24 * time.Hour

// ResendVerification queues a new verification email. It reports whether one
// was needed.
func (s *Service) ResendVerification(ctx context.Context, p domain.Principal, ipKeys []string) (bool, error) {
	if err := s.allowIP(ctx, "resend:ip", ipKeys, s.limits.ResendIP); err != nil {
		return false, err
	}
	if p.EmailVerified {
		return false, nil
	}
	// Verifying asks for the password, so the link would be of no use.
	if !p.HasPassword {
		return false, domain.ErrVerifyNeedsPassword
	}
	if s.mailer == nil {
		return false, domain.ErrMailUnavailable
	}
	if err := s.allow(ctx, "resend:email", p.Email, s.limits.ResendEmail); err != nil {
		return false, err
	}
	if err := s.queueVerification(ctx, p.UserID, p.Email); err != nil {
		return false, err
	}
	return true, nil
}

// queueVerification queues a verification email, within the server-wide cap. It
// returns domain.ErrMailBusy if the message will not be sent.
func (s *Service) queueVerification(ctx context.Context, userID, email string) error {
	if err := s.allowMail(ctx, "mail:verify", s.limits.VerificationMail); err != nil {
		return err
	}
	if !s.verifyQueue.add(func(ctx context.Context) { s.sendVerification(ctx, userID, email) }) {
		return domain.ErrMailBusy
	}
	return nil
}

// VerifyEmail consumes a verification token. The account's password is needed
// too: the owner of an address somebody else signed up with must not be able to
// verify that person's account by following the link.
func (s *Service) VerifyEmail(ctx context.Context, token, password string, ipKeys []string) error {
	if err := s.allowIP(ctx, "verify:ip", ipKeys, s.limits.VerifyIP); err != nil {
		return err
	}
	if token == "" {
		return domain.ErrInvalidEmailToken
	}
	if password == "" {
		return &domain.InputError{Message: "Password is required"}
	}
	userID, err := s.repo.EmailTokenOwner(ctx, domain.PurposeVerifyEmail, tokenHash(token), s.now())
	if err != nil {
		return err
	}
	u, found, err := s.repo.UserByID(ctx, userID)
	if err != nil {
		return err
	}
	if !found {
		return domain.ErrInvalidEmailToken
	}
	if err := s.allow(ctx, "verify:email", u.Email, s.limits.VerifyEmail); err != nil {
		return err
	}
	if len(password) > domain.MaxPasswordBytes || !s.hasher.Verify(u.PasswordHash, password) {
		return domain.ErrWrongPassword
	}
	// A password reset in the meantime has voided the token, so this fails.
	return s.verifyEmail(ctx, userID, tokenHash(token), s.now())
}

// verifyEmail consumes the verification token of userID.
func (s *Service) verifyEmail(ctx context.Context, userID string, hash []byte, now time.Time) error {
	return s.repo.InTx(ctx, func(tx Tx) error {
		if err := tx.MarkEmailVerified(ctx, userID, now); err != nil {
			return err
		}
		return consumeEmailToken(ctx, tx, domain.PurposeVerifyEmail, hash, now)
	})
}

func (s *Service) sendVerification(ctx context.Context, userID, email string) {
	token, err := s.newEmailToken(ctx, userID, domain.PurposeVerifyEmail, verifyEmailTTL)
	if err == nil {
		err = s.mailer.Send(ctx, Message{
			To:      email,
			Subject: "Verify your TunnelWand email",
			// Nothing the person signing up chose goes into this message: the
			// address may well not be theirs.
			Body: "A TunnelWand account was created with this email address.\n\n" +
				"If you created it, open this link and enter the account's password to verify the address:\n\n" +
				s.emailLink("verify-email", token) +
				"\n\nThe link works once and expires in 24 hours.\n\n" +
				"If you did not create it, do not verify it. To take the account over, " +
				"which signs the other person out, choose a new password here:\n\n" +
				s.publicURL + "/forgot-password\n",
		})
	}
	if err != nil {
		slog.Error("sending verification email failed", "user_id", userID, "error", err)
	}
}
