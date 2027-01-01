package app

// Integration tests run the real router over a real socket against Postgres.
// They need TEST_DATABASE_URL and are skipped without it. Each test works in
// its own schema and drops it afterwards, e.g.
//
//	docker run -d --rm --name tw-test-pg -e POSTGRES_PASSWORD=test -p 127.0.0.1:55432:5432 postgres:16-alpine
//	TEST_DATABASE_URL='postgres://postgres:test@127.0.0.1:55432/postgres?sslmode=disable' GOWORK=off go test ./...

import (
	"bytes"
	"context"
	"crypto/rand"
	"database/sql"
	"encoding/hex"
	"encoding/json"
	"io"
	"net"
	"net/http"
	"net/url"
	"os"
	"regexp"
	"strings"
	"sync"
	"testing"
	"time"

	"tunnelwand-backend/internal/app/features/auth/adapter/httpapi"
	"tunnelwand-backend/internal/app/features/auth/domain"
	waitlistdomain "tunnelwand-backend/internal/app/features/waitlist/domain"
	"tunnelwand-backend/internal/clientip"
	"tunnelwand-backend/internal/config"
	"tunnelwand-backend/internal/database"
	"tunnelwand-backend/internal/mail"
)

const (
	testPassword = "correct horse battery"
	testKey      = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
)

type fakeMailer struct {
	mu   sync.Mutex
	sent []mail.Message
}

func (f *fakeMailer) Send(_ context.Context, m mail.Message) error {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.sent = append(f.sent, m)
	return nil
}

type clock struct {
	mu     sync.Mutex
	offset time.Duration
}

func (c *clock) Now() time.Time {
	c.mu.Lock()
	defer c.mu.Unlock()
	return time.Now().Add(c.offset)
}

func (c *clock) Advance(d time.Duration) {
	c.mu.Lock()
	defer c.mu.Unlock()
	c.offset += d
}

type harness struct {
	t      *testing.T
	base   string
	db     *sql.DB
	router *Router
	mailer *fakeMailer
	clock  *clock
	// client belongs to one server: a connection pooled for an earlier one
	// must not be reused when its port comes round again.
	client *http.Client
}

type setup struct {
	trustedProxies string
	limits         *domain.Limits
	waitlistLimits *waitlistdomain.Limits
	noMailer       bool
	// mailer replaces the recording one.
	mailer mail.Mailer
	// googleConfig turns Google sign-in on, against google.
	googleConfig *config.GoogleConfig
	google       *fakeGoogle
}

// looseLimits keeps rate limiting out of the way of tests about other things.
func looseLimits() domain.Limits {
	l := domain.Limit{Max: 10000, Window: time.Hour}
	return domain.Limits{
		SignupIP: l, SignupEmail: l, LoginIP: l, LoginEmail: l, ForgotIP: l, ForgotEmail: l,
		ResendIP: l, ResendEmail: l, DeleteIP: l, DeleteEmail: l, RefreshIP: l, LogoutIP: l,
		ResetIP: l, VerifyIP: l, VerifyEmail: l, RefreshSession: l, GoogleNonceIP: l, GoogleIP: l, LinkIP: l, LinkEmail: l,
		VerificationMail: l, ResetMail: l, UnverifiedResetMail: l,
	}
}

// testDatabaseURL creates an empty schema and returns a URL that works in it.
func testDatabaseURL(t *testing.T) string {
	t.Helper()
	base := os.Getenv("TEST_DATABASE_URL")
	if base == "" {
		t.Skip("TEST_DATABASE_URL is not set")
	}
	suffix := make([]byte, 8)
	if _, err := rand.Read(suffix); err != nil {
		t.Fatal(err)
	}
	schema := "test_" + hex.EncodeToString(suffix)

	admin, err := sql.Open("pgx", base)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { admin.Close() })
	if _, err := admin.Exec(`CREATE SCHEMA ` + schema); err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() {
		if _, err := admin.Exec(`DROP SCHEMA ` + schema + ` CASCADE`); err != nil {
			t.Errorf("drop schema: %v", err)
		}
	})

	u, err := url.Parse(base)
	if err != nil {
		t.Fatal(err)
	}
	q := u.Query()
	q.Set("search_path", schema)
	u.RawQuery = q.Encode()
	return u.String()
}

