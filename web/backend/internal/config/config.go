package config

import (
	"encoding/hex"
	"errors"
	"fmt"
	"net/mail"
	"net/url"
	"os"
	"strconv"
	"strings"
	"time"

	"tunnelwand-backend/internal/clientip"
)

// Values baked in as local-development conveniences. Outside of
// APP_ENV=development, Validate refuses to start if these are still in
// effect — see the "any credential is still at its default value" guard.
const (
	envDevelopment       = "development"
	devPostgresPassword  = "tunnelwand@dev"
	devPostgresSSLMode   = "disable"
	devCORSAllowedOrigin = "http://localhost:*,http://127.0.0.1:*,tauri://localhost,http://tauri.localhost"
	devAppURL            = "http://localhost:8188"
	// siteOrigin is the website, whose beta form posts to the waiting list.
	siteOrigin           = "https://tunnelwand.com"
	devSiteAllowedOrigin = siteOrigin + ",http://localhost:*,http://127.0.0.1:*"
)

// maxAccessTokenTTL bounds ACCESS_TOKEN_TTL: access tokens are meant to be
// short lived and renewed with the refresh token.
const maxAccessTokenTTL = time.Hour

type Config struct {
	Database DatabaseConfig
	Server   ServerConfig
	Auth     AuthConfig
	SMTP     SMTPConfig
	Google   GoogleConfig
	App      AppConfig
	CORS     CORSConfig
	// TrustedProxies are the reverse proxies in front of this server whose
	// X-Forwarded-For header gives the end user's IP. Empty trusts none.
	TrustedProxies clientip.TrustedProxies
}

type DatabaseConfig struct {
	URL             string
	Host            string
	Port            int
	User            string
	Password        string
	Name            string
	SSLMode         string
	MaxOpenConns    int
	MaxIdleConns    int
	ConnMaxLifetime time.Duration
	ConnMaxIdleTime time.Duration
	// URLBuiltFromParts is true when DATABASE_URL was not set explicitly and
	// URL was instead assembled from the POSTGRES_* fields above. It scopes
	// the default-credential guard in Validate to the case where Password/
	// SSLMode actually feed the connection string — an operator who passes a
	// fully-formed DATABASE_URL (e.g. a managed Postgres URL) shouldn't be
	// blocked by unrelated POSTGRES_PASSWORD/POSTGRES_SSL_MODE defaults.
	URLBuiltFromParts bool
}

type ServerConfig struct {
	Port         string
	Host         string
	ReadTimeout  time.Duration
	WriteTimeout time.Duration
	IdleTimeout  time.Duration
}

type AuthConfig struct {
	// SymmetricKey is the hex-encoded 32-byte PASETO v4.local key.
	SymmetricKey    string
	AccessTokenTTL  time.Duration
	RefreshTokenTTL time.Duration
}

type SMTPConfig struct {
	Host     string
	Port     int
	Username string
	Password string
	From     string
	// UseTLS selects implicit TLS (port 465). Otherwise STARTTLS is used.
	UseTLS bool
	// AllowInsecure permits clear-text delivery to a server that is not on
	// this machine. Development only.
	AllowInsecure bool
}

// Configured reports whether outgoing email is set up.
func (s SMTPConfig) Configured() bool {
	return s.Host != ""
}

// GoogleConfig holds the OAuth clients for Google sign-in. Each platform is off
// while its client is not set.
type GoogleConfig struct {
	// WebClientID is the "Web application" client. Android asks Google for ID
	// tokens with it as the audience; it needs no secret.
	WebClientID string
	// DesktopClientID and DesktopClientSecret are the "Desktop app" client. The
	// server redeems the desktop app's authorization codes with them.
	DesktopClientID     string
	DesktopClientSecret string
}

type AppConfig struct {
	Environment string
	// PublicURL is the address users reach this server on. Email links start
	// with it.
	PublicURL   string
	AutoMigrate bool
}

