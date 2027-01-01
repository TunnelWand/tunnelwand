package postgres

import (
	"context"
	"database/sql"
	"errors"
	"time"

	"github.com/jackc/pgx/v5/pgconn"

	"tunnelwand-backend/internal/app/features/auth/domain"
	"tunnelwand-backend/internal/app/features/auth/usecase"
)

const userColumns = `id, email, username, COALESCE(password_hash, ''), COALESCE(google_subject, ''),
	email_verified_at IS NOT NULL`

func scanUser(row *sql.Row) (domain.Account, bool, error) {
	var u domain.Account
	err := row.Scan(&u.ID, &u.Email, &u.Username, &u.PasswordHash, &u.GoogleSubject, &u.Verified)
	if errors.Is(err, sql.ErrNoRows) {
		return domain.Account{}, false, nil
	}
	return u, err == nil, err
}

// UserByEmail finds the account of a normalized address.
func (r *Repository) UserByEmail(ctx context.Context, email string) (domain.Account, bool, error) {
	return scanUser(r.db.QueryRowContext(ctx, `SELECT `+userColumns+` FROM auth_users WHERE email = $1`, email))
}

// UserByID finds an account.
func (r *Repository) UserByID(ctx context.Context, id string) (domain.Account, bool, error) {
	return scanUser(r.db.QueryRowContext(ctx, `SELECT `+userColumns+` FROM auth_users WHERE id = $1`, id))
}

func (t transaction) UserByID(ctx context.Context, id string) (domain.Account, bool, error) {
	return scanUser(t.tx.QueryRowContext(ctx, `SELECT `+userColumns+` FROM auth_users WHERE id = $1`, id))
}

// UserByGoogleSubject finds the account a Google subject is connected to.
func (r *Repository) UserByGoogleSubject(ctx context.Context, subject string) (domain.Account, bool, error) {
	return scanUser(r.db.QueryRowContext(ctx, `SELECT `+userColumns+` FROM auth_users WHERE google_subject = $1`, subject))
}

const uniqueViolation = "23505"

// lockClause never puts anything but these two words into a query.
func lockClause(lock usecase.Lock) string {
	if lock == usecase.LockShare {
		return "SHARE"
	}
	return "UPDATE"
}

func (t transaction) InsertUser(ctx context.Context, u domain.Account, now time.Time) error {
	// A new account's address is verified only if Google vouches for it.
	_, err := t.tx.ExecContext(ctx,
		`INSERT INTO auth_users (id, email, username, password_hash, google_subject, email_verified_at, created_at, updated_at)
		 VALUES ($1, $2, $3, NULLIF($4, ''), NULLIF($5, ''), $6, $7, $7)`,
		u.ID, u.Email, u.Username, u.PasswordHash, u.GoogleSubject,
		sql.NullTime{Time: now, Valid: u.Verified}, now)
	var pgErr *pgconn.PgError
	if errors.As(err, &pgErr) && pgErr.Code == uniqueViolation {
		switch pgErr.ConstraintName {
		case "auth_users_email_key":
			return domain.ErrEmailTaken
		case "auth_users_username_key":
			return domain.ErrUsernameTaken
		case "auth_users_google_subject_key":
			return domain.ErrAccountChanged
		}
	}
	return err
}

func (t transaction) LockUser(ctx context.Context, userID string) error {
	var id string
	return t.tx.QueryRowContext(ctx, `SELECT id FROM auth_users WHERE id = $1 FOR NO KEY UPDATE`, userID).Scan(&id)
}

func (t transaction) PasswordUnchanged(ctx context.Context, userID, hash string, lock usecase.Lock) (bool, error) {
	var current string
	err := t.tx.QueryRowContext(ctx, `SELECT COALESCE(password_hash, '') FROM auth_users WHERE id = $1 FOR `+lockClause(lock), userID).
		Scan(&current)
	if errors.Is(err, sql.ErrNoRows) {
		return false, nil
	}
	return err == nil && current == hash, err
}

func (t transaction) GoogleSubjectUnchanged(ctx context.Context, userID, subject string, lock usecase.Lock) (bool, error) {
	var one int
	err := t.tx.QueryRowContext(ctx,
		`SELECT 1 FROM auth_users WHERE id = $1 AND google_subject = $2 FOR `+lockClause(lock), userID, subject).
		Scan(&one)
	if errors.Is(err, sql.ErrNoRows) {
		return false, nil
	}
	return err == nil, err
}

func (t transaction) LockGoogleLinked(ctx context.Context, userID string) (linked, found bool, err error) {
	err = t.tx.QueryRowContext(ctx,
		`SELECT google_subject IS NOT NULL FROM auth_users WHERE id = $1 FOR UPDATE`, userID).Scan(&linked)
	if errors.Is(err, sql.ErrNoRows) {
		return false, false, nil
	}
	return linked, err == nil, err
}

func (t transaction) LinkVerifiedGoogle(ctx context.Context, userID, subject string, now time.Time) (bool, error) {
	linked, err := t.oneRow(ctx,
		`UPDATE auth_users SET google_subject = $2, updated_at = $3
		 WHERE id = $1 AND google_subject IS NULL AND email_verified_at IS NOT NULL`,
		userID, subject, now)
	var pgErr *pgconn.PgError
	// Connected to another account since it was looked up.
	if errors.As(err, &pgErr) && pgErr.Code == uniqueViolation {
		return false, domain.ErrAccountChanged
	}
	return linked, err
}

func (t transaction) LinkGoogle(ctx context.Context, userID, subject string, now time.Time) (bool, error) {
	linked, err := t.oneRow(ctx,
		`UPDATE auth_users SET google_subject = $2, email_verified_at = COALESCE(email_verified_at, $3), updated_at = $3
		 WHERE id = $1 AND (google_subject IS NULL OR google_subject = $2)`,
		userID, subject, now)
	var pgErr *pgconn.PgError
	if errors.As(err, &pgErr) && pgErr.Code == uniqueViolation {
		return false, domain.ErrGoogleAlreadyLinked
	}
	return linked, err
}

func (t transaction) MarkEmailVerified(ctx context.Context, userID string, now time.Time) error {
	return t.exec(ctx,
		`UPDATE auth_users SET email_verified_at = COALESCE(email_verified_at, $2), updated_at = $2 WHERE id = $1`,
		userID, now)
}

func (t transaction) ResetPassword(ctx context.Context, userID, passwordHash string, now time.Time) (email string, found bool, err error) {
	err = t.tx.QueryRowContext(ctx,
		`UPDATE auth_users SET password_hash = $2, google_subject = NULL, updated_at = $3,
		        email_verified_at = COALESCE(email_verified_at, $3)
		 WHERE id = $1 RETURNING email`, userID, passwordHash, now).Scan(&email)
	if errors.Is(err, sql.ErrNoRows) {
		return "", false, nil
	}
	return email, err == nil, err
}

func (t transaction) DeleteUnverifiedUser(ctx context.Context, userID string) (bool, error) {
	return t.oneRow(ctx, `DELETE FROM auth_users WHERE id = $1 AND email_verified_at IS NULL`, userID)
}

func (t transaction) DeleteUser(ctx context.Context, userID string) error {
	return t.exec(ctx, `DELETE FROM auth_users WHERE id = $1`, userID)
}
