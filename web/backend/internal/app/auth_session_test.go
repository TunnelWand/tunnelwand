package app

import (
	"bufio"
	"bytes"
	"encoding/json"
	"fmt"
	"net"
	"slices"
	"strings"
	"sync"
	"testing"
	"time"

	"aidanwoods.dev/go-paseto"
	"github.com/google/uuid"

	"tunnelwand-backend/internal/app/features/auth/adapter/httpapi"
	"tunnelwand-backend/internal/app/features/auth/domain"
)

func TestSignupLoginMe(t *testing.T) {
	h := newHarness(t, setup{})

	r := h.expect(h.post("/auth/signup", map[string]string{
		"email": "  Alice@Example.COM ", "username": "alice", "password": testPassword,
	}), 201, "User created")
	if r.Status != "success" || r.header.Get("Cache-Control") != "no-store" {
		t.Errorf("envelope status %q, Cache-Control %q", r.Status, r.header.Get("Cache-Control"))
	}
	c := h.creds(r)
	if c.User.Email != "alice@example.com" || c.User.Username != "alice" || c.User.EmailVerified || c.ExpiresIn != 900 {
		t.Errorf("credentials = %+v", c)
	}
	if !strings.HasPrefix(c.Token, "v4.local.") {
		t.Errorf("access token is not PASETO v4.local: %.12s", c.Token)
	}

	// The Android client sends a platform, the desktop one may not.
	login := h.creds(h.expect(h.post("/auth/login", map[string]string{
		"email": "ALICE@example.com", "password": testPassword, "platform": "android",
	}), 200, "Login successful"))

	me := h.expect(h.get("/me", login.Token), 200, "User retrieved")
	var got map[string]any
	if err := json.Unmarshal(me.Data, &got); err != nil {
		t.Fatal(err)
	}
	for key, want := range map[string]any{
		"user_id": c.User.ID, "email": "alice@example.com", "username": "alice",
		"platform": "android", "email_verified": false,
	} {
		if got[key] != want {
			t.Errorf("me[%s] = %v, want %v", key, got[key], want)
		}
	}
}

func TestSignupRejections(t *testing.T) {
	h := newHarness(t, setup{})
	h.signup("alice@example.com")

	for _, tc := range []struct {
		name, email, username, password string
		status                          int
		message                         string
	}{
		{"duplicate email", "ALICE@example.com", "other", testPassword, 409, "Email is already registered"},
		{"duplicate username", "bob@example.com", "ALICE_U", testPassword, 409, "Username is already taken"},
		{"not an email", "bob", "bobby", testPassword, 400, "Enter a valid email address"},
		{"display name form", "Bob <bob@example.com>", "bobby", testPassword, 400, "Enter a valid email address"},
		{"header injection", "bob@example.com\r\nBcc: x@example.com", "bobby", testPassword, 400, "Enter a valid email address"},
		{"short password", "bob@example.com", "bobby", "short", 400, "Password must be at least 8 characters"},
		{"huge password", "bob@example.com", "bobby", strings.Repeat("a", 257), 400, ""},
		{"bad username", "bob@example.com", "<script>", testPassword, 400, ""},
	} {
		t.Run(tc.name, func(t *testing.T) {
			h.t = t
			h.expect(h.post("/auth/signup", map[string]string{
				"email": tc.email, "username": tc.username, "password": tc.password,
			}), tc.status, tc.message)
		})
	}
	h.t = t
	h.expect(h.post("/auth/signup", "{not json"), 400, "Invalid request body")
	if n := h.count(`SELECT count(*) FROM auth_users`); n != 1 {
		t.Errorf("users = %d, want 1", n)
	}
}

func TestSecretsAreStoredHashed(t *testing.T) {
	h := newHarness(t, setup{})
	c := h.signup("alice@example.com")
	verifyToken := h.mailedToken("alice@example.com", "verify-email")

	var hash string
	if err := h.db.QueryRow(`SELECT password_hash FROM auth_users`).Scan(&hash); err != nil {
		t.Fatal(err)
	}
	if !strings.HasPrefix(hash, "$argon2id$v=19$m=19456,t=2,p=1$") || strings.Contains(hash, testPassword) {
		t.Errorf("password hash = %q", hash)
	}
	for table, token := range map[string]string{"auth_refresh_tokens": c.RefreshToken, "auth_email_tokens": verifyToken} {
		var stored []byte
		if err := h.db.QueryRow(`SELECT token_hash FROM ` + table).Scan(&stored); err != nil {
			t.Fatal(err)
		}
		if len(stored) != 32 || bytes.Contains(stored, []byte(token)) {
			t.Errorf("%s stores %d bytes, want a SHA-256", table, len(stored))
		}
	}
}

