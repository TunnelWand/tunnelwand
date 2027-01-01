package app

import (
	"bytes"
	"context"
	"io"
	"log"
	"log/slog"
	"os"
	"slices"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/cloudwego/hertz/pkg/common/hlog"

	"tunnelwand-backend/internal/app/features/auth/domain"
	"tunnelwand-backend/internal/database"
	"tunnelwand-backend/internal/mail"
)

func (h *harness) verifyEmail(token, password string) response {
	h.t.Helper()
	return h.post("/auth/verify-email", map[string]string{"token": token, "password": password})
}

func (h *harness) forgot(email string) response {
	h.t.Helper()
	return h.post("/auth/forgot-password", map[string]string{"email": email})
}

func (h *harness) reset(token, password string) response {
	h.t.Helper()
	return h.post("/auth/reset-password", map[string]string{"token": token, "password": password})
}

func (h *harness) resend(accessToken string) response {
	h.t.Helper()
	return h.send(call{method: "POST", path: "/api/v1/auth/verify-email/resend", token: accessToken})
}

func (h *harness) verified(accessToken string) bool {
	h.t.Helper()
	r := h.expect(h.get("/me", accessToken), 200, "")
	return strings.Contains(string(r.Data), `"email_verified":true`)
}

func TestEmailVerification(t *testing.T) {
	h := newHarness(t, setup{})
	c := h.signup("alice@example.com")
	first := h.mailedToken("alice@example.com", "verify-email")

	h.expect(h.resend(c.Token), 200, "Verification email sent")
	second := h.mailedToken("alice@example.com", "verify-email")
	if first == second {
		t.Fatal("resend reused the token")
	}
	h.expect(h.verifyEmail(first, testPassword), 400, "This link is invalid or has expired")
	// A verification token is no reset token.
	h.expect(h.reset(second, "another password"), 400, "")
	if h.verified(c.Token) {
		t.Fatal("verified too early")
	}

	// The link alone is not enough, and a refused attempt leaves it usable.
	h.expect(h.verifyEmail(second, ""), 400, "Password is required")
	h.expect(h.verifyEmail(second, "wrong password"), 403, "Incorrect password")
	if h.verified(c.Token) {
		t.Fatal("verified without the password")
	}

	h.expect(h.verifyEmail(second, testPassword), 200, "Email verified")
	if !h.verified(c.Token) {
		t.Fatal("not marked verified")
	}
	h.expect(h.verifyEmail(second, testPassword), 400, "") // single use
	h.expect(h.verifyEmail("", testPassword), 400, "")

	sent := len(h.mails())
	h.expect(h.resend(c.Token), 200, "Email is already verified")
	if len(h.mails()) != sent {
		t.Error("mail sent to a verified address")
	}
	h.expect(h.resend(""), 401, "")
}

func TestEmailVerificationExpires(t *testing.T) {
	h := newHarness(t, setup{})
	h.signup("alice@example.com")
	token := h.mailedToken("alice@example.com", "verify-email")

	h.clock.Advance(25 * time.Hour)
	h.expect(h.verifyEmail(token, testPassword), 400, "This link is invalid or has expired")
}

func TestForgotPasswordDoesNotRevealAccounts(t *testing.T) {
	h := newHarness(t, setup{})
	h.signup("alice@example.com")
	before := len(h.mails())

	const message = "If an account exists for that email, a reset link has been sent"
	known := h.expect(h.forgot("alice@example.com"), 200, message)
	unknown := h.expect(h.forgot("nobody@example.com"), 200, message)
	if string(known.Data) != string(unknown.Data) || known.Status != unknown.Status {
		t.Errorf("answers differ: %s / %s", known.raw, unknown.raw)
	}
	sent := h.mails()[before:]
	if len(sent) != 1 || sent[0].To != "alice@example.com" {
		t.Errorf("sent = %+v, want one reset email to alice", sent)
	}
	h.expect(h.forgot("not an address"), 400, "Enter a valid email address")
}

