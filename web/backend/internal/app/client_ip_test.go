package app

import (
	"fmt"
	"testing"
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// The address recorded for a session shows which address the rate limits use.
func TestClientIPComesOnlyFromTrustedProxies(t *testing.T) {
	cases := []struct {
		name, trusted, sent, want string
	}{
		{"direct client", "", "", "127.0.0.1"},
		{"spoofed header is ignored", "", "1.2.3.4", "127.0.0.1"},
		{"untrusted peer", "10.0.0.0/8", "1.2.3.4", "127.0.0.1"},
		{"behind trusted proxy", "127.0.0.1", "198.51.100.1", "198.51.100.1"},
		{"spoofed prefix through proxy", "127.0.0.1", "1.2.3.4, 198.51.100.1", "198.51.100.1"},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			h := newHarness(t, setup{trustedProxies: tc.trusted})
			c := h.creds(h.expect(h.send(call{
				method: "POST", path: "/api/v1/auth/signup", forwardedFor: tc.sent,
				body: creds("alice@example.com", testPassword),
			}), 201, ""))
			if got := h.sessionList(c.Token)[0].IPAddress; got != tc.want {
				t.Errorf("ip = %q, want %q", got, tc.want)
			}
		})
	}
}

// tight returns loose limits with one of them tightened.
func tight(change func(*domain.Limits)) *domain.Limits {
	l := looseLimits()
	change(&l)
	return &l
}

var twoPerMinute = domain.Limit{Max: 2, Window: time.Minute}

func (h *harness) postFrom(ip, path string, body any) response {
	h.t.Helper()
	return h.send(call{method: "POST", path: "/api/v1" + path, body: body, forwardedFor: ip})
}

func (h *harness) expectLimited(r response) {
	h.t.Helper()
	h.expect(r, 429, "Too many attempts. Try again later.")
	if r.errorCode() != "RATE_LIMIT_EXCEEDED" || r.header.Get("Retry-After") == "" {
		h.t.Errorf("limited response = %s, Retry-After %q", r.raw, r.header.Get("Retry-After"))
	}
}

// F93: a stranger must not be able to lock an owner out.
func TestLoginLimitPerEmail(t *testing.T) {
	h := newHarness(t, setup{
		trustedProxies: "127.0.0.1",
		limits:         tight(func(l *domain.Limits) { l.LoginEmail = twoPerMinute }),
	})
	h.signup("alice@example.com")
	attempt := func(ip, email, password string) response {
		return h.postFrom(ip, "/auth/login", map[string]string{"email": email, "password": password})
	}

	// The spelling of the email does not help, and unknown addresses are
	// counted like real ones.
	for _, email := range []string{"alice@example.com", "nobody@example.com"} {
		h.expect(attempt("198.51.100.3", email, "wrong password"), 401, "")
		h.expect(attempt("198.51.100.3", " "+email, "wrong password"), 401, "")
		h.expectLimited(attempt("198.51.100.3", email, testPassword))
	}
	// A stranger's failures do not lock the owner out from elsewhere.
	h.expect(attempt("203.0.113.9", "alice@example.com", testPassword), 200, "")

	// Spreading guesses over many addresses is still bounded: 2 x 10 in all.
	for i := range 20 {
		h.expect(attempt(fmt.Sprintf("192.0.2.%d", i+1), "bob@example.com", "wrong password"), 401, "")
	}
	h.expectLimited(attempt("192.0.2.200", "bob@example.com", "wrong password"))

	h.clock.Advance(61 * time.Second)
	h.expect(attempt("198.51.100.3", "alice@example.com", testPassword), 200, "")

	// A successful sign-in clears the count.
	h.expect(attempt("198.51.100.3", "alice@example.com", "wrong password"), 401, "")
	h.expect(attempt("198.51.100.3", "alice@example.com", testPassword), 200, "")
	h.expect(attempt("198.51.100.3", "alice@example.com", "wrong password"), 401, "")
	h.expect(attempt("198.51.100.3", "alice@example.com", testPassword), 200, "")
}

