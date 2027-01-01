// Command main runs the TunnelWand account server. "main migrate" applies the
// database migrations and exits.
package main

import (
	"context"
	"errors"
	"fmt"
	"io/fs"
	"log/slog"
	"os"
	"os/signal"
	"syscall"
	"time"

	"github.com/joho/godotenv"

	"tunnelwand-backend/internal/app"
	"tunnelwand-backend/internal/config"
	"tunnelwand-backend/internal/database"
)

// loadEnvFile adds the variables of an optional .env file to the environment. A
// file that is there but cannot be used is an error: starting without its
// settings would look like starting with them.
func loadEnvFile(path string) error {
	err := godotenv.Load(path)
	var pathErr *fs.PathError
	switch {
	case err == nil:
		return nil
	case errors.Is(err, fs.ErrNotExist):
		slog.Info("No .env file found, using environment variables")
		return nil
	case errors.As(err, &pathErr):
		return fmt.Errorf("read %s: %w", path, pathErr)
	default:
		// The parser's message quotes the file, which holds secrets.
		return fmt.Errorf("%s is malformed", path)
	}
}

func main() {
	err := loadEnvFile(".env")
	if err == nil {
		err = run(os.Args[1:])
	}
	if err != nil {
		slog.Error("TunnelWand backend stopped", "error", err)
		os.Exit(1)
	}
}

func run(args []string) error {
	migrateOnly := len(args) == 1 && args[0] == "migrate"
	if len(args) > 0 && !migrateOnly {
		return fmt.Errorf("unknown arguments %q (the only command is migrate)", args)
	}

	cfg, err := config.Load()
	if err != nil {
		return fmt.Errorf("configuration: %w", err)
	}

	ctx, stop := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	defer stop()

	db, err := database.Open(ctx, cfg.Database)
	if err != nil {
		return fmt.Errorf("database: %w", err)
	}
	defer db.Close()

	if migrateOnly || cfg.App.AutoMigrate {
		if err := database.Migrate(ctx, db); err != nil {
			return fmt.Errorf("migrate: %w", err)
		}
		if migrateOnly {
			slog.Info("Migrations applied")
			return nil
		}
	} else {
		pending, err := database.Pending(ctx, db)
		if err != nil {
			return fmt.Errorf("check migrations: %w", err)
		}
		if len(pending) > 0 {
			return fmt.Errorf("unapplied migrations %v: run the migrate command or set AUTO_MIGRATE=true", pending)
		}
	}

	if !cfg.SMTP.Configured() {
		slog.Warn("SMTP_HOST is not set: no verification email is sent, and password reset answers 503")
	}

	if cfg.Google.WebClientID == "" {
		slog.Info("GOOGLE_WEB_CLIENT_ID is not set: Google sign-in is off for Android")
	}
	if cfg.Google.DesktopClientID == "" {
		slog.Info("GOOGLE_DESKTOP_CLIENT_ID is not set: Google sign-in is off for the desktop app")
	}

	router, err := app.NewRouter(db, cfg, app.Options{})
	if err != nil {
		return err
	}

	failed := make(chan error, 1)
	go func() {
		slog.Info("Starting TunnelWand backend",
			"environment", cfg.App.Environment, "host", cfg.Server.Host, "port", cfg.Server.Port)
		failed <- router.Run()
	}()

	select {
	case err := <-failed:
		return fmt.Errorf("server: %w", err)
	case <-ctx.Done():
	}

	slog.Info("Shutting down")
	shutdownCtx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	// Connections still open after the grace period are not a failed run.
	if err := router.Shutdown(shutdownCtx); err != nil {
		slog.Warn("Server shutdown", "error", err)
	}
	return nil
}
