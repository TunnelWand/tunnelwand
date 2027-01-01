package postgres

import (
	"context"
	"database/sql"
	"net/url"
	"os"
	"strconv"
	"testing"
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
	"tunnelwand-backend/internal/app/features/auth/usecase"
	"tunnelwand-backend/internal/config"
	"tunnelwand-backend/internal/database"
)

// purgeTestDB returns a migrated database in a schema of its own. It needs
// TEST_DATABASE_URL, like the tests in internal/app.
func purgeTestDB(t *testing.T) *sql.DB {
	t.Helper()
	base := os.Getenv("TEST_DATABASE_URL")
	if base == "" {
		t.Skip("TEST_DATABASE_URL is not set")
	}
	ctx := context.Background()
	schema := "test_purge_" + strconv.FormatInt(time.Now().UnixNano(), 36)
	admin, err := sql.Open("pgx", base)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { admin.Close() })
	if _, err := admin.Exec(`CREATE SCHEMA ` + schema); err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _, _ = admin.Exec(`DROP SCHEMA ` + schema + ` CASCADE`) })

	u, err := url.Parse(base)
	if err != nil {
		t.Fatal(err)
	}
	q := u.Query()
	q.Set("search_path", schema)
	u.RawQuery = q.Encode()
	db, err := database.Open(ctx, config.DatabaseConfig{URL: u.String(), MaxOpenConns: 2})
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { db.Close() })
	if err := database.Migrate(ctx, db); err != nil {
		t.Fatal(err)
	}
	return db
}

func TestPurgeRemovesOnlyDeadRows(t *testing.T) {
	db := purgeTestDB(t)
	ctx := context.Background()
	const refreshTTL = 30 * 24 * time.Hour

	now := time.Now().UTC()
	old, soon := now.Add(-48*time.Hour), now.Add(time.Hour)
	const user = "00000000-0000-0000-0000-000000000001"
	exec := func(query string, args ...any) {
		t.Helper()
		if _, err := db.Exec(query, args...); err != nil {
			t.Fatal(err)
		}
	}
	exec(`INSERT INTO auth_users (id, email, username, password_hash, created_at, updated_at)
	      VALUES ($1, 'a@example.com', 'a', 'x', $2, $2)`, user, old)
	// live, expired long ago, revoked long ago, revoked just now
	for i, s := range []struct {
		expires time.Time
		revoked any
	}{{soon, nil}, {old, nil}, {soon, old}, {soon, now}} {
		id := "00000000-0000-0000-0000-00000000001" + strconv.Itoa(i)
		exec(`INSERT INTO auth_sessions (id, user_id, platform, ip_address, created_at, last_used_at, expires_at, revoked_at)
		      VALUES ($1, $2, 'web', '', $3, $3, $4, $5)`, id, user, old, s.expires, s.revoked)
		exec(`INSERT INTO auth_refresh_tokens (token_hash, session_id, created_at) VALUES ($1, $2, $3)`,
			[]byte{byte(i)}, id, old)
	}
	// Rotated tokens of the live session: one recent, one older than any token
	// stays valid. A current token is never dropped, however old.
	const live = "00000000-0000-0000-0000-000000000010"
	for i, used := range []time.Time{old, now.Add(-refreshTTL - time.Hour)} {
		exec(`INSERT INTO auth_refresh_tokens (token_hash, session_id, created_at, used_at) VALUES ($1, $2, $3, $3)`,
			[]byte{byte(10 + i)}, live, used)
	}
	exec(`INSERT INTO auth_refresh_tokens (token_hash, session_id, created_at) VALUES ($1, $2, $3)`,
		[]byte{12}, live, now.Add(-2*refreshTTL))
	// A counter whose longest possible window has passed, and one still open.
	exec(`INSERT INTO auth_rate_limits (key, window_start, hits) VALUES ($1, $2, 1)`, []byte{2}, now.Add(-2*time.Hour))
	for i, expires := range []time.Time{soon, old} {
		exec(`INSERT INTO auth_email_tokens (token_hash, user_id, purpose, created_at, expires_at)
		      VALUES ($1, $2, 'verify_email', $3, $4)`, []byte{byte(i)}, user, old, expires)
		exec(`INSERT INTO auth_rate_limits (key, window_start, hits) VALUES ($1, $2, 1)`, []byte{byte(i)}, expires)
	}

	// A Google nonce still usable, and one nobody can use any more.
	for i, expires := range []time.Time{soon, old} {
		exec(`INSERT INTO auth_google_nonces (nonce_hash, expires_at) VALUES ($1, $2)`, []byte{byte(i)}, expires)
	}

	if err := New(db).Purge(ctx, now, refreshTTL); err != nil {
		t.Fatal(err)
	}
	for table, want := range map[string]int{
		"auth_users": 1, "auth_sessions": 2, "auth_refresh_tokens": 4,
		"auth_email_tokens": 1, "auth_rate_limits": 1, "auth_google_nonces": 1,
	} {
		var got int
		if err := db.QueryRow(`SELECT count(*) FROM ` + table).Scan(&got); err != nil {
			t.Fatal(err)
		}
		if got != want {
			t.Errorf("%s = %d rows, want %d", table, got, want)
		}
	}
}

// A server that restarts more often than the purge interval must still purge.
func TestPurgeRunsAtStart(t *testing.T) {
	db := purgeTestDB(t)
	if _, err := db.Exec(`INSERT INTO auth_rate_limits (key, window_start, hits) VALUES ($1, $2, 1)`,
		[]byte{1}, time.Now().UTC().Add(-48*time.Hour)); err != nil {
		t.Fatal(err)
	}
	svc := usecase.New(usecase.Options{
		Repo: New(db), Key: make([]byte, 32), RefreshTTL: time.Hour, Limits: domain.DefaultLimits(),
	})
	defer svc.Close(context.Background())

	deadline := time.Now().Add(5 * time.Second)
	for {
		var left int
		if err := db.QueryRow(`SELECT count(*) FROM auth_rate_limits`).Scan(&left); err != nil {
			t.Fatal(err)
		}
		if left == 0 {
			return
		}
		if time.Now().After(deadline) {
			t.Fatal("nothing was purged at start")
		}
		time.Sleep(10 * time.Millisecond)
	}
}

func TestPurgeContinuesPastAFailure(t *testing.T) {
	db := purgeTestDB(t)
	now := time.Now().UTC()
	// The first delete fails: its table is gone.
	for _, query := range []string{
		`ALTER TABLE auth_sessions RENAME TO elsewhere`,
		`INSERT INTO auth_rate_limits (key, window_start, hits) VALUES ('x', now() - interval '2 days', 1)`,
	} {
		if _, err := db.Exec(query); err != nil {
			t.Fatal(err)
		}
	}

	if err := New(db).Purge(context.Background(), now, time.Hour); err == nil {
		t.Error("the failure was not reported")
	}
	var left int
	if err := db.QueryRow(`SELECT count(*) FROM auth_rate_limits`).Scan(&left); err != nil {
		t.Fatal(err)
	}
	if left != 0 {
		t.Errorf("%d counters left", left)
	}
}
