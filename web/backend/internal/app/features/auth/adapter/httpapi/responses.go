package httpapi

import (
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// User is the account as the API shows it.
type User struct {
	ID            string `json:"id"`
	Email         string `json:"email"`
	Username      string `json:"username"`
	EmailVerified bool   `json:"email_verified"`
}

// Credentials answer sign-up, sign-in and refresh.
type Credentials struct {
	User         User   `json:"user"`
	Token        string `json:"token"`
	RefreshToken string `json:"refresh_token"`
	// ExpiresIn is the life of Token in seconds.
	ExpiresIn int64 `json:"expires_in"`
	// Notice tells the person what a Google sign-in did to an account that
	// already had their address.
	Notice string `json:"notice,omitempty"`
}

// Session is a signed-in device.
type Session struct {
	ID         string    `json:"id"`
	Platform   string    `json:"platform"`
	IPAddress  string    `json:"ip_address"`
	CreatedAt  time.Time `json:"created_at"`
	LastUsedAt time.Time `json:"last_used_at"`
	// Current marks the session making the request.
	Current bool `json:"current"`
}

// GoogleChallenge starts a Google sign-in.
type GoogleChallenge struct {
	// Nonce must be put in the authorization request. It works once.
	Nonce string `json:"nonce"`
	// ClientID is the Google client to sign in with.
	ClientID string `json:"client_id"`
	// ExpiresIn is the life of Nonce in seconds.
	ExpiresIn int64 `json:"expires_in"`
}

func credentials(c *domain.Credentials) Credentials {
	return Credentials{
		User:         User(c.User),
		Token:        c.Token,
		RefreshToken: c.RefreshToken,
		ExpiresIn:    c.ExpiresIn,
		Notice:       c.Notice,
	}
}

// sessions is never nil, so that no sessions is an empty list.
func sessions(list []domain.Session) []Session {
	out := make([]Session, len(list))
	for i, s := range list {
		out[i] = Session(s)
	}
	return out
}
