package app

// The composition root of the auth feature: the one place that knows every
// layer, and which implementation stands behind each interface.

import (
	"context"
	"database/sql"
	"fmt"

	"tunnelwand-backend/internal/app/features/auth/adapter/google"
	"tunnelwand-backend/internal/app/features/auth/adapter/postgres"
	"tunnelwand-backend/internal/app/features/auth/adapter/security"
	"tunnelwand-backend/internal/app/features/auth/domain"
	"tunnelwand-backend/internal/app/features/auth/usecase"
	"tunnelwand-backend/internal/app/shared/crypto"
	"tunnelwand-backend/internal/config"
	"tunnelwand-backend/internal/mail"
)

// smtpMailer lets a mail.Mailer deliver what the use cases send.
type smtpMailer struct{ mail.Mailer }

func (m smtpMailer) Send(ctx context.Context, msg usecase.Message) error {
	return m.Mailer.Send(ctx, mail.Message(msg))
}

func newAuthService(db *sql.DB, cfg *config.Config, opts Options) (*usecase.Service, error) {
	key, err := crypto.ResolveSymmetricKey(cfg.Auth.SymmetricKey)
	if err != nil {
		return nil, fmt.Errorf("PASETO_SYMMETRIC_KEY: %w", err)
	}

	sender := opts.Mailer
	if sender == nil && cfg.SMTP.Configured() {
		sender = mail.NewSMTP(cfg.SMTP)
	}
	// Left nil, not wrapped, when email is not configured.
	var mailer usecase.Mailer
	if sender != nil {
		mailer = smtpMailer{sender}
	}
	limits := domain.DefaultLimits()
	if opts.Limits != nil {
		limits = *opts.Limits
	}

	now := usecase.UTC(opts.Now)
	tokens, err := security.NewAccessTokens(key, cfg.Auth.AccessTokenTTL, now)
	if err != nil {
		return nil, fmt.Errorf("access token key: %w", err)
	}
	hasher, err := security.NewPasswordHasher()
	if err != nil {
		return nil, err
	}

	return usecase.New(usecase.Options{
		Repo:   postgres.New(db),
		Hasher: hasher,
		Tokens: tokens,
		Google: google.New(google.Options{
			WebClientID:         cfg.Google.WebClientID,
			DesktopClientID:     cfg.Google.DesktopClientID,
			DesktopClientSecret: cfg.Google.DesktopClientSecret,
			CertsURL:            opts.GoogleCertsURL,
			TokenURL:            opts.GoogleTokenURL,
		}, now),
		Mailer:     mailer,
		Key:        key,
		RefreshTTL: cfg.Auth.RefreshTokenTTL,
		PublicURL:  cfg.App.PublicURL,
		Limits:     limits,
		Now:        now,
	}), nil
}
