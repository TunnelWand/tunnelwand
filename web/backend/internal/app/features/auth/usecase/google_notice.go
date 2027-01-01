package usecase

import (
	"context"
	"log/slog"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// googleChange is what a Google sign-in did that somebody should be told about.
type googleChange int

const (
	googleNoChange googleChange = iota
	// Google was connected to the account that had the address.
	googleLinked
	// An account that never verified the address was removed for a new one.
	googleReplaced
	// A new account was made for an address Google does not run.
	googleUnproven
)

// notice is what the person who signed in is told, empty if nothing.
func (c googleChange) notice() string {
	switch c {
	case googleLinked:
		return `Google sign-in was connected to the TunnelWand account that already had this email address. ` +
			`Its password and signed-in devices still work. If you did not create that account, ` +
			`use "Forgot password?" to take it over, which signs every device out.`
	case googleReplaced:
		return `An earlier TunnelWand account had this email address but never verified it, so it was removed ` +
			`and its devices were signed out. You are signed in to a new account.`
	default:
		return ""
	}
}

// queueGoogleNotice tells the owner of the address what change did, within the
// server-wide cap on verification mail. Nothing the person who signed in chose
// goes into the message.
func (s *Service) queueGoogleNotice(ctx context.Context, userID, email string, change googleChange) {
	var subject, body string
	forgot := s.publicURL + "/forgot-password\n"
	switch change {
	case googleLinked:
		subject = "Google sign-in was added to your TunnelWand account"
		body = "Google sign-in was connected to the TunnelWand account with this email address. " +
			"The account's password and signed-in devices still work.\n\n" +
			"If you did not create this account, or somebody else may know its password, " +
			"choose a new password here, which signs every device out:\n\n" + forgot
	case googleReplaced:
		subject = "Your TunnelWand account was replaced"
		body = "Somebody signed in to TunnelWand with the Google account of this email address. " +
			"An earlier account had the address but never verified it, so it was removed, " +
			"its devices were signed out and a new account was made.\n\n" +
			"If that was you, carry on signing in with Google. To use a password as well, choose one here:\n\n" + forgot
	case googleUnproven:
		subject = "A TunnelWand account was created with your email address"
		body = "A TunnelWand account was created with this email address by signing in with a Google account " +
			"registered on it.\n\n" +
			"If that was you, there is nothing to do. If it was not, take the account over by choosing " +
			"a password here, which signs the other person out and removes their Google sign-in:\n\n" + forgot
	default:
		return
	}
	if s.mailer == nil {
		slog.Warn("email is not configured, no notice sent", "user_id", userID)
		return
	}
	err := s.allowMail(ctx, "mail:verify", s.limits.VerificationMail)
	if err == nil && !s.verifyQueue.add(func(ctx context.Context) {
		if err := s.mailer.Send(ctx, Message{To: email, Subject: subject, Body: body}); err != nil {
			slog.Error("sending account notice failed", "user_id", userID, "error", err)
		}
	}) {
		err = domain.ErrMailBusy
	}
	if err != nil {
		slog.Warn("no account notice sent", "user_id", userID, "error", err)
	}
}
