// Package postgres stores the waiting list in Postgres.
package postgres

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"time"

	"github.com/jackc/pgx/v5/pgconn"

	"tunnelwand-backend/internal/app/features/waitlist/domain"
	"tunnelwand-backend/internal/app/features/waitlist/usecase"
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

// Save adds s, or replaces the entry with its email address.
func (r *Repository) Save(ctx context.Context, s domain.Signup, now time.Time) error {
	_, err := r.db.ExecContext(ctx,
		`INSERT INTO beta_signups (email, computer, phone, model, created_at, updated_at)
		 VALUES ($1, $2, $3, $4, $5, $5)
		 ON CONFLICT (email) DO UPDATE SET
		   computer = EXCLUDED.computer, phone = EXCLUDED.phone, model = EXCLUDED.model,
		   updated_at = EXCLUDED.updated_at`,
		s.Email, s.Computer, s.Phone, s.Model, now)
	// The error ends up in the log, and Postgres's message can quote a value.
	var pgErr *pgconn.PgError
	if errors.As(err, &pgErr) {
		return fmt.Errorf("save sign-up: SQLSTATE %s", pgErr.Code)
	}
	return err
}