func newHarness(t *testing.T, s setup) *harness {
	t.Helper()
	cfg := &config.Config{
		Database: config.DatabaseConfig{URL: testDatabaseURL(t), MaxOpenConns: 10, MaxIdleConns: 5},
		Auth: config.AuthConfig{
			SymmetricKey:    testKey,
			AccessTokenTTL:  15 * time.Minute,
			RefreshTokenTTL: 30 * 24 * time.Hour,
		},
		App: config.AppConfig{Environment: "development", PublicURL: "https://accounts.test"},
		CORS: config.CORSConfig{
			AllowedOrigins:  []string{"tauri://localhost"},
			WaitlistOrigins: []string{"https://tunnelwand.com"},
		},
		// The defaults of config.Load.
		Server: config.ServerConfig{ReadTimeout: 30 * time.Second, WriteTimeout: 30 * time.Second, IdleTimeout: 120 * time.Second},
	}
	var err error
	if cfg.TrustedProxies, err = clientip.Parse(s.trustedProxies); err != nil {
		t.Fatal(err)
	}

	db, err := database.Open(context.Background(), cfg.Database)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { db.Close() })
	if err := database.Migrate(context.Background(), db); err != nil {
		t.Fatal(err)
	}

	listener, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	h := &harness{t: t, base: "http://" + listener.Addr().String(), db: db, mailer: &fakeMailer{}, clock: &clock{},
		client: &http.Client{Transport: &http.Transport{}, Timeout: 30 * time.Second}}

	limits := looseLimits()
	if s.limits != nil {
		limits = *s.limits
	}
	waitlistLimits := waitlistdomain.Limits{IP: domain.Limit{Max: 10000, Window: time.Hour},
		Email: domain.Limit{Max: 10000, Window: time.Hour}}
	if s.waitlistLimits != nil {
		waitlistLimits = *s.waitlistLimits
	}
	opts := Options{Limits: &limits, WaitlistLimits: &waitlistLimits, Now: h.clock.Now, Listener: listener}
	if s.googleConfig != nil {
		cfg.Google = *s.googleConfig
		opts.GoogleCertsURL = s.google.server.URL + "/certs"
		opts.GoogleTokenURL = s.google.server.URL + "/token"
	}
	switch {
	case s.mailer != nil:
		opts.Mailer = s.mailer
	case !s.noMailer:
		opts.Mailer = h.mailer
	}
	if h.router, err = NewRouter(db, cfg, opts); err != nil {
		t.Fatal(err)
	}
	go h.router.Run() //nolint:errcheck // ends at Shutdown
	t.Cleanup(func() {
		// Otherwise the server waits for the idle connections to go away.
		h.client.CloseIdleConnections()
		ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer cancel()
		_ = h.router.Shutdown(ctx)
	})

	deadline := time.Now().Add(5 * time.Second)
	for {
		res, err := h.client.Get(h.base + "/ping")
		if err == nil {
			res.Body.Close()
			return h
		}
		if time.Now().After(deadline) {
			t.Fatalf("server did not start: %v", err)
		}
		time.Sleep(10 * time.Millisecond)
	}
}

type response struct {
	status int
	header http.Header
	raw    string

	Status  string          `json:"status"`
	Message string          `json:"message"`
	Data    json.RawMessage `json:"data"`
}

func (r response) errorCode() string {
	var d struct {
		ErrorCode string `json:"error_code"`
	}
	_ = json.Unmarshal(r.Data, &d)
	return d.ErrorCode
}

type call struct {
	method, path string
	body         any
	token        string
	forwardedFor string
}

