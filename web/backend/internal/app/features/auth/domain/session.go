package domain

import "time"

// Credentials are what a client gets on sign-up, sign-in and refresh.
type Credentials struct {
	User         User
	Token        string
	RefreshToken string
	// ExpiresIn is the life of Token in seconds.
	ExpiresIn int64
	// Notice tells the person what a Google sign-in did to an account that
	// already had their address.
	Notice string
}

// Session is a signed-in device.
type Session struct {
	ID         string
	Platform   string
	IPAddress  string
	CreatedAt  time.Time
	LastUsedAt time.Time
	// Current marks the session making the request.
	Current bool
}

// Principal is the caller behind a valid access token and a live session.
type Principal struct {
	UserID        string
	SessionID     string
	Email         string
	Username      string
	EmailVerified bool
	Platform      string
	HasPassword   bool
	GoogleLinked  bool
}

// AccessClaims identifies the session an access token was issued for.
type AccessClaims struct {
	UserID    string
	SessionID string
}

// TokenPurpose says what an emailed token may be used for.
type TokenPurpose string

// Purposes of an emailed token.
const (
	PurposeVerifyEmail   TokenPurpose = "verify_email"
	PurposeResetPassword TokenPurpose = "reset_password"
)
