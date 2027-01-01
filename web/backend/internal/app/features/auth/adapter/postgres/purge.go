package postgres

import (
	"context"
	"errors"
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// Purge removes rows that can no longer affect any request. A table that
// cannot be purged does not keep the others from being.
func (r *Repository) Purge(ctx context.Context, now time.Time, refreshTTL time.Duration) error {
	dayAgo := now.Add(-24 * time.Hour)
	var failed []error
	for _, q := range []struct {
		query  string
		before time.Time
	}{
		{`DELETE FROM auth_sessions WHERE expires_at < $1 OR revoked_at < $1`, dayAgo},
		// A session slides for as long as it is used, so its rotated tokens are
		// dropped once they are older than any token could have stayed valid.
		{`DELETE FROM auth_refresh_tokens WHERE used_at < $1`, now.Add(-refreshTTL)},
		{`DELETE FROM auth_email_tokens WHERE expires_at < $1`, dayAgo},
		{`DELETE FROM auth_rate_limits WHERE window_start < $1`, now.Add(-domain.MaxLimitWindow)},
		{`DELETE FROM auth_google_nonces WHERE expires_at < $1`, now},
	} {
		if _, err := r.db.ExecContext(ctx, q.query, q.before); err != nil {
			failed = append(failed, err)
		}
	}
	return errors.Join(failed...)
}
