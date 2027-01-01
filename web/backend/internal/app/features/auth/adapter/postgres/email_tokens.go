package postgres

import (
	"context"
	"database/sql"
	"errors"
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// EmailTokenOwner returns the user of a usable token without consuming it.
func (r *Repository) EmailTokenOwner(ctx context.Context, purpose domain.TokenPurpose, hash []byte, now time.Time) (string, error) {
	var userID string
	err := r.db.QueryRowContext(ctx,
		`SELECT user_id FROM auth_email_tokens
		 WHERE token_hash = $1 AND purpose = $2 AND used_at IS NULL AND expires_at > $3`,
		hash, purpose, now).Scan(&userID)
	if errors.Is(err, sql.ErrNoRows) {
		return "", domain.ErrInvalidEmailToken
	}
	return userID, err
}

func (t transaction) InsertEmailToken(ctx context.Context, userID string, purpose domain.TokenPurpose, hash []byte, now, expires time.Time) error {
	return t.exec(ctx,
		`INSERT INTO auth_email_tokens (token_hash, user_id, purpose, created_at, expires_at)
		 VALUES ($1, $2, $3, $4, $5)`, hash, userID, purpose, now, expires)
}

func (t transaction) ConsumeEmailToken(ctx context.Context, purpose domain.TokenPurpose, hash []byte, now time.Time) (bool, error) {
	return t.oneRow(ctx,
		`UPDATE auth_email_tokens SET used_at = $3
		 WHERE token_hash = $1 AND purpose = $2 AND used_at IS NULL AND expires_at > $3`,
		hash, purpose, now)
}

func (t transaction) DeleteEmailTokens(ctx context.Context, userID string, purpose domain.TokenPurpose) error {
	return t.exec(ctx, `DELETE FROM auth_email_tokens WHERE user_id = $1 AND purpose = $2`, userID, purpose)
}

func (t transaction) DeleteOtherEmailTokens(ctx context.Context, userID string, keep []byte) error {
	return t.exec(ctx, `DELETE FROM auth_email_tokens WHERE user_id = $1 AND token_hash <> $2`, userID, keep)
}
