package postgres

import (
	"context"
	"time"
)

// InsertNonce records an issued nonce.
func (r *Repository) InsertNonce(ctx context.Context, hash []byte, expires time.Time) error {
	_, err := r.db.ExecContext(ctx,
		`INSERT INTO auth_google_nonces (nonce_hash, expires_at) VALUES ($1, $2)`, hash, expires)
	return err
}

// ConsumeNonce deletes a usable nonce. Only one caller can succeed.
func (r *Repository) ConsumeNonce(ctx context.Context, hash []byte, now time.Time) (bool, error) {
	res, err := r.db.ExecContext(ctx,
		`DELETE FROM auth_google_nonces WHERE nonce_hash = $1 AND expires_at > $2`, hash, now)
	if err != nil {
		return false, err
	}
	n, err := res.RowsAffected()
	return n == 1, err
}
