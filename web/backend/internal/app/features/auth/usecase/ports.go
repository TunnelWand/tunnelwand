package usecase

import (
	"context"
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// Clock tells the time.
type Clock func() time.Time

// Message is a plain-text email to one recipient.
type Message struct {
	To      string
	Subject string
	Body    string
}

// Mailer delivers a message.
type Mailer interface {
	Send(ctx context.Context, msg Message) error
}

// PasswordHasher hashes and checks passwords. Hashing is deliberately slow.
type PasswordHasher interface {
	Hash(password string) (string, error)
	Verify(encoded, password string) bool
	// Dummy is a hash that no password matches. Verifying against it makes an
	// account without a password cost the same as a wrong password.
	Dummy() string
}

// TokenIssuer issues and checks access tokens.
type TokenIssuer interface {
	Issue(userID, sessionID, email, platform string) string
	// Parse returns domain.ErrUnauthenticated for any token that is not valid.
	Parse(token string) (domain.AccessClaims, error)
	TTL() time.Duration
}

// GoogleVerifier turns what a client got from Google into an identity.
type GoogleVerifier interface {
	// ClientID returns the Google client of a platform, empty if that platform
	// cannot sign in with Google.
	ClientID(platform string) string
	// Identify checks the proof's ID token, or the one its authorization code
	// is redeemed for, including that it carries the proof's nonce. It does not
	// check that the nonce was issued here, nor that the address is verified.
	Identify(ctx context.Context, proof domain.GoogleProof) (domain.GoogleIdentity, error)
}