// A wrong password and an unknown email must look the same and cost the same.
func TestLoginDoesNotRevealAccounts(t *testing.T) {
	h := newHarness(t, setup{})
	h.signup("alice@example.com")

	timed := func(email string) (response, time.Duration) {
		var times []time.Duration
		var r response
		for range 7 {
			start := time.Now()
			r = h.expect(h.login(email, "wrong password"), 401, "Invalid email or password")
			times = append(times, time.Since(start))
		}
		slices.Sort(times)
		return r, times[len(times)/2]
	}
	known, knownTime := timed("alice@example.com")
	unknown, unknownTime := timed("nobody@example.com")
	if known.errorCode() != unknown.errorCode() || string(known.Data) != string(unknown.Data) {
		t.Errorf("answers differ: %s / %s", known.raw, unknown.raw)
	}
	// Without the dummy hash an unknown email would answer many times faster.
	if unknownTime < knownTime/3 {
		t.Errorf("unknown email answered in %s, wrong password in %s", unknownTime, knownTime)
	}
}

func TestRefreshRotationAndReuseDetection(t *testing.T) {
	h := newHarness(t, setup{})
	first := h.signup("alice@example.com")
	other := h.creds(h.expect(h.login("alice@example.com", testPassword), 200, ""))

	second := h.creds(h.expect(h.refresh(first.RefreshToken), 200, "Tokens refreshed"))
	third := h.creds(h.expect(h.refresh(second.RefreshToken), 200, ""))
	if first.RefreshToken == second.RefreshToken || second.RefreshToken == third.RefreshToken {
		t.Fatal("refresh token did not rotate")
	}
	h.expect(h.get("/me", third.Token), 200, "")

	// Somebody presents a token that was already rotated away.
	h.expect(h.refresh(first.RefreshToken), 401, "Invalid or expired refresh token")

	h.expect(h.refresh(third.RefreshToken), 401, "")
	for _, token := range []string{first.Token, second.Token, third.Token} {
		h.expect(h.get("/me", token), 401, "")
	}
	// Only that session dies.
	h.expect(h.get("/me", other.Token), 200, "")
	h.expect(h.refresh(other.RefreshToken), 200, "")

	h.expect(h.refresh("made-up"), 401, "")
	h.expect(h.refresh(""), 400, "refresh_token is required")
}

func TestConcurrentRefreshSucceedsOnce(t *testing.T) {
	h := newHarness(t, setup{})
	c := h.signup("alice@example.com")

	const n = 8
	results := make([]response, n)
	var wg sync.WaitGroup
	for i := range n {
		wg.Go(func() { results[i] = h.refresh(c.RefreshToken) })
	}
	wg.Wait()

	var ok []response
	for _, r := range results {
		switch r.status {
		case 200:
			ok = append(ok, r)
		case 401:
		default:
			t.Errorf("unexpected %d: %s", r.status, r.raw)
		}
	}
	if len(ok) != 1 {
		t.Fatalf("%d refreshes succeeded, want 1", len(ok))
	}
	// The others were reuse, so the winner's session is gone as well.
	h.expect(h.refresh(h.creds(ok[0]).RefreshToken), 401, "")
}

