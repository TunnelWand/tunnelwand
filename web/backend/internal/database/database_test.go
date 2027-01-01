package database

import (
	"context"
	"database/sql"
	"errors"
	"net"
	"os"
	"testing"
	"time"

	"tunnelwand-backend/internal/config"
)

// shorten replaces a start-up timeout for one test.
func shorten(t *testing.T, timeout *time.Duration, to time.Duration) {
	t.Helper()
	old := *timeout
	*timeout = to
	t.Cleanup(func() { *timeout = old })
}

func TestOpenGivesUpOnASilentServer(t *testing.T) {
	// Accepts connections and never answers them.
	silent, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer silent.Close()
	shorten(t, &connectTimeout, 200*time.Millisecond)

	done := make(chan error, 1)
	go func() {
		db, err := Open(context.Background(),
			config.DatabaseConfig{URL: "postgres://u@" + silent.Addr().String() + "/d?sslmode=disable"})
		if err == nil {
			db.Close()
		}
		done <- err
	}()
	select {
	case err := <-done:
		if !errors.Is(err, context.DeadlineExceeded) {
			t.Errorf("err = %v", err)
		}
	case <-time.After(10 * time.Second):
		t.Fatal("Open did not return")
	}
}

// testDB returns a pool on TEST_DATABASE_URL. The tests below only take the
// migration lock and write nothing.
func testDB(t *testing.T) *sql.DB {
	t.Helper()
	url := os.Getenv("TEST_DATABASE_URL")
	if url == "" {
		t.Skip("TEST_DATABASE_URL is not set")
	}
	db, err := sql.Open("pgx", url)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { db.Close() })
	return db
}

func lockedConn(t *testing.T, db *sql.DB) *sql.Conn {
	t.Helper()
	conn, err := db.Conn(context.Background())
	if err != nil {
		t.Fatal(err)
	}
	if _, err := conn.ExecContext(context.Background(), `SELECT pg_advisory_lock(`+migrationLock+`)`); err != nil {
		t.Fatal(err)
	}
	return conn
}

// Migration tests elsewhere share the lock, so this waits for it rather than
// failing if one of them holds it for a moment.
func lockIsFreed(t *testing.T, db *sql.DB) {
	t.Helper()
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	conn, err := db.Conn(ctx)
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Close()
	if _, err := conn.ExecContext(ctx, `SELECT pg_advisory_lock(`+migrationLock+`)`); err != nil {
		t.Fatalf("the lock was not released: %v", err)
	}
	unlockMigrations(context.Background(), conn)
}

func TestMigrateStopsWaitingForTheLock(t *testing.T) {
	db := testDB(t)
	holder := lockedConn(t, db)
	defer holder.Close()
	defer unlockMigrations(context.Background(), holder)
	shorten(t, &migrateTimeout, 200*time.Millisecond)

	done := make(chan error, 1)
	go func() { done <- Migrate(context.Background(), db) }()
	select {
	case err := <-done:
		if !errors.Is(err, context.DeadlineExceeded) {
			t.Errorf("err = %v", err)
		}
	case <-time.After(10 * time.Second):
		t.Fatal("Migrate did not return")
	}
}

func TestFailedUnlockDiscardsTheConnection(t *testing.T) {
	db := testDB(t)
	conn := lockedConn(t, db)
	// In an aborted transaction every statement fails, the unlock included,
	// while the session goes on holding the lock.
	if _, err := conn.ExecContext(context.Background(), `BEGIN`); err != nil {
		t.Fatal(err)
	}
	if _, err := conn.ExecContext(context.Background(), `SELECT 1/0`); err == nil {
		t.Fatal("expected a failure")
	}

	unlockMigrations(context.Background(), conn)
	conn.Close()
	lockIsFreed(t, db)
}
