package config

import (
	"strings"
	"testing"
	"time"
)

func TestParseCORSOrigins_DefaultsToLocalhostInDevelopment(t *testing.T) {
	origins := parseCORSOrigins("", "development")
	if len(origins) == 0 {
		t.Fatal("expected non-empty default origins in development")
	}
	found := false
	for _, o := range origins {
		if o == "http://localhost:*" {
			found = true
		}
	}
	if !found {
		t.Errorf("expected development default to include http://localhost:*, got %v", origins)
	}
}

func TestParseCORSOrigins_DenyByDefaultOutsideDevelopment(t *testing.T) {
	for _, env := range []string{"production", "staging", ""} {
		origins := parseCORSOrigins("", env)
		if origins != nil {
			t.Errorf("env %q: expected nil (deny-all) default, got %v", env, origins)
		}
	}
}

func TestParseCORSOrigins_ExplicitValueHonoredInAnyEnv(t *testing.T) {
	origins := parseCORSOrigins(" https://app.example.com , https://other.example.com ", "production")
	want := []string{"https://app.example.com", "https://other.example.com"}
	if len(origins) != len(want) {
		t.Fatalf("expected %v, got %v", want, origins)
	}
	for i := range want {
		if origins[i] != want[i] {
			t.Errorf("expected %v, got %v", want, origins)
		}
	}
}

func baseValidConfig(env string) *Config {
	return &Config{
		Database: DatabaseConfig{
			URL:      "postgres://user:pass@host:5432/db?sslmode=require",
			Password: "some-strong-password",
			SSLMode:  "require",
		},
		Auth: AuthConfig{
			SymmetricKey:    strings.Repeat("ab", 32),
			AccessTokenTTL:  15 * time.Minute,
			RefreshTokenTTL: 720 * time.Hour,
		},
		SMTP: SMTPConfig{Host: "smtp.example.com", Port: 587, From: "noreply@example.com"},
		App:  AppConfig{Environment: env, PublicURL: "https://accounts.example.com"},
	}
}

func TestValidate_DevelopmentAllowsDefaultCredentialsAndNoEmail(t *testing.T) {
	cfg := baseValidConfig(envDevelopment)
	cfg.Database.Password = devPostgresPassword
	cfg.Database.SSLMode = devPostgresSSLMode
	cfg.Database.URLBuiltFromParts = true
	cfg.Auth.SymmetricKey = ""
	cfg.SMTP = SMTPConfig{}

	if err := cfg.Validate(); err != nil {
		t.Errorf("expected development to tolerate defaults, got: %v", err)
	}
}

func TestValidate_Rejections(t *testing.T) {
	cases := []struct {
		name, env, want string
		change          func(*Config)
	}{
		{"default password", "staging", "POSTGRES_PASSWORD", func(c *Config) {
			c.Database.Password = devPostgresPassword
			c.Database.URLBuiltFromParts = true
		}},
		{"default ssl mode", "production", "POSTGRES_SSL_MODE", func(c *Config) {
			c.Database.SSLMode = devPostgresSSLMode
			c.Database.URLBuiltFromParts = true
		}},
		{"missing key", "production", "PASETO_SYMMETRIC_KEY", func(c *Config) { c.Auth.SymmetricKey = "" }},
		{"short key", envDevelopment, "PASETO_SYMMETRIC_KEY", func(c *Config) { c.Auth.SymmetricKey = "abcd" }},
		{"long access token", envDevelopment, "ACCESS_TOKEN_TTL", func(c *Config) { c.Auth.AccessTokenTTL = 120 * time.Hour }},
		{"refresh shorter than access", envDevelopment, "REFRESH_TOKEN_TTL", func(c *Config) { c.Auth.RefreshTokenTTL = time.Minute }},
		{"no smtp", "production", "SMTP_HOST", func(c *Config) { c.SMTP = SMTPConfig{} }},
		{"no sender", "production", "SMTP_FROM", func(c *Config) { c.SMTP.From = "" }},
		{"no public url", "production", "APP_URL", func(c *Config) { c.App.PublicURL = "" }},
		{"http public url", "production", "https", func(c *Config) { c.App.PublicURL = "http://accounts.example.com" }},
		{"insecure smtp", "production", "SMTP_ALLOW_INSECURE", func(c *Config) { c.SMTP.AllowInsecure = true }},
		{"half credentials", envDevelopment, "SMTP_PASSWORD", func(c *Config) { c.SMTP.Username = "u" }},
		{"bad sender", envDevelopment, "SMTP_FROM", func(c *Config) { c.SMTP.From = "nobody" }},
		{"url with query", envDevelopment, "APP_URL", func(c *Config) { c.App.PublicURL = "https://x.example.com?a=1" }},
		{"google desktop id without secret", envDevelopment, "GOOGLE_DESKTOP_CLIENT_SECRET", func(c *Config) { c.Google.DesktopClientID = "id" }},
		{"google desktop secret without id", envDevelopment, "GOOGLE_DESKTOP_CLIENT_ID", func(c *Config) { c.Google.DesktopClientSecret = "s" }},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			cfg := baseValidConfig(tc.env)
			tc.change(cfg)
			if err := cfg.Validate(); err == nil || !strings.Contains(err.Error(), tc.want) {
				t.Errorf("Validate = %v, want an error mentioning %s", err, tc.want)
			}
		})
	}
}

