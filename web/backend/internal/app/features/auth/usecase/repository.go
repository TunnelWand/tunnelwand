package usecase

import (
	"context"
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// Repository is the store of accounts, sessions and single-use values. Each
// method outside InTx is atomic on its own.
type Repository interface {
	// InTx runs fn in one transaction, committed if fn returns nil and rolled
	// back otherwise.
	InTx(ctx context.Context, fn func(Tx) error) error

	UserByEmail(ctx context.Context, email string) (domain.Account, bool, error)
	UserByID(ctx context.Context, id string) (domain.Account, bool, error)
	UserByGoogleSubject(ctx context.Context, subject string) (domain.Account, bool, error)

	// ActiveSession returns the owner of a session that is neither revoked nor
	// expired.
	ActiveSession(ctx context.Context, sessionID, userID string, now time.Time) (domain.Principal, bool, error)
	Sessions(ctx context.Context, userID string, now time.Time) ([]domain.Session, error)
	// RevokeSession revokes one live session of userID, reporting whether there
	// was one.
	RevokeSession(ctx context.Context, sessionID, userID string, now time.Time) (bool, error)
	// RevokeByRefreshToken revokes the session that a refresh token, current or
	// rotated, belongs to.
	RevokeByRefreshToken(ctx context.Context, hash []byte, now time.Time) error

	// EmailTokenOwner returns the user of an unused, unexpired token without
	// consuming it, or domain.ErrInvalidEmailToken.
	EmailTokenOwner(ctx context.Context, purpose domain.TokenPurpose, hash []byte, now time.Time) (string, error)

	InsertNonce(ctx context.Context, hash []byte, expires time.Time) error
	// ConsumeNonce reports whether the nonce was issued and unused. Only one
	// caller can succeed.
	ConsumeNonce(ctx context.Context, hash []byte, now time.Time) (bool, error)

	// Hit counts one event against key and returns the count in the current
	// window and when that window began.
	Hit(ctx context.Context, key []byte, window time.Duration, now time.Time) (int, time.Time, error)
	ClearHits(ctx context.Context, key []byte) error

	// Purge removes rows that can no longer affect any request.
	Purge(ctx context.Context, now time.Time, refreshTTL time.Duration) error
}

// Lock is how strongly a transaction locks a row it reads.
type Lock int

const (
	// LockShare keeps others from changing the row.
	LockShare Lock = iota
	// LockUpdate keeps others from changing or locking it.
	LockUpdate
)

// Tx is what can be done inside a transaction. Every transaction that touches
// more than one of users, sessions and tokens locks them in the order user,
// session, token, which keeps them from deadlocking.
type Tx interface {
	// Users.

	// InsertUser reports domain.ErrEmailTaken or domain.ErrUsernameTaken on a
	// duplicate, and domain.ErrAccountChanged if the Google subject has an
	// account by now.
	InsertUser(ctx context.Context, u domain.Account, now time.Time) error
	// UserByID reads an account without locking it.
	UserByID(ctx context.Context, id string) (domain.Account, bool, error)
	// LockUser locks a user row against other writers, and fails if there is
	// none.
	LockUser(ctx context.Context, userID string) error
	// PasswordUnchanged locks the user row and reports whether the password
	// hash is still the one that was checked. It closes the window in which a
	// password reset or account deletion could run between checking a password
	// and acting on it.
	PasswordUnchanged(ctx context.Context, userID, hash string, lock Lock) (bool, error)
	// GoogleSubjectUnchanged locks the user row and reports whether it is still
	// connected to subject.
	GoogleSubjectUnchanged(ctx context.Context, userID, subject string, lock Lock) (bool, error)
	// LockGoogleLinked locks the user row and reports whether Google is
	// connected to it.
	LockGoogleLinked(ctx context.Context, userID string) (linked, found bool, err error)
	// LinkVerifiedGoogle connects subject to a verified account that has no
	// Google account, reporting whether there was such an account. It reports
	// domain.ErrAccountChanged if subject has another account by now.
	LinkVerifiedGoogle(ctx context.Context, userID, subject string, now time.Time) (bool, error)
	// LinkGoogle connects subject to an account that has no other, and marks
	// its address verified. It reports false if the account has another Google
	// account, and domain.ErrGoogleAlreadyLinked if subject has another
	// account.
	LinkGoogle(ctx context.Context, userID, subject string, now time.Time) (bool, error)
	MarkEmailVerified(ctx context.Context, userID string, now time.Time) error
	// ResetPassword sets the hash, unlinks Google, marks the address verified
	// and returns it.
	ResetPassword(ctx context.Context, userID, passwordHash string, now time.Time) (email string, found bool, err error)
	// DeleteUnverifiedUser removes an account that never verified its address,
	// reporting whether there was one.
	DeleteUnverifiedUser(ctx context.Context, userID string) (bool, error)
	// DeleteUser removes the account, and its sessions and tokens with it.
	DeleteUser(ctx context.Context, userID string) error

	// Sessions and refresh tokens.

	// InsertSession creates a session and its first refresh token, returning
	// the session's ID.
	InsertSession(ctx context.Context, userID, platform, ip string, refreshHash []byte, now, expires time.Time) (string, error)
	// RefreshTokenSession finds the session of a refresh token, current or
	// rotated.
	RefreshTokenSession(ctx context.Context, hash []byte) (string, bool, error)
	// LockSession locks a session and reports whether it is neither revoked nor
	// expired.
	LockSession(ctx context.Context, sessionID string, now time.Time) (userID, platform string, live bool, err error)
	// UseRefreshToken marks the token used, reporting false if it already was.
	UseRefreshToken(ctx context.Context, hash []byte, now time.Time) (bool, error)
	// RefreshTokensSince counts the tokens issued to a session after since, and
	// returns when the oldest of them was.
	RefreshTokensSince(ctx context.Context, sessionID string, since time.Time) (int, time.Time, error)
	InsertRefreshToken(ctx context.Context, sessionID string, hash []byte, now time.Time) error
	RenewSession(ctx context.Context, sessionID, ip string, now, expires time.Time) error
	RevokeSessionByID(ctx context.Context, sessionID string, now time.Time) error
	RevokeUserSessions(ctx context.Context, userID string, now time.Time) error

	// Emailed tokens.

	InsertEmailToken(ctx context.Context, userID string, purpose domain.TokenPurpose, hash []byte, now, expires time.Time) error
	// ConsumeEmailToken marks the token used. Only one caller can succeed.
	ConsumeEmailToken(ctx context.Context, purpose domain.TokenPurpose, hash []byte, now time.Time) (bool, error)
	DeleteEmailTokens(ctx context.Context, userID string, purpose domain.TokenPurpose) error
	DeleteOtherEmailTokens(ctx context.Context, userID string, keep []byte) error

	// Rate limits.

	DeleteRateLimit(ctx context.Context, key []byte) error
}