// A client looping on refresh cannot grow the token table without bound.
func TestRefreshIsLimitedPerSession(t *testing.T) {
	h := newHarness(t, setup{limits: tight(func(l *domain.Limits) {
		l.RefreshSession = domain.Limit{Max: 3, Window: time.Minute}
	})})
	c := h.signup("alice@example.com") // the first of the three
	other := h.creds(h.expect(h.login("alice@example.com", testPassword), 200, ""))

	second := h.creds(h.expect(h.refresh(c.RefreshToken), 200, ""))
	third := h.creds(h.expect(h.refresh(second.RefreshToken), 200, ""))
	h.expectLimited(h.refresh(third.RefreshToken))
	h.expect(h.refresh(other.RefreshToken), 200, "")
	if n := h.count(`SELECT count(*) FROM auth_refresh_tokens`); n != 5 {
		t.Errorf("refresh tokens = %d, want 5", n)
	}

	// Refused, not spent: the same token works later.
	h.clock.Advance(61 * time.Second)
	fourth := h.creds(h.expect(h.refresh(third.RefreshToken), 200, ""))

	// Being over the limit does not hide that a token was used twice.
	fifth := h.creds(h.expect(h.refresh(fourth.RefreshToken), 200, ""))
	sixth := h.creds(h.expect(h.refresh(fifth.RefreshToken), 200, ""))
	h.expectLimited(h.refresh(sixth.RefreshToken))
	h.expect(h.refresh(fourth.RefreshToken), 401, "")
	h.expect(h.get("/me", sixth.Token), 401, "")
}

// A NUL byte is something Postgres refuses; it must not become a server error.
func TestLoginWithUnstorableEmail(t *testing.T) {
	h := newHarness(t, setup{})
	for _, email := range []string{"a\x00@example.test", "\x00", "not an address", strings.Repeat("a", 300) + "@example.test"} {
		h.expect(h.login(email, testPassword), 401, "Invalid email or password")
	}
	h.expect(h.login("  ", testPassword), 400, "Email and password are required")
}

func TestTokenLifetimes(t *testing.T) {
	h := newHarness(t, setup{})
	c := h.signup("alice@example.com")

	h.clock.Advance(14 * time.Minute)
	h.expect(h.get("/me", c.Token), 200, "")
	h.clock.Advance(2 * time.Minute)
	h.expect(h.get("/me", c.Token), 401, "Invalid or expired token")

	next := h.creds(h.expect(h.refresh(c.RefreshToken), 200, ""))
	h.expect(h.get("/me", next.Token), 200, "")

	h.clock.Advance(31 * 24 * time.Hour)
	h.expect(h.refresh(next.RefreshToken), 401, "")
}

func TestForgedAccessTokens(t *testing.T) {
	h := newHarness(t, setup{})
	c := h.signup("alice@example.com")
	var sessionID string
	if err := h.db.QueryRow(`SELECT id FROM auth_sessions`).Scan(&sessionID); err != nil {
		t.Fatal(err)
	}
	right, err := paseto.V4SymmetricKeyFromHex(testKey)
	if err != nil {
		t.Fatal(err)
	}

	forge := func(key paseto.V4SymmetricKey, change func(*paseto.Token)) string {
		now := time.Now()
		tok := paseto.NewToken()
		tok.SetIssuer("tunnelwand")
		tok.SetAudience("tunnelwand-account")
		tok.SetSubject(c.User.ID)
		tok.SetIssuedAt(now)
		tok.SetNotBefore(now)
		tok.SetExpiration(now.Add(time.Minute))
		tok.SetString("sid", sessionID)
		change(&tok)
		return tok.V4Encrypt(key, nil)
	}
	unchanged := func(*paseto.Token) {}
	h.expect(h.get("/me", forge(right, unchanged)), 200, "") // the forger itself is sound

	tampered := c.Token[:len(c.Token)-4] + "AAAA"
	for name, token := range map[string]string{
		"garbage":         "v4.local.garbage",
		"tampered":        tampered,
		"other key":       forge(paseto.NewV4SymmetricKey(), unchanged),
		"unknown session": forge(right, func(t *paseto.Token) { t.SetString("sid", uuid.NewString()) }),
		"other user":      forge(right, func(t *paseto.Token) { t.SetSubject(uuid.NewString()) }),
		"wrong audience":  forge(right, func(t *paseto.Token) { t.SetAudience("desktop") }),
		"refresh token":   c.RefreshToken,
	} {
		if r := h.get("/me", token); r.status != 401 {
			t.Errorf("%s accepted: %d %s", name, r.status, r.raw)
		}
	}
	h.expect(h.get("/me", ""), 401, "Authorization header required")
}

func (h *harness) sessionList(token string) []httpapi.Session {
	h.t.Helper()
	r := h.expect(h.get("/me/sessions", token), 200, "Sessions retrieved")
	var list []httpapi.Session
	if err := json.Unmarshal(r.Data, &list); err != nil {
		h.t.Fatalf("sessions: %v in %s", err, r.raw)
	}
	return list
}