// CORSConfig lists the browser Origins the API will echo back in
// Access-Control-Allow-Origin. Each entry is either an exact origin
// ("https://app.example.com") or a host with a wildcard port
// ("http://localhost:*"); the literal "*" allows any origin and must be set
// explicitly (it is never a default). An empty list denies all cross-origin
// requests, which is the default outside of development.
type CORSConfig struct {
	AllowedOrigins []string
	// WaitlistOrigins are the origins of the website's beta form. They apply to
	// the waiting list's route only, in place of AllowedOrigins.
	WaitlistOrigins []string
}

func Load() (*Config, error) {
	appEnv := getEnvOrDefault("APP_ENV", envDevelopment)
	isDev := appEnv == envDevelopment

	trustedProxies, err := clientip.FromSetting(os.Getenv("TRUSTED_PROXIES"), !isDev)
	if err != nil {
		return nil, err
	}

	publicURL := os.Getenv("APP_URL")
	if publicURL == "" && isDev {
		publicURL = devAppURL
	}

	var env envReader
	cfg := &Config{
		TrustedProxies: trustedProxies,
		Database: DatabaseConfig{
			URL:             getEnvOrDefault("DATABASE_URL", ""),
			Host:            getEnvOrDefault("POSTGRES_HOST", "localhost"),
			Port:            env.int("POSTGRES_PORT", 5433),
			User:            getEnvOrDefault("POSTGRES_USER", "tunnelwand"),
			Password:        getEnvOrDefault("POSTGRES_PASSWORD", devPostgresPassword),
			Name:            getEnvOrDefault("POSTGRES_DB", "tunnelwand"),
			SSLMode:         getEnvOrDefault("POSTGRES_SSL_MODE", devPostgresSSLMode),
			MaxOpenConns:    env.int("DB_MAX_OPEN_CONNS", 25),
			MaxIdleConns:    env.int("DB_MAX_IDLE_CONNS", 5),
			ConnMaxLifetime: env.duration("DB_CONN_MAX_LIFETIME", 5*time.Minute),
			ConnMaxIdleTime: env.duration("DB_CONN_MAX_IDLE_TIME", 10*time.Minute),
		},
		Server: ServerConfig{
			Port:         getEnvOrDefault("PORT", "8188"),
			Host:         getEnvOrDefault("HOST", "0.0.0.0"),
			ReadTimeout:  env.duration("SERVER_READ_TIMEOUT", 30*time.Second),
			WriteTimeout: env.duration("SERVER_WRITE_TIMEOUT", 30*time.Second),
			IdleTimeout:  env.duration("SERVER_IDLE_TIMEOUT", 120*time.Second),
		},
		Auth: AuthConfig{
			SymmetricKey:    os.Getenv("PASETO_SYMMETRIC_KEY"),
			AccessTokenTTL:  env.duration("ACCESS_TOKEN_TTL", 15*time.Minute),
			RefreshTokenTTL: env.duration("REFRESH_TOKEN_TTL", 30*24*time.Hour),
		},
		SMTP: SMTPConfig{
			Host:          strings.TrimSpace(os.Getenv("SMTP_HOST")),
			Port:          env.int("SMTP_PORT", 587),
			Username:      os.Getenv("SMTP_USERNAME"),
			Password:      os.Getenv("SMTP_PASSWORD"),
			From:          strings.TrimSpace(os.Getenv("SMTP_FROM")),
			UseTLS:        env.bool("SMTP_USE_TLS", false),
			AllowInsecure: env.bool("SMTP_ALLOW_INSECURE", false),
		},
		Google: GoogleConfig{
			WebClientID:         strings.TrimSpace(os.Getenv("GOOGLE_WEB_CLIENT_ID")),
			DesktopClientID:     strings.TrimSpace(os.Getenv("GOOGLE_DESKTOP_CLIENT_ID")),
			DesktopClientSecret: strings.TrimSpace(os.Getenv("GOOGLE_DESKTOP_CLIENT_SECRET")),
		},
		App: AppConfig{
			Environment: appEnv,
			PublicURL:   strings.TrimRight(publicURL, "/"),
			AutoMigrate: env.bool("AUTO_MIGRATE", true),
		},
		CORS: CORSConfig{
			AllowedOrigins:  parseCORSOrigins(os.Getenv("CORS_ALLOWED_ORIGINS"), appEnv),
			WaitlistOrigins: parseWaitlistOrigins(os.Getenv("WAITLIST_ALLOWED_ORIGINS"), appEnv),
		},
	}

	if err := errors.Join(env.errs...); err != nil {
		return nil, err
	}

	if cfg.Database.URL == "" && cfg.Database.User != "" {
		cfg.Database.URL = buildDatabaseURL(cfg.Database)
		cfg.Database.URLBuiltFromParts = true
	}

	if err := cfg.Validate(); err != nil {
		return nil, err
	}

	return cfg, nil
}

