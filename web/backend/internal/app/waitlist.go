package app

// The composition root of the waitlist feature.

import (
	"database/sql"
	"fmt"

	accounts "tunnelwand-backend/internal/app/features/auth/adapter/postgres"
	"tunnelwand-backend/internal/app/features/auth/usecase"
	"tunnelwand-backend/internal/app/features/waitlist/adapter/postgres"
	"tunnelwand-backend/internal/app/features/waitlist/domain"
	waitlist "tunnelwand-backend/internal/app/features/waitlist/usecase"
	"tunnelwand-backend/internal/app/shared/crypto"
	"tunnelwand-backend/internal/config"
)

func newWaitlistService(db *sql.DB, cfg *config.Config, opts Options) (*waitlist.Service, error) {
	key, err := crypto.ResolveSymmetricKey(cfg.Auth.SymmetricKey)
	if err != nil {
		return nil, fmt.Errorf("PASETO_SYMMETRIC_KEY: %w", err)
	}
	limits := domain.DefaultLimits()
	if opts.WaitlistLimits != nil {
		limits = *opts.WaitlistLimits
	}
	return waitlist.New(waitlist.Options{
		Repo: postgres.New(db),
		// Auth's counters, which its purge also empties.
		Counter: accounts.New(db),
		Key:     key,
		Limits:  limits,
		Now:     usecase.UTC(opts.Now),
	}), nil
}
