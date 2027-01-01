// Package postgres stores accounts in Postgres.
package postgres

import (
	"context"
	"database/sql"

	"tunnelwand-backend/internal/app/features/auth/usecase"
)

// Repository is a usecase.Repository on a migrated database.
type Repository struct {
	db *sql.DB
}

var _ usecase.Repository = (*Repository)(nil)

// New returns a Repository on db.
func New(db *sql.DB) *Repository {
	return &Repository{db: db}
}

// InTx runs fn in one transaction.
func (r *Repository) InTx(ctx context.Context, fn func(usecase.Tx) error) error {
	tx, err := r.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback() //nolint:errcheck // no-op after Commit
	if err := fn(transaction{tx}); err != nil {
		return err
	}
	return tx.Commit()
}

// transaction is a usecase.Tx.
type transaction struct {
	tx *sql.Tx
}

var _ usecase.Tx = transaction{}

// oneRow runs a statement and reports whether it changed exactly one row.
func (t transaction) oneRow(ctx context.Context, query string, args ...any) (bool, error) {
	res, err := t.tx.ExecContext(ctx, query, args...)
	if err != nil {
		return false, err
	}
	n, err := res.RowsAffected()
	return n == 1, err
}

func (t transaction) exec(ctx context.Context, query string, args ...any) error {
	_, err := t.tx.ExecContext(ctx, query, args...)
	return err
}