func TestValidate_ExplicitDatabaseURLExemptFromDefaultCredentialGuard(t *testing.T) {
	cfg := baseValidConfig("production")
	cfg.Database.Password = devPostgresPassword // leftover default, but unused
	cfg.Database.SSLMode = devPostgresSSLMode   // leftover default, but unused
	cfg.Database.URLBuiltFromParts = false      // DATABASE_URL was set explicitly

	if err := cfg.Validate(); err != nil {
		t.Errorf("expected explicit DATABASE_URL to bypass the default-credential guard, got: %v", err)
	}
}

func setProductionEnv(t *testing.T) {
	t.Helper()
	t.Setenv("APP_ENV", "production")
	t.Setenv("DATABASE_URL", "postgres://user:pass@host:5432/db?sslmode=require")
	t.Setenv("PASETO_SYMMETRIC_KEY", strings.Repeat("ab", 32))
	t.Setenv("TRUSTED_PROXIES", "none")
	t.Setenv("SMTP_HOST", "smtp.example.com")
	t.Setenv("SMTP_FROM", "noreply@example.com")
	t.Setenv("SMTP_USERNAME", "")
	t.Setenv("SMTP_PASSWORD", "")
	t.Setenv("SMTP_ALLOW_INSECURE", "")
	t.Setenv("APP_URL", "https://accounts.example.com/")
	t.Setenv("ACCESS_TOKEN_TTL", "")
	t.Setenv("REFRESH_TOKEN_TTL", "")
}

func TestLoad_Production(t *testing.T) {
	setProductionEnv(t)
	cfg, err := Load()
	if err != nil {
		t.Fatal(err)
	}
	if cfg.Auth.AccessTokenTTL != 15*time.Minute {
		t.Errorf("default access token TTL = %s", cfg.Auth.AccessTokenTTL)
	}
	if cfg.App.PublicURL != "https://accounts.example.com" {
		t.Errorf("public URL = %q", cfg.App.PublicURL)
	}
}

func TestLoad_ProductionRequiresTrustedProxies(t *testing.T) {
	setProductionEnv(t)
	t.Setenv("TRUSTED_PROXIES", "")
	if _, err := Load(); err == nil || !strings.Contains(err.Error(), "TRUSTED_PROXIES") {
		t.Errorf("unset in production: error = %v", err)
	}
}

func TestLoad_Google(t *testing.T) {
	setProductionEnv(t)
	for _, name := range []string{"GOOGLE_WEB_CLIENT_ID", "GOOGLE_DESKTOP_CLIENT_ID", "GOOGLE_DESKTOP_CLIENT_SECRET"} {
		t.Setenv(name, "")
	}
	// Google sign-in is optional, in production too.
	cfg, err := Load()
	if err != nil || cfg.Google != (GoogleConfig{}) {
		t.Fatalf("unset: %+v, %v", cfg, err)
	}
	t.Setenv("GOOGLE_WEB_CLIENT_ID", " web ")
	t.Setenv("GOOGLE_DESKTOP_CLIENT_ID", "desktop")
	t.Setenv("GOOGLE_DESKTOP_CLIENT_SECRET", "secret")
	if cfg, err = Load(); err != nil {
		t.Fatal(err)
	}
	want := GoogleConfig{WebClientID: "web", DesktopClientID: "desktop", DesktopClientSecret: "secret"}
	if cfg.Google != want {
		t.Errorf("google = %+v", cfg.Google)
	}
}

// PASETO_TOKEN_DURATION is no longer read, so a left-over value in an old .env
// cannot stretch the life of access tokens.
func TestLoad_IgnoresLegacyTokenDuration(t *testing.T) {
	setProductionEnv(t)
	t.Setenv("PASETO_TOKEN_DURATION", "120h")
	cfg, err := Load()
	if err != nil {
		t.Fatal(err)
	}
	if cfg.Auth.AccessTokenTTL != 15*time.Minute {
		t.Errorf("access token TTL = %s", cfg.Auth.AccessTokenTTL)
	}
}

func TestParseWaitlistOrigins(t *testing.T) {
	if got := parseWaitlistOrigins("", "production"); len(got) != 1 || got[0] != "https://tunnelwand.com" {
		t.Errorf("production default = %v", got)
	}
	if got := strings.Join(parseWaitlistOrigins("", "development"), " "); got !=
		"https://tunnelwand.com http://localhost:* http://127.0.0.1:*" {
		t.Errorf("development default = %s", got)
	}
	got := parseWaitlistOrigins(" https://a.test, http://localhost:8080 ", "production")
	if strings.Join(got, " ") != "https://a.test http://localhost:8080" {
		t.Errorf("explicit = %v", got)
	}
}