// parseCORSOrigins turns a comma-separated CORS_ALLOWED_ORIGINS value into a
// list of allowed origins. When the env var is unset (empty), it defaults to
// permissive localhost/Tauri patterns in development and to an empty,
// deny-by-default list everywhere else — a missing env var must never widen
// access outside development.
func parseCORSOrigins(raw, appEnv string) []string {
	if raw == "" {
		if appEnv != envDevelopment {
			return nil
		}
		raw = devCORSAllowedOrigin
	}

	return splitOrigins(raw)
}

// parseWaitlistOrigins is parseCORSOrigins for WAITLIST_ALLOWED_ORIGINS, which
// defaults to the website, and in development to local addresses as well.
func parseWaitlistOrigins(raw, appEnv string) []string {
	switch {
	case raw != "":
		return splitOrigins(raw)
	case appEnv == envDevelopment:
		return splitOrigins(devSiteAllowedOrigin)
	default:
		return []string{siteOrigin}
	}
}

func splitOrigins(raw string) []string {
	parts := strings.Split(raw, ",")
	origins := make([]string, 0, len(parts))
	for _, p := range parts {
		p = strings.TrimSpace(p)
		if p != "" {
			origins = append(origins, p)
		}
	}
	return origins
}

func (c *Config) Validate() error {
	if c.Database.URL == "" {
		return fmt.Errorf("DATABASE_URL is required")
	}
	isDev := c.App.Environment == envDevelopment

	if c.Auth.SymmetricKey == "" {
		if !isDev {
			return fmt.Errorf("PASETO_SYMMETRIC_KEY must be set outside development")
		}
	} else if key, err := hex.DecodeString(c.Auth.SymmetricKey); err != nil || len(key) != 32 {
		return fmt.Errorf("PASETO_SYMMETRIC_KEY must be 32 bytes, hex encoded (64 characters)")
	}
	if c.Auth.AccessTokenTTL <= 0 || c.Auth.AccessTokenTTL > maxAccessTokenTTL {
		return fmt.Errorf("ACCESS_TOKEN_TTL must be between 0 and %s", maxAccessTokenTTL)
	}
	if c.Auth.RefreshTokenTTL <= c.Auth.AccessTokenTTL {
		return fmt.Errorf("REFRESH_TOKEN_TTL must be longer than ACCESS_TOKEN_TTL")
	}
	if err := c.validateEmail(isDev); err != nil {
		return err
	}
	if (c.Google.DesktopClientID == "") != (c.Google.DesktopClientSecret == "") {
		return fmt.Errorf("set both GOOGLE_DESKTOP_CLIENT_ID and GOOGLE_DESKTOP_CLIENT_SECRET, or neither")
	}

	// Fail fast if a non-development environment would otherwise silently
	// inherit the local-dev Postgres defaults (e.g. a missing/typo'd env var
	// in staging or production). Only applies when those fields actually
	// feed the connection string — an explicit DATABASE_URL is exempt.
	if !isDev && c.Database.URLBuiltFromParts {
		if c.Database.Password == devPostgresPassword {
			return fmt.Errorf("POSTGRES_PASSWORD is still set to its development default; set a real password before running with APP_ENV=%s", c.App.Environment)
		}
		if c.Database.SSLMode == devPostgresSSLMode {
			return fmt.Errorf("POSTGRES_SSL_MODE is still %q; set it to \"require\" or stronger before running with APP_ENV=%s", devPostgresSSLMode, c.App.Environment)
		}
	}

	return nil
}

