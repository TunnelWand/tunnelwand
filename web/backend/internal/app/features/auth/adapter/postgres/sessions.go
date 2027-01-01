package postgres

import (
	"context"
	"database/sql"
	"errors"
	"time"

	"github.com/google/uuid"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// ActiveSession returns the owner of a live session.
func (r *Repository) ActiveSession(ctx context.Context, sessionID, userID string, now time.Time) (domain.Principal, bool, error) {
	p := domain.Principal{SessionID: sessionID, UserID: userID}
	err := r.db.QueryRowContext(ctx,
		`SELECT u.email, u.username, u.email_verified_at IS NOT NULL, s.platform,
		        u.password_hash IS NOT NULL, u.google_subject IS NOT NULL
		 FROM auth_sessions s JOIN auth_users u ON u.id = s.user_id
		 WHERE s.id = $1 AND s.user_id = $2 AND s.revoked_at IS NULL AND s.expires_at > $3`,
		sessionID, userID, now).
		Scan(&p.Email, &p.Username, &p.EmailVerified, &p.Platform, &p.HasPassword, &p.GoogleLinked)
	if errors.Is(err, sql.ErrNoRows) {
		return domain.Principal{}, false, nil
	}
	return p, err == nil, err
}

// Sessions lists the live sessions of a user, last used first.
func (r *Repository) Sessions(ctx context.Context, userID string, now time.Time) ([]domain.Session, error) {
	rows, err := r.db.QueryContext(ctx,
		`SELECT id, platform, ip_address, created_at, last_used_at FROM auth_sessions
		 WHERE user_id = $1 AND revoked_at IS NULL AND expires_at > $2
		 ORDER BY last_used_at DESC, id`, userID, now)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	out := []domain.Session{}
	for rows.Next() {
		var v domain.Session
		if err := rows.Scan(&v.ID, &v.Platform, &v.IPAddress, &v.CreatedAt, &v.LastUsedAt); err != nil {
			return nil, err
		}
		v.CreatedAt, v.LastUsedAt = v.CreatedAt.UTC(), v.LastUsedAt.UTC()
		out = append(out, v)
	}
	return out, rows.Err()
}

// RevokeSession revokes one live session of userID.
func (r *Repository) RevokeSession(ctx context.Context, sessionID, userID string, now time.Time) (bool, error) {
	res, err := r.db.ExecContext(ctx,
		`UPDATE auth_sessions SET revoked_at = $3 WHERE id = $1 AND user_id = $2 AND revoked_at IS NULL`,
		sessionID, userID, now)
	if err != nil {
		return false, err
	}
	n, err := res.RowsAffected()
	return n > 0, err
}

// RevokeByRefreshToken revokes the session a refresh token belongs to.
func (r *Repository) RevokeByRefreshToken(ctx context.Context, hash []byte, now time.Time) error {
	_, err := r.db.ExecContext(ctx,
		`UPDATE auth_sessions SET revoked_at = $2
		 WHERE revoked_at IS NULL AND id = (SELECT session_id FROM auth_refresh_tokens WHERE token_hash = $1)`,
		hash, now)
	return err
}

func (t transaction) InsertSession(ctx context.Context, userID, platform, ip string, refreshHash []byte, now, expires time.Time) (string, error) {
	id := uuid.NewString()
	if err := t.exec(ctx,
		`INSERT INTO auth_sessions (id, user_id, platform, ip_address, created_at, last_used_at, expires_at)
		 VALUES ($1, $2, $3, $4, $5, $5, $6)`,
		id, userID, platform, ip, now, expires); err != nil {
		return "", err
	}
	return id, t.InsertRefreshToken(ctx, id, refreshHash, now)
}

func (t transaction) InsertRefreshToken(ctx context.Context, sessionID string, hash []byte, now time.Time) error {
	return t.exec(ctx,
		`INSERT INTO auth_refresh_tokens (token_hash, session_id, created_at) VALUES ($1, $2, $3)`,
		hash, sessionID, now)
}

func (t transaction) RefreshTokenSession(ctx context.Context, hash []byte) (string, bool, error) {
	var sessionID string
	err := t.tx.QueryRowContext(ctx, `SELECT session_id FROM auth_refresh_tokens WHERE token_hash = $1`, hash).
		Scan(&sessionID)
	if errors.Is(err, sql.ErrNoRows) {
		return "", false, nil
	}
	return sessionID, err == nil, err
}

func (t transaction) LockSession(ctx context.Context, sessionID string, now time.Time) (userID, platform string, live bool, err error) {
	err = t.tx.QueryRowContext(ctx,
		`SELECT user_id, platform, revoked_at IS NULL AND expires_at > $2
		 FROM auth_sessions WHERE id = $1 FOR UPDATE`, sessionID, now).
		Scan(&userID, &platform, &live)
	if errors.Is(err, sql.ErrNoRows) {
		return "", "", false, nil
	}
	return userID, platform, live, err
}

func (t transaction) UseRefreshToken(ctx context.Context, hash []byte, now time.Time) (bool, error) {
	return t.oneRow(ctx,
		`UPDATE auth_refresh_tokens SET used_at = $2 WHERE token_hash = $1 AND used_at IS NULL`, hash, now)
}

func (t transaction) RefreshTokensSince(ctx context.Context, sessionID string, since time.Time) (int, time.Time, error) {
	var issued int
	var oldest sql.NullTime
	err := t.tx.QueryRowContext(ctx,
		`SELECT count(*), min(created_at) FROM auth_refresh_tokens WHERE session_id = $1 AND created_at > $2`,
		sessionID, since).Scan(&issued, &oldest)
	return issued, oldest.Time, err
}

func (t transaction) RenewSession(ctx context.Context, sessionID, ip string, now, expires time.Time) error {
	return t.exec(ctx,
		`UPDATE auth_sessions SET last_used_at = $2, expires_at = $3, ip_address = $4 WHERE id = $1`,
		sessionID, now, expires, ip)
}

func (t transaction) RevokeSessionByID(ctx context.Context, sessionID string, now time.Time) error {
	return t.exec(ctx, `UPDATE auth_sessions SET revoked_at = $2 WHERE id = $1`, sessionID, now)
}

func (t transaction) RevokeUserSessions(ctx context.Context, userID string, now time.Time) error {
	return t.exec(ctx,
		`UPDATE auth_sessions SET revoked_at = $2 WHERE user_id = $1 AND revoked_at IS NULL`, userID, now)
}
