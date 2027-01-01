package app

import (
	"bytes"
	"io"
	"log/slog"
	"net/http"
	"strings"
	"testing"
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
	waitlistdomain "tunnelwand-backend/internal/app/features/waitlist/domain"
)

func signupBody(email, computer, phone, model string) map[string]string {
	return map[string]string{"email": email, "computer": computer, "phone": phone, "model": model}
}

func (h *harness) join(body any) response {
	h.t.Helper()
	return h.post("/beta/signups", body)
}

func captureLogs(t *testing.T) *lockedBuffer {
	t.Helper()
	logs := &lockedBuffer{}
	old := slog.Default()
	slog.SetDefault(slog.New(slog.NewTextHandler(logs, nil)))
	t.Cleanup(func() { slog.SetDefault(old) })
	return logs
}

func TestWaitlistSavesAndUpdates(t *testing.T) {
	logs := captureLogs(t)
	h := newHarness(t, setup{})

	first := h.expect(h.join(signupBody("Ada@Example.com", "Linux", "Android", "Pixel 8")), 200, "You're on the list")
	h.clock.Advance(time.Minute)
	again := h.expect(h.join(signupBody("ada@example.com", "Mac", "iPhone", "ignored")), 200, "You're on the list")
	// A repeat cannot be told from a first sign-up.
	if len(first.Data) != 0 || len(again.Data) != 0 {
		t.Errorf("data in %s / %s", first.raw, again.raw)
	}
	if n := h.count(`SELECT count(*) FROM beta_signups`); n != 1 {
		t.Fatalf("%d rows", n)
	}
	if n := h.count(`SELECT count(*) FROM beta_signups WHERE email = 'ada@example.com' AND computer = 'Mac'
		AND phone = 'iPhone' AND model = '' AND updated_at > created_at`); n != 1 {
		t.Error("the repeat did not update the entry")
	}

	// Text is stored as sent, never run.
	h.expect(h.join(signupBody("eve@example.com", "Linux", "Android", "x'); DROP TABLE beta_signups;--")), 200, "")
	if n := h.count(`SELECT count(*) FROM beta_signups WHERE model LIKE 'x''); DROP%'`); n != 1 {
		t.Error("model not stored literally")
	}
	if s := logs.String(); strings.Contains(s, "example.com") || strings.Contains(s, "Pixel") {
		t.Errorf("personal data in the log: %s", s)
	}
}

func TestWaitlistRejects(t *testing.T) {
	h := newHarness(t, setup{})
	good := signupBody("a@example.com", "Linux", "Android", "")
	for name, tc := range map[string]struct {
		body   any
		status int
	}{
		"bad email":  {signupBody("nope", "Linux", "Android", ""), 400},
		"bad choice": {signupBody("a@example.com", "BeOS", "Android", ""), 400},
		"long model": {signupBody("a@example.com", "Linux", "Android", strings.Repeat("a", 81)), 400},
		"wrong type": {`{"email":1,"computer":"Linux","phone":"Android"}`, 400},
		"not JSON":   {`email=a@example.com`, 400},
		"too large":  {`{"email":"a@example.com","pad":"` + strings.Repeat("a", 3<<10) + `"}`, 413},
	} {
		if r := h.join(tc.body); r.status != tc.status {
			t.Errorf("%s: %d, want %d: %s", name, r.status, tc.status, r.raw)
		}
	}
	res, err := h.client.Post(h.base+"/api/v1/beta/signups", "text/plain",
		strings.NewReader(`{"email":"a@example.com","computer":"Linux","phone":"Android"}`))
	if err != nil {
		t.Fatal(err)
	}
	res.Body.Close()
	if res.StatusCode != http.StatusUnsupportedMediaType {
		t.Errorf("text/plain: %d", res.StatusCode)
	}
	if n := h.count(`SELECT count(*) FROM beta_signups`); n != 0 {
		t.Errorf("%d rows after refused requests", n)
	}
	// Nothing reads the list.
	for _, method := range []string{"GET", "DELETE", "PUT"} {
		h.expect(h.join(good), 200, "")
		r := h.send(call{method: method, path: "/api/v1/beta/signups"})
		if r.status != 404 || strings.Contains(r.raw, "example.com") {
			t.Errorf("%s: %d %s", method, r.status, r.raw)
		}
	}
}

func TestWaitlistRateLimits(t *testing.T) {
	per := func(n int) domain.Limit { return domain.Limit{Max: n, Window: time.Hour} }
	limits := waitlistdomain.Limits{IP: per(4), Email: per(2)}
	h := newHarness(t, setup{waitlistLimits: &limits, trustedProxies: "127.0.0.1"})
	from := func(ip, email string) response {
		return h.send(call{method: "POST", path: "/api/v1/beta/signups", forwardedFor: ip,
			body: signupBody(email, "Linux", "Android", "")})
	}

	h.expect(from("203.0.113.1", "a@example.com"), 200, "")
	h.expect(from("203.0.113.2", "a@example.com"), 200, "")
	// Per email, whatever the network and the letter case.
	r := h.expect(from("203.0.113.3", "A@example.com"), 429, "")
	if r.header.Get("Retry-After") == "" {
		t.Error("no Retry-After")
	}

	for _, email := range []string{"b@example.com", "c@example.com", "d@example.com", "e@example.com"} {
		h.expect(from("198.51.100.7", email), 200, "")
	}
	h.expect(from("198.51.100.7", "f@example.com"), 429, "")
	h.expect(from("198.51.100.8", "f@example.com"), 200, "")

	h.clock.Advance(time.Hour + time.Second)
	h.expect(from("198.51.100.7", "a@example.com"), 200, "")
}

func TestWaitlistCORS(t *testing.T) {
	h := newHarness(t, setup{})
	do := func(method, path, origin string) http.Header {
		var body io.Reader
		if method == "POST" {
			body = bytes.NewReader([]byte(`{"email":"a@example.com","computer":"Linux","phone":"Android"}`))
		}
		req, err := http.NewRequest(method, h.base+path, body)
		if err != nil {
			t.Fatal(err)
		}
		req.Header.Set("Origin", origin)
		req.Header.Set("Content-Type", "application/json")
		res, err := h.client.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		res.Body.Close()
		return res.Header
	}
	const path, site, desktop = "/api/v1/beta/signups", "https://tunnelwand.com", "tauri://localhost"

	for _, method := range []string{"OPTIONS", "POST"} {
		got := do(method, path, site)
		if got.Get("Access-Control-Allow-Origin") != site || got.Get("Access-Control-Allow-Credentials") != "" {
			t.Errorf("%s from the site: %v", method, got)
		}
		for _, other := range []string{"https://evil.test", "https://tunnelwand.com.evil.test", desktop} {
			if got := do(method, path, other).Get("Access-Control-Allow-Origin"); got != "" {
				t.Errorf("%s from %s was allowed: %q", method, other, got)
			}
		}
	}
	if got := do("OPTIONS", "/api/v1/me", site).Get("Access-Control-Allow-Origin"); got != "" {
		t.Errorf("the site may call the account API: %q", got)
	}
	if got := do("OPTIONS", "/api/v1/me", desktop).Get("Access-Control-Allow-Origin"); got != desktop {
		t.Errorf("the desktop app may not: %q", got)
	}
}
