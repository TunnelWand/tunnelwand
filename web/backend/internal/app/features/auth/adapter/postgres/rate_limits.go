package postgres

import (
	"context"
	"time"
)

// Hit counts one event against key.
func (r *Repository) Hit(ctx context.Context, key []byte, window time.Duration, now time.Time) (int, time.Time, error) {
	var hits int
	var start time.Time
	err := r.db.QueryRowContext(ctx,
		`INSERT INTO auth_rate_limits AS r (key, window_start, hits) VALUES ($1, $2, 1)
		 ON CONFLICT (key) DO UPDATE SET
		   window_start = CASE WHEN r.window_start <= $3 THEN EXCLUDED.window_start ELSE r.window_start END,
		   hits = CASE WHEN r.window_start <= $3 THEN 1 ELSE LEAST(r.hits + 1, 1000000) END
		 RETURNING hits, window_start`,
		key, now, now.Add(-window)).Scan(&hits, &start)
	return hits, start, err
}

// ClearHits forgets a counter.
func (r *Repository) ClearHits(ctx context.Context, key []byte) error {
	_, err := r.db.ExecContext(ctx, `DELETE FROM auth_rate_limits WHERE key = $1`, key)
	return err
}

func (t transaction) DeleteRateLimit(ctx context.Context, key []byte) error {
	return t.exec(ctx, `DELETE FROM auth_rate_limits WHERE key = $1`, key)
}