func TestPasswordReset(t *testing.T) {
	h := newHarness(t, setup{})
	desktop := h.signup("alice@example.com")
	phone := h.creds(h.expect(h.login("alice@example.com", testPassword), 200, ""))
	other := h.signup("bob@example.com")
	verifyToken := h.mailedToken("alice@example.com", "verify-email")

	h.expect(h.forgot("ALICE@example.com"), 200, "")
	older := h.mailedToken("alice@example.com", "reset-password")
	h.expect(h.forgot("alice@example.com"), 200, "")
	token := h.mailedToken("alice@example.com", "reset-password")

	h.expect(h.reset(older, "a brand new password"), 400, "This link is invalid or has expired")
	h.expect(h.verifyEmail(token, testPassword), 400, "") // a reset token verifies nothing by itself
	h.expect(h.reset(token, "short"), 400, "Password must be at least 8 characters")
	h.expect(h.reset(token, "a brand new password"), 200, "")
	h.expect(h.reset(token, "yet another password"), 400, "")   // single use
	h.expect(h.verifyEmail(verifyToken, testPassword), 400, "") // voided by the reset

	for _, c := range []credentials{desktop, phone} {
		h.expect(h.get("/me", c.Token), 401, "")
		h.expect(h.refresh(c.RefreshToken), 401, "")
	}
	h.expect(h.get("/me", other.Token), 200, "")
	h.expect(h.login("alice@example.com", testPassword), 401, "")
	fresh := h.creds(h.expect(h.login("alice@example.com", "a brand new password"), 200, ""))
	if !h.verified(fresh.Token) {
		t.Error("receiving the reset link should verify the address")
	}
}

func TestPasswordResetExpires(t *testing.T) {
	h := newHarness(t, setup{})
	h.signup("alice@example.com")
	h.expect(h.forgot("alice@example.com"), 200, "")
	token := h.mailedToken("alice@example.com", "reset-password")

	h.clock.Advance(31 * time.Minute)
	h.expect(h.reset(token, "a brand new password"), 400, "This link is invalid or has expired")
	h.expect(h.login("alice@example.com", testPassword), 200, "")
}

func TestConcurrentResetSucceedsOnce(t *testing.T) {
	h := newHarness(t, setup{})
	h.signup("alice@example.com")
	h.expect(h.forgot("alice@example.com"), 200, "")
	token := h.mailedToken("alice@example.com", "reset-password")

	var wg sync.WaitGroup
	status := make([]int, 6)
	for i := range status {
		wg.Go(func() { status[i] = h.reset(token, "a brand new password").status })
	}
	wg.Wait()
	ok := 0
	for _, s := range status {
		if s == 200 {
			ok++
		} else if s != 400 {
			t.Errorf("status %d", s)
		}
	}
	if ok != 1 {
		t.Errorf("%d resets succeeded, want 1", ok)
	}
}

// Somebody registers an address they do not own. The owner cannot be tricked
// into verifying that account, and takes it back with a reset, which locks the
// squatter out.
func TestSquattedAddressIsRecoverable(t *testing.T) {
	h := newHarness(t, setup{})
	squatter := h.signup("victim@example.com")

	message := h.mails()[0]
	if !strings.Contains(message.Body, "https://accounts.test/forgot-password\n") {
		t.Errorf("the owner is not told how to take the account over:\n%s", message.Body)
	}
	if strings.Contains(message.Body, squatter.User.Username) {
		t.Errorf("text chosen by whoever signed up is mailed to the address:\n%s", message.Body)
	}
	// All the owner has is the link.
	link := h.mailedToken("victim@example.com", "verify-email")
	h.expect(h.verifyEmail(link, "the owner's password"), 403, "Incorrect password")
	if h.verified(squatter.Token) {
		t.Fatal("the squatter's account got verified")
	}

	h.expect(h.forgot("victim@example.com"), 200, "")
	h.expect(h.reset(h.mailedToken("victim@example.com", "reset-password"), "the owner's password"), 200, "")

	h.expect(h.get("/me", squatter.Token), 401, "")
	h.expect(h.refresh(squatter.RefreshToken), 401, "")
	h.expect(h.login("victim@example.com", testPassword), 401, "")
	h.expect(h.verifyEmail(link, testPassword), 400, "")
}

// Guessing the password through a verification link is bounded per account.
func TestVerifyPasswordGuessesAreLimited(t *testing.T) {
	h := newHarness(t, setup{limits: tight(func(l *domain.Limits) { l.VerifyEmail = twoPerMinute })})
	h.signup("alice@example.com")
	token := h.mailedToken("alice@example.com", "verify-email")

	h.expect(h.verifyEmail(token, "wrong password"), 403, "")
	h.expect(h.verifyEmail(token, "wrong password"), 403, "")
	h.expectLimited(h.verifyEmail(token, testPassword))
}