// send is safe to use from other goroutines: it reports errors without
// stopping the test.
func (h *harness) send(c call) response {
	h.t.Helper()
	var body io.Reader
	switch b := c.body.(type) {
	case nil:
	case string:
		body = strings.NewReader(b)
	default:
		raw, err := json.Marshal(b)
		if err != nil {
			h.t.Error(err)
		}
		body = bytes.NewReader(raw)
	}
	req, err := http.NewRequest(c.method, h.base+c.path, body)
	if err != nil {
		h.t.Error(err)
		return response{}
	}
	if body != nil {
		req.Header.Set("Content-Type", "application/json")
	}
	if c.token != "" {
		req.Header.Set("Authorization", "Bearer "+c.token)
	}
	if c.forwardedFor != "" {
		req.Header.Set("X-Forwarded-For", c.forwardedFor)
	}
	res, err := h.client.Do(req)
	if err != nil {
		h.t.Error(err)
		return response{}
	}
	defer res.Body.Close()
	raw, _ := io.ReadAll(res.Body)
	out := response{status: res.StatusCode, header: res.Header, raw: string(raw)}
	_ = json.Unmarshal(raw, &out)
	return out
}

func (h *harness) post(path string, body any) response {
	h.t.Helper()
	return h.send(call{method: "POST", path: "/api/v1" + path, body: body})
}

func (h *harness) get(path, token string) response {
	h.t.Helper()
	return h.send(call{method: "GET", path: "/api/v1" + path, token: token})
}

func (h *harness) expect(r response, status int, message string) response {
	h.t.Helper()
	if r.status != status {
		h.t.Fatalf("status = %d, want %d: %s", r.status, status, r.raw)
	}
	if message != "" && r.Message != message {
		h.t.Fatalf("message = %q, want %q", r.Message, message)
	}
	return r
}

type credentials struct {
	User         httpapi.User `json:"user"`
	Token        string       `json:"token"`
	RefreshToken string       `json:"refresh_token"`
	ExpiresIn    int64        `json:"expires_in"`
	Notice       string       `json:"notice"`
}

func (h *harness) creds(r response) credentials {
	h.t.Helper()
	var c credentials
	if err := json.Unmarshal(r.Data, &c); err != nil || c.Token == "" || c.RefreshToken == "" {
		h.t.Fatalf("no credentials in %s", r.raw)
	}
	return c
}

func creds(email, password string) map[string]string {
	username, _, _ := strings.Cut(email, "@")
	return map[string]string{"email": email, "username": username + "_u", "password": password}
}

func (h *harness) signup(email string) credentials {
	h.t.Helper()
	return h.creds(h.expect(h.post("/auth/signup", creds(email, testPassword)), 201, "User created"))
}

func (h *harness) login(email, password string) response {
	h.t.Helper()
	return h.post("/auth/login", map[string]string{"email": email, "password": password})
}

func (h *harness) refresh(token string) response {
	h.t.Helper()
	return h.post("/auth/refresh", map[string]string{"refresh_token": token})
}

// mails returns what has been sent, once the queue is empty.
func (h *harness) mails() []mail.Message {
	h.router.FlushMail()
	h.mailer.mu.Lock()
	defer h.mailer.mu.Unlock()
	return append([]mail.Message(nil), h.mailer.sent...)
}

var linkPattern = regexp.MustCompile(`https://accounts\.test/([a-z-]+)#token=([A-Za-z0-9_-]+)`)

// mailedToken returns the token of the latest email linking to page.
func (h *harness) mailedToken(to, page string) string {
	h.t.Helper()
	all := h.mails()
	for i := len(all) - 1; i >= 0; i-- {
		if m := linkPattern.FindStringSubmatch(all[i].Body); m != nil && all[i].To == to && m[1] == page {
			return m[2]
		}
	}
	h.t.Fatalf("no %s email to %s among %d messages", page, to, len(all))
	return ""
}

func (h *harness) count(query string, args ...any) int {
	h.t.Helper()
	var n int
	if err := h.db.QueryRow(query, args...).Scan(&n); err != nil {
		h.t.Fatal(err)
	}
	return n
}

func databaseConfig(url string) config.DatabaseConfig {
	return config.DatabaseConfig{URL: url, MaxOpenConns: 5, MaxIdleConns: 2}
}