func TestSessionListAndRevoke(t *testing.T) {
	h := newHarness(t, setup{})
	desktop := h.signup("alice@example.com")
	phone := h.creds(h.expect(h.post("/auth/login", map[string]string{
		"email": "alice@example.com", "password": testPassword, "platform": "android",
	}), 200, ""))
	mallory := h.signup("mallory@example.com")

	list := h.sessionList(desktop.Token)
	if len(list) != 2 {
		t.Fatalf("sessions = %+v, want 2", list)
	}
	var phoneID, desktopID string
	for _, s := range list {
		if s.IPAddress != "127.0.0.1" || s.CreatedAt.IsZero() || s.ID == "" {
			t.Errorf("session = %+v", s)
		}
		if s.Platform == "android" {
			phoneID = s.ID
		} else if s.Current {
			desktopID = s.ID
		}
	}
	if phoneID == "" || desktopID == "" {
		t.Fatalf("platform or current flag wrong: %+v", list)
	}

	revoke := func(token, id string) response {
		return h.send(call{method: "DELETE", path: "/api/v1/me/sessions/" + id, token: token})
	}
	h.expect(revoke(mallory.Token, phoneID), 404, "Session not found")
	h.expect(revoke(desktop.Token, "not-a-uuid"), 404, "")
	h.expect(h.get("/me", phone.Token), 200, "")

	h.expect(revoke(desktop.Token, phoneID), 200, "Session revoked")
	h.expect(h.get("/me", phone.Token), 401, "")
	h.expect(h.refresh(phone.RefreshToken), 401, "")
	h.expect(revoke(desktop.Token, phoneID), 404, "")
	if got := h.sessionList(desktop.Token); len(got) != 1 {
		t.Errorf("sessions after revoke = %+v", got)
	}

	// Revoking the current session ends this one too.
	h.expect(revoke(desktop.Token, desktopID), 200, "")
	h.expect(h.get("/me/sessions", desktop.Token), 401, "")
}

func TestLogout(t *testing.T) {
	h := newHarness(t, setup{})
	byAccess := h.signup("alice@example.com")
	byRefresh := h.creds(h.expect(h.login("alice@example.com", testPassword), 200, ""))
	keep := h.creds(h.expect(h.login("alice@example.com", testPassword), 200, ""))

	h.expect(h.send(call{method: "POST", path: "/api/v1/auth/logout", token: byAccess.Token}), 200, "Logged out")
	h.expect(h.get("/me", byAccess.Token), 401, "")
	h.expect(h.refresh(byAccess.RefreshToken), 401, "")

	// With an expired or absent access token the refresh token is enough, and
	// signing out twice is not an error.
	body := map[string]string{"refresh_token": byRefresh.RefreshToken}
	h.expect(h.post("/auth/logout", body), 200, "Logged out")
	h.expect(h.post("/auth/logout", body), 200, "Logged out")
	h.expect(h.get("/me", byRefresh.Token), 401, "")

	h.expect(h.post("/auth/logout", nil), 401, "")
	h.expect(h.send(call{method: "POST", path: "/api/v1/auth/logout", token: byAccess.Token}), 401, "")
	h.expect(h.get("/me", keep.Token), 200, "")
}

// Only the headers are sent: the server must refuse on the declared length,
// before reading a body.
func TestOversizedBodyIsRefused(t *testing.T) {
	h := newHarness(t, setup{})
	conn, err := net.Dial("tcp", strings.TrimPrefix(h.base, "http://"))
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Close()
	if err := conn.SetDeadline(time.Now().Add(5 * time.Second)); err != nil {
		t.Fatal(err)
	}
	if _, err := fmt.Fprintf(conn, "POST /api/v1/auth/login HTTP/1.1\r\nHost: test\r\n"+
		"Content-Type: application/json\r\nContent-Length: %d\r\n\r\n", maxBodyBytes+1); err != nil {
		t.Fatal(err)
	}
	status, err := bufio.NewReader(conn).ReadString('\n')
	if err != nil || !strings.Contains(status, " 413 ") {
		t.Errorf("status line = %q, %v; want 413", status, err)
	}
}