func TestVerificationMailIsCapped(t *testing.T) {
	h := newHarness(t, setup{limits: tight(func(l *domain.Limits) { l.VerificationMail = twoPerMinute })})
	first := h.signup("a@example.com")
	h.signup("b@example.com")
	third := h.signup("c@example.com") // the account is made, without mail

	if got := h.mails(); len(got) != 2 {
		t.Fatalf("%d messages sent, want 2", len(got))
	}
	const busy = "Email cannot be sent right now. Try again later."
	for _, c := range []credentials{first, third} {
		if r := h.expect(h.resend(c.Token), 503, busy); r.errorCode() != "SERVICE_UNAVAILABLE" {
			t.Errorf("envelope = %s", r.raw)
		}
	}
	// Reset mail has caps of its own.
	h.expect(h.forgot("c@example.com"), 200, "")
	h.mailedToken("c@example.com", "reset-password")

	h.clock.Advance(61 * time.Second)
	h.expect(h.resend(third.Token), 200, "Verification email sent")
	h.mailedToken("c@example.com", "verify-email")
}

func TestResetMailIsCapped(t *testing.T) {
	h := newHarness(t, setup{limits: tight(func(l *domain.Limits) {
		l.UnverifiedResetMail, l.ResetMail = twoPerMinute, twoPerMinute
	})})
	h.signup("owner@example.com")
	h.expect(h.verifyEmail(h.mailedToken("owner@example.com", "verify-email"), testPassword), 200, "")
	for _, email := range []string{"a@example.com", "b@example.com", "c@example.com"} {
		h.signup(email)
	}

	before := len(h.mails())
	ask := func(email string) {
		t.Helper()
		// The answer is the same whether or not a message goes out.
		h.expect(h.forgot(email), 200, "If an account exists for that email, a reset link has been sent")
		h.mails()
	}
	ask("a@example.com")
	ask("b@example.com")
	kept := h.mailedToken("a@example.com", "reset-password")
	ask("c@example.com")
	ask("a@example.com")
	if got := len(h.mails()) - before; got != 2 {
		t.Fatalf("%d reset messages for unverified accounts, want 2", got)
	}
	// A message that is not sent must not void the link already delivered.
	h.expect(h.reset(kept, "a brand new password"), 200, "")

	// The unverified accounts did not use up what a verified one needs.
	ask("owner@example.com")
	h.mailedToken("owner@example.com", "reset-password")
}

// stalledMailer delivers nothing until it is released.
type stalledMailer struct {
	release chan struct{}
	next    *fakeMailer
}

func (m stalledMailer) Send(ctx context.Context, msg mail.Message) error {
	<-m.release
	return m.next.Send(ctx, msg)
}

func TestFullMailQueue(t *testing.T) {
	delivered := &fakeMailer{}
	release := make(chan struct{})
	h := newHarness(t, setup{mailer: stalledMailer{release: release, next: delivered}})
	// Runs before the server shuts down, which waits for the queue.
	releaseAll := sync.OnceFunc(func() { close(release) })
	t.Cleanup(releaseAll)

	c := h.signup("alice@example.com")
	fill := func(request func() response) response {
		t.Helper()
		// Two workers and a hundred places.
		for range 110 {
			if r := request(); r.status != 200 {
				return r
			}
		}
		t.Fatal("the queue never filled")
		return response{}
	}
	const busy = "Email cannot be sent right now. Try again later."
	h.expect(fill(func() response { return h.resend(c.Token) }), 503, busy)

	// Verification mail does not crowd out password resets.
	h.expect(h.forgot("alice@example.com"), 200, "")
	h.expect(fill(func() response { return h.forgot("alice@example.com") }), 503, busy)
	// Full is full for any address, so the answer reveals nothing.
	h.expect(h.forgot("nobody@example.com"), 503, busy)

	releaseAll()
	h.router.FlushMail()
	delivered.mu.Lock()
	defer delivered.mu.Unlock()
	if !slices.ContainsFunc(delivered.sent, func(m mail.Message) bool { return strings.Contains(m.Body, "/reset-password#") }) {
		t.Error("no reset mail was delivered")
	}
}

func TestEmailNotConfigured(t *testing.T) {
	h := newHarness(t, setup{noMailer: true})
	c := h.signup("alice@example.com") // accounts still work

	for _, email := range []string{"alice@example.com", "nobody@example.com"} {
		h.expect(h.forgot(email), 503, "Email is not configured on this server")
	}
	h.expect(h.resend(c.Token), 503, "Email is not configured on this server")
}