func TestLimitsPerIP(t *testing.T) {
	limits := func(l *domain.Limits) {
		l.SignupIP, l.LoginIP, l.ForgotIP = twoPerMinute, twoPerMinute, twoPerMinute
		l.RefreshIP, l.ResetIP, l.VerifyIP, l.LogoutIP = twoPerMinute, twoPerMinute, twoPerMinute, twoPerMinute
	}
	h := newHarness(t, setup{trustedProxies: "127.0.0.1", limits: tight(limits)})

	n := 0
	for _, path := range []string{
		"/auth/signup", "/auth/login", "/auth/forgot-password", "/auth/refresh",
		"/auth/reset-password", "/auth/verify-email", "/auth/logout",
	} {
		// A different email each time: only the address is the same.
		body := func() map[string]string {
			n++
			email := string(rune('a'+n)) + "@example.com"
			b := creds(email, testPassword)
			b["token"], b["refresh_token"] = "x", "x"
			return b
		}
		for range 2 {
			if r := h.postFrom("198.51.100.1", path, body()); r.status == 429 || r.status >= 500 {
				t.Fatalf("%s: early %d %s", path, r.status, r.raw)
			}
		}
		h.expectLimited(h.postFrom("198.51.100.1", path, body()))
		if r := h.postFrom("198.51.100.2", path, body()); r.status == 429 {
			t.Errorf("%s: another address is limited too", path)
		}
	}
}

func TestSpoofedHeaderDoesNotEscapeIPLimit(t *testing.T) {
	h := newHarness(t, setup{limits: tight(func(l *domain.Limits) { l.LoginIP = twoPerMinute })})
	body := map[string]string{"email": "a@example.com", "password": "wrong password"}

	h.expect(h.postFrom("198.51.100.1", "/auth/login", body), 401, "")
	h.expect(h.postFrom("198.51.100.2", "/auth/login", body), 401, "")
	h.expectLimited(h.postFrom("198.51.100.3", "/auth/login", body))
}

func TestEmailLimits(t *testing.T) {
	h := newHarness(t, setup{
		trustedProxies: "127.0.0.1",
		limits: tight(func(l *domain.Limits) {
			l.SignupEmail, l.ForgotEmail, l.ResendEmail, l.DeleteEmail = twoPerMinute, twoPerMinute, twoPerMinute, twoPerMinute
		}),
	})
	c := h.signup("alice@example.com")

	h.expect(h.post("/auth/signup", creds("alice@example.com", testPassword)), 409, "")
	h.expectLimited(h.post("/auth/signup", creds("alice@example.com", testPassword)))

	// Counted whether or not the account exists.
	for _, email := range []string{"alice@example.com", "nobody@example.com"} {
		h.expect(h.forgot(email), 200, "")
		h.expect(h.forgot(email), 200, "")
		h.expectLimited(h.forgot(email))
	}

	h.expect(h.resend(c.Token), 200, "")
	h.expect(h.resend(c.Token), 200, "")
	h.expectLimited(h.resend(c.Token))

	wrong := map[string]string{"password": "wrong password"}
	h.expect(h.deleteAccount(c.Token, wrong), 403, "")
	h.expect(h.deleteAccount(c.Token, wrong), 403, "")
	h.expectLimited(h.deleteAccount(c.Token, map[string]string{"password": testPassword}))
}

// A holder of a /48 has 65,536 /64s, so the /48 has a limit of its own.
func TestIPv6PrefixCannotBeSpread(t *testing.T) {
	h := newHarness(t, setup{
		trustedProxies: "127.0.0.1",
		limits:         tight(func(l *domain.Limits) { l.LoginIP, l.SignupIP = twoPerMinute, twoPerMinute }),
	})
	n := 0
	attempt := func(ip string) response {
		n++ // a different email each time, as in password spraying
		return h.postFrom(ip, "/auth/login", map[string]string{
			"email": fmt.Sprintf("user%d@example.com", n), "password": "wrong password",
		})
	}

	// One /64 used up does not count its refused requests against the /48.
	h.expect(attempt("2001:db8:1:1::1"), 401, "")
	h.expect(attempt("2001:db8:1:1::2"), 401, "")
	for range 10 {
		h.expectLimited(attempt("2001:db8:1:1::3"))
	}
	// Four times what one /64 may do, across as many /64s as it likes.
	for i := 2; i <= 7; i++ {
		h.expect(attempt(fmt.Sprintf("2001:db8:1:%d::1", i)), 401, "")
	}
	h.expectLimited(attempt("2001:db8:1:8::1"))
	h.expect(attempt("2001:db8:2:1::1"), 401, "")
}

// Behind a proxy that appends the port, clients are still told apart.
func TestProxyThatAppendsPorts(t *testing.T) {
	h := newHarness(t, setup{
		trustedProxies: "127.0.0.1",
		limits:         tight(func(l *domain.Limits) { l.LoginIP = twoPerMinute }),
	})
	body := map[string]string{"email": "a@example.com", "password": "wrong password"}

	h.expect(h.postFrom("203.0.113.5:4411", "/auth/login", body), 401, "")
	h.expect(h.postFrom("203.0.113.5:4412", "/auth/login", body), 401, "")
	h.expectLimited(h.postFrom("203.0.113.5:4413", "/auth/login", body))
	h.expect(h.postFrom("203.0.113.6:4411", "/auth/login", body), 401, "")
}
