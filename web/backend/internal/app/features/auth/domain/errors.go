package domain

import (
	"errors"
	"time"
)

// Errors a caller can act on. Their text is not what the API returns.
var (
	ErrEmailTaken          = errors.New("email already registered")
	ErrUsernameTaken       = errors.New("username already taken")
	ErrInvalidCredentials  = errors.New("invalid email or password")
	ErrWrongPassword       = errors.New("wrong password")
	ErrUnauthenticated     = errors.New("not authenticated")
	ErrInvalidRefreshToken = errors.New("invalid refresh token")
	ErrRefreshTokenReused  = errors.New("refresh token reused")
	ErrInvalidEmailToken   = errors.New("invalid or expired email token")
	ErrSessionNotFound     = errors.New("session not found")
	ErrMailUnavailable     = errors.New("email is not configured")
	ErrMailBusy            = errors.New("email limit reached or queue full")
	ErrVerifyNeedsPassword = errors.New("account has no password to verify with")
)

// Errors of Google sign-in. Their text is not what the API returns.
var (
	ErrGoogleNotConfigured = errors.New("google sign-in is not configured")
	ErrGoogleMisconfigured = errors.New("google refused the configured client")
	ErrGoogleUnavailable   = errors.New("google could not be reached")
	ErrGoogleToken         = errors.New("google sign-in failed")
	ErrGoogleEmail         = errors.New("google email address is not verified")
	// ErrGoogleLink means the address has an account that this Google sign-in
	// must not be let into.
	ErrGoogleLink = errors.New("email already has an account")
	// ErrGoogleConfirm means a deletion was not confirmed: the sign-in failed
	// or was for another Google account.
	ErrGoogleConfirm = errors.New("google confirmation failed")
	ErrNoPassword    = errors.New("account has no password")
	// Errors of connecting Google to a signed-in account.
	ErrGoogleLinkFailed    = errors.New("google sign-in to connect failed")
	ErrGoogleOtherEmail    = errors.New("google account has another email address")
	ErrGoogleAlreadyLinked = errors.New("google sign-in is already connected elsewhere")
	ErrEmailUnverified     = errors.New("email address is not verified")
)

// ErrAccountChanged reports that the account changed between being read and
// being written, so the decision has to be made again. It never reaches a
// client.
var ErrAccountChanged = errors.New("account changed")

// InputError is a request that fails validation. Its message is shown to the
// user.
type InputError struct{ Message string }

func (e *InputError) Error() string { return e.Message }

// RateLimitError says how long to wait before trying again.
type RateLimitError struct{ RetryAfter time.Duration }

func (e *RateLimitError) Error() string { return "rate limit exceeded" }