func TestEmailLinkPages(t *testing.T) {
	h := newHarness(t, setup{})
	for path, want := range map[string]string{
		"/forgot-password": `data-action="forgot"`,
		"/reset-password":  `data-action="reset"`,
		"/verify-email":    `data-action="verify"`,
		"/account.js":      "location.hash",
		"/account.css":     "form[hidden]",
	} {
		res, err := h.client.Get(h.base + path)
		if err != nil {
			t.Fatal(err)
		}
		body, _ := io.ReadAll(res.Body)
		res.Body.Close()
		if res.StatusCode != 200 || !strings.Contains(string(body), want) {
			t.Errorf("%s: %d, missing %q", path, res.StatusCode, want)
		}
		csp := res.Header.Get("Content-Security-Policy")
		if !strings.Contains(csp, "default-src 'none'") || !strings.Contains(csp, "frame-ancestors 'none'") ||
			strings.Contains(csp, "unsafe") {
			t.Errorf("%s: CSP = %q", path, csp)
		}
		if res.Header.Get("Referrer-Policy") != "no-referrer" || res.Header.Get("Cache-Control") != "no-store" {
			t.Errorf("%s: headers = %v", path, res.Header)
		}
	}

	// Tokens are only read from the body.
	h.signup("alice@example.com")
	token := h.mailedToken("alice@example.com", "verify-email")
	h.expect(h.post("/auth/verify-email?token="+token, "{}"), 400, "")
}

type lockedBuffer struct {
	mu  sync.Mutex
	buf bytes.Buffer
}

func (b *lockedBuffer) Write(p []byte) (int, error) {
	b.mu.Lock()
	defer b.mu.Unlock()
	return b.buf.Write(p)
}

func (b *lockedBuffer) String() string {
	b.mu.Lock()
	defer b.mu.Unlock()
	return b.buf.String()
}

// Not parallel: it redirects the process-wide loggers.
func TestNoSecretsInLogs(t *testing.T) {
	logs := &lockedBuffer{}
	previous := slog.Default()
	slog.SetDefault(slog.New(slog.NewTextHandler(logs, &slog.HandlerOptions{Level: slog.LevelDebug})))
	hlog.SetOutput(logs)
	hlog.SetLevel(hlog.LevelTrace)
	t.Cleanup(func() {
		slog.SetDefault(previous)
		log.SetOutput(os.Stderr)
		hlog.SetOutput(os.Stderr)
		hlog.SetLevel(hlog.LevelInfo)
	})

	h := newHarness(t, setup{})
	c := h.signup("alice@example.com")
	verifyToken := h.mailedToken("alice@example.com", "verify-email")
	h.expect(h.verifyEmail(verifyToken, testPassword), 200, "")
	h.expect(h.forgot("alice@example.com"), 200, "")
	resetToken := h.mailedToken("alice@example.com", "reset-password")
	next := h.creds(h.expect(h.refresh(c.RefreshToken), 200, ""))
	h.expect(h.refresh(c.RefreshToken), 401, "") // logs a reuse warning
	h.expect(h.reset(resetToken, "a brand new password"), 200, "")
	h.expect(h.login("alice@example.com", "wrong password"), 401, "")
	h.client.CloseIdleConnections()
	h.router.Shutdown(context.Background()) //nolint:errcheck

	got := logs.String()
	if !strings.Contains(got, "refresh token reused") {
		t.Fatalf("log capture is not working:\n%s", got)
	}
	for name, secret := range map[string]string{
		"verify token": verifyToken, "reset token": resetToken, "password": testPassword,
		"new password": "a brand new password", "access token": c.Token,
		"refresh token": c.RefreshToken, "rotated refresh token": next.RefreshToken,
		"email": "alice@example.com",
	} {
		if strings.Contains(got, secret) {
			t.Errorf("%s appears in the logs", name)
		}
	}
}

func TestMigrations(t *testing.T) {
	url := testDatabaseURL(t)
	ctx := context.Background()
	db, err := database.Open(ctx, databaseConfig(url))
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { db.Close() })

	// What an installation from before this change has.
	if _, err := db.Exec(`CREATE TABLE identity_app_configs (platform text PRIMARY KEY, app_key text NOT NULL)`); err != nil {
		t.Fatal(err)
	}
	pending, err := database.Pending(ctx, db)
	if err != nil || len(pending) != 4 {
		t.Fatalf("pending = %v, %v", pending, err)
	}
	for range 2 { // a second start changes nothing
		if err := database.Migrate(ctx, db); err != nil {
			t.Fatal(err)
		}
	}
	if pending, err = database.Pending(ctx, db); err != nil || len(pending) != 0 {
		t.Errorf("pending after migrating = %v, %v", pending, err)
	}
	var left bool
	if err := db.QueryRow(`SELECT to_regclass('identity_app_configs') IS NOT NULL`).Scan(&left); err != nil || left {
		t.Errorf("identity_app_configs still there: %v %v", left, err)
	}
}
