// Package database opens Postgres and applies the embedded SQL migrations.
package database

import (
	"context"
	"database/sql"
	"database/sql/driver"
	"embed"
	"fmt"
	"io/fs"
	"log/slog"
	"slices"
	"time"

	_ "github.com/jackc/pgx/v5/stdlib" // registers the "pgx" driver

	"tunnelwand-backend/internal/config"
)

//go:embed migrations/*.sql
var migrations embed.FS

// versionTable records which migration files have been applied.
const versionTable = "tw_schema_migrations"

// Bounds on start-up, so that an unresponsive database or a lock another
// instance never gives up ends in an error and not in a hang. Variables so that
// tests need not wait them out.
var (
	// connectTimeout allows for a managed database waking from idle.
	connectTimeout = 30 * time.Second
	// migrateTimeout covers waiting for another instance and then migrating.
	migrateTimeout = 5 * time.Minute
)

// unlockTimeout bounds giving the migration lock back.
const unlockTimeout = 5 * time.Second

// migrationLock is the advisory lock that migrations run under.
const migrationLock = `hashtext('tunnelwand_migrations')`

// Open connects to Postgres and verifies the connection.
func Open(ctx context.Context, cfg config.DatabaseConfig) (*sql.DB, error) {
	db, err := sql.Open("pgx", cfg.URL)
	if err != nil {
		return nil, err
	}
	db.SetMaxOpenConns(cfg.MaxOpenConns)
	db.SetMaxIdleConns(cfg.MaxIdleConns)
	db.SetConnMaxLifetime(cfg.ConnMaxLifetime)
	db.SetConnMaxIdleTime(cfg.ConnMaxIdleTime)

	pingCtx, cancel := context.WithTimeout(ctx, connectTimeout)
	defer cancel()
	if err := db.PingContext(pingCtx); err != nil {
		db.Close()
		return nil, err
	}
	return db, nil
}

// Migrate applies every migration that has not run yet, in file name order. An
// advisory lock keeps two starting instances from applying them twice.
func Migrate(ctx context.Context, db *sql.DB) error {
	ctx, cancel := context.WithTimeout(ctx, migrateTimeout)
	defer cancel()

	conn, err := db.Conn(ctx)
	if err != nil {
		return err
	}
	defer conn.Close()

	if _, err := conn.ExecContext(ctx, `SELECT pg_advisory_lock(`+migrationLock+`)`); err != nil {
		return err
	}
	defer unlockMigrations(context.WithoutCancel(ctx), conn)

	if _, err := conn.ExecContext(ctx, `CREATE TABLE IF NOT EXISTS `+versionTable+
		` (version text PRIMARY KEY, applied_at timestamptz NOT NULL DEFAULT now())`); err != nil {
		return err
	}

	pending, err := pendingOn(ctx, conn)
	if err != nil {
		return err
	}
	for _, name := range pending {
		body, err := migrations.ReadFile("migrations/" + name)
		if err != nil {
			return err
		}
		if err := apply(ctx, conn, name, string(body)); err != nil {
			return fmt.Errorf("migration %s: %w", name, err)
		}
	}
	return nil
}

// unlockMigrations gives the advisory lock back. It belongs to the session, so
// if that fails the connection is closed and not returned to the pool, where it
// would keep every other instance waiting.
func unlockMigrations(ctx context.Context, conn *sql.Conn) {
	ctx, cancel := context.WithTimeout(ctx, unlockTimeout)
	defer cancel()
	if _, err := conn.ExecContext(ctx, `SELECT pg_advisory_unlock(`+migrationLock+`)`); err != nil {
		slog.Warn("releasing the migration lock failed, closing its connection", "error", err)
		// ErrBadConn is how database/sql is told to discard a connection.
		_ = conn.Raw(func(any) error { return driver.ErrBadConn })
	}
}

// Pending lists the migrations that have not been applied.
func Pending(ctx context.Context, db *sql.DB) ([]string, error) {
	ctx, cancel := context.WithTimeout(ctx, connectTimeout)
	defer cancel()

	conn, err := db.Conn(ctx)
	if err != nil {
		return nil, err
	}
	defer conn.Close()

	var exists bool
	if err := conn.QueryRowContext(ctx, `SELECT to_regclass($1) IS NOT NULL`, versionTable).Scan(&exists); err != nil {
		return nil, err
	}
	if !exists {
		return names()
	}
	return pendingOn(ctx, conn)
}

func names() ([]string, error) {
	entries, err := fs.ReadDir(migrations, "migrations")
	if err != nil {
		return nil, err
	}
	out := make([]string, 0, len(entries))
	for _, e := range entries {
		out = append(out, e.Name())
	}
	slices.Sort(out)
	return out, nil
}

func pendingOn(ctx context.Context, conn *sql.Conn) ([]string, error) {
	all, err := names()
	if err != nil {
		return nil, err
	}
	rows, err := conn.QueryContext(ctx, `SELECT version FROM `+versionTable)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	applied := map[string]bool{}
	for rows.Next() {
		var v string
		if err := rows.Scan(&v); err != nil {
			return nil, err
		}
		applied[v] = true
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	return slices.DeleteFunc(all, func(n string) bool { return applied[n] }), nil
}

func apply(ctx context.Context, conn *sql.Conn, name, body string) error {
	tx, err := conn.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback() //nolint:errcheck

	if _, err := tx.ExecContext(ctx, body); err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx, `INSERT INTO `+versionTable+` (version) VALUES ($1)`, name); err != nil {
		return err
	}
	return tx.Commit()
}