// validateEmail checks the SMTP and APP_URL settings. Verification and password
// reset depend on them, so outside development they are mandatory.
func (c *Config) validateEmail(isDev bool) error {
	if !isDev {
		var missing []string
		if c.SMTP.Host == "" {
			missing = append(missing, "SMTP_HOST")
		}
		if c.SMTP.From == "" {
			missing = append(missing, "SMTP_FROM")
		}
		if c.App.PublicURL == "" {
			missing = append(missing, "APP_URL")
		}
		if len(missing) > 0 {
			return fmt.Errorf("email is not configured: set %s", strings.Join(missing, ", "))
		}
		if c.SMTP.AllowInsecure {
			return fmt.Errorf("SMTP_ALLOW_INSECURE is only allowed in development")
		}
	}
	if !c.SMTP.Configured() {
		return nil
	}

	if _, err := mail.ParseAddress(c.SMTP.From); err != nil {
		return fmt.Errorf("SMTP_FROM must be an email address")
	}
	if c.SMTP.Port < 1 || c.SMTP.Port > 65535 {
		return fmt.Errorf("SMTP_PORT is out of range")
	}
	if (c.SMTP.Username == "") != (c.SMTP.Password == "") {
		return fmt.Errorf("set both SMTP_USERNAME and SMTP_PASSWORD, or neither")
	}
	u, err := url.Parse(c.App.PublicURL)
	if err != nil || u.Host == "" || (u.Scheme != "http" && u.Scheme != "https") || u.RawQuery != "" || u.Fragment != "" {
		return fmt.Errorf("APP_URL must be an http or https URL without query or fragment")
	}
	if !isDev && u.Scheme != "https" {
		return fmt.Errorf("APP_URL must use https outside development")
	}
	return nil
}

func buildDatabaseURL(db DatabaseConfig) string {
	return fmt.Sprintf("postgres://%s:%s@%s:%d/%s?sslmode=%s",
		url.QueryEscape(db.User),
		url.QueryEscape(db.Password),
		db.Host,
		db.Port,
		db.Name,
		db.SSLMode,
	)
}

func getEnvOrDefault(key, defaultValue string) string {
	if value := os.Getenv(key); value != "" {
		return value
	}
	return defaultValue
}

// envReader reads typed settings. An unset or empty variable takes its default;
// one that is set and cannot be read is an error, so that a typo does not leave
// the default silently in effect.
type envReader struct{ errs []error }

func readEnv[T any](r *envReader, key, want string, defaultValue T, parse func(string) (T, error)) T {
	raw := os.Getenv(key)
	if raw == "" {
		return defaultValue
	}
	value, err := parse(raw)
	if err != nil {
		// Neither the value nor the parse error, which quotes it: a secret may
		// have been put in the wrong variable.
		r.errs = append(r.errs, fmt.Errorf("%s must be %s", key, want))
		return defaultValue
	}
	return value
}

func (r *envReader) int(key string, defaultValue int) int {
	return readEnv(r, key, "a whole number", defaultValue, strconv.Atoi)
}

func (r *envReader) bool(key string, defaultValue bool) bool {
	return readEnv(r, key, "true or false", defaultValue, strconv.ParseBool)
}

func (r *envReader) duration(key string, defaultValue time.Duration) time.Duration {
	return readEnv(r, key, "a duration such as 30s, 15m or 720h", defaultValue, time.ParseDuration)
}
