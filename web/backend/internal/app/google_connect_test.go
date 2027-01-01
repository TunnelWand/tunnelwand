package app

// What a Google sign-in or a password reset does to an account that is already
// there, and connecting Google to a signed-in account.

import (
	"strings"
	"testing"
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// connectBody is what a client sends to connect Google to its account.
func connectBody(h *harness, f *fakeGoogle, password, subject, email string, change func(map[string]any)) map[string]string {
	h.t.Helper()
	b := idTokenBody(h, f, subject, email, change)
	b["password"] = password
	return b
}

func (h *harness) connect(token string, body map[string]string) response {
	h.t.Helper()
	return h.send(call{method: "POST", path: "/api/v1/me/google", token: token, body: body})
}

// lastMail returns the body of the latest email to an address with subject,
// empty if there is none.
func (h *harness) lastMail(to, subject string) string {
	h.t.Helper()
	all := h.mails()
	for i := len(all) - 1; i >= 0; i-- {
		if all[i].To == to && all[i].Subject == subject {
			return all[i].Body
		}
	}
	return ""
}

const (
	resetSubject    = "Reset your TunnelWand password"
	linkedSubject   = "Google sign-in was added to your TunnelWand account"
	replacedSubject = "Your TunnelWand account was replaced"
	unprovenSubject = "A TunnelWand account was created with your email address"
)

func (h *harness) resetByMail(email, password string) response {
	h.t.Helper()
	h.expect(h.post("/auth/forgot-password", map[string]string{"email": email}), 200, "")
	return h.expect(h.post("/auth/reset-password", map[string]string{
		"token": h.mailedToken(email, "reset-password"), "password": password,
	}), 200, "")
}

func TestResetWarnsAndGoogleCanBeConnectedAgain(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})
	const email, next = "kim@outlook.example", "a brand new password"
	first := h.googleSignedIn(f, "kim-sub", email)

	r := h.resetByMail(email, next)
	if !strings.Contains(r.Message, "Google sign-in removed") || !strings.Contains(r.Message, "connect Google again") {
		t.Errorf("message = %q", r.Message)
	}
	// Said in the email too, which is read before the link is used.
	if body := h.lastMail(email, resetSubject); !strings.Contains(body, "removes Google sign-in") {
		t.Errorf("reset email does not warn: %q", body)
	}
	h.expect(h.google(f, "kim-sub", email, nil), 409, "")

	c := h.creds(h.expect(h.login(email, next), 200, ""))
	h.expect(h.connect(c.Token, connectBody(h, f, next, "kim-sub", email, nil)), 200, "Google sign-in connected")
	if got := h.me(c.Token); !got.GoogleLinked || !got.HasPassword || !got.EmailVerified {
		t.Errorf("me = %+v", got)
	}
	back := h.googleSignedIn(f, "kim-sub", email)
	if back.User.ID != first.User.ID || back.Notice != "" {
		t.Errorf("signed in to %+v with notice %q", back.User, back.Notice)
	}
	if h.lastMail(email, linkedSubject) == "" {
		t.Error("connecting Google sent no notice")
	}

	// An account without Google is not told about it.
	h.signup("plain@outlook.example")
	r = h.resetByMail("plain@outlook.example", next)
	if r.Message != "Password updated. Sign in with your new password." {
		t.Errorf("message = %q", r.Message)
	}
	if strings.Contains(h.lastMail("plain@outlook.example", resetSubject), "Google") {
		t.Error("warned about Google on an account without it")
	}
	if page := h.send(call{method: "GET", path: "/reset-password"}); !strings.Contains(page.raw, "If you use Google sign-in") {
		t.Error("the reset page does not warn")
	}
}

func TestConnectGoogleRefusals(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})
	const email = "ann@outlook.example"
	ann := h.signup(email)
	body := func(password, subject, address string) map[string]string {
		return connectBody(h, f, password, subject, address, nil)
	}

	h.expect(h.connect("", body(testPassword, "ann-sub", email)), 401, "")
	h.expect(h.connect(ann.Token, body("", "ann-sub", email)), 400, "Password is required")
	h.expect(h.connect(ann.Token, body("not the password", "ann-sub", email)), 403, "Incorrect password")
	h.expect(h.connect(ann.Token, body(testPassword, "ann-sub", "other@outlook.example")), 403,
		"Choose the Google account with the same email address as this account")
	// Google checked this address once; the account has not proved it.
	h.expect(h.connect(ann.Token, body(testPassword, "ann-sub", email)), 403,
		`Verify your email address first. "Forgot password?" does that too.`)

	// Not 401: the access token is fine.
	expired := func(m map[string]any) { m["exp"] = time.Now().Add(-time.Minute).Unix() }
	h.expect(h.connect(ann.Token, connectBody(h, f, testPassword, "ann-sub", email, expired)), 403,
		"Google sign-in failed. Try again.")
	if got := h.me(ann.Token); got.GoogleLinked || got.EmailVerified {
		t.Errorf("me = %+v", got)
	}

	h.verify(email, testPassword)
	used := body(testPassword, "ann-sub", email)
	h.expect(h.connect(ann.Token, used), 200, "")
	h.expect(h.connect(ann.Token, used), 403, "Google sign-in failed. Try again.") // replayed
	h.expect(h.connect(ann.Token, body(testPassword, "ann-sub", email)), 200, "")  // again is harmless
	const taken = "Google sign-in is already connected to a different account"
	h.expect(h.connect(ann.Token, body(testPassword, "ann-sub-2", email)), 409, taken)

	// A Google account opens one TunnelWand account only.
	bob := h.signup("bob@gmail.com")
	h.expect(h.connect(bob.Token, body(testPassword, "ann-sub", "bob@gmail.com")), 409, taken)
	if got := h.me(bob.Token); got.GoogleLinked || got.EmailVerified {
		t.Errorf("me = %+v", got)
	}

	only := h.googleSignedIn(f, "only-sub", "only@gmail.com")
	h.expect(h.connect(only.Token, body(testPassword, "only-sub", "only@gmail.com")), 409, taken)
}

// Connecting Google from a signed-in, never verified Gmail account keeps it,
// where "Continue with Google" would replace it.
func TestConnectGoogleKeepsAnUnverifiedAccount(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})
	c := h.signup("sam@gmail.com")
	nonce := h.nonce("desktop")
	f.authorize("connect", f.claims(desktopClient, "sam-sub", "sam@gmail.com", nonce))
	h.expect(h.connect(c.Token, map[string]string{
		"password": testPassword, "code": "connect", "code_verifier": codeVerifier,
		"redirect_uri": redirectURI, "nonce": nonce,
	}), 200, "")
	if got := h.me(c.Token); !got.GoogleLinked || !got.EmailVerified {
		t.Errorf("me = %+v", got)
	}
	if next := h.googleSignedIn(f, "sam-sub", "sam@gmail.com"); next.User.ID != c.User.ID {
		t.Error("the account was replaced")
	}
}

func TestConnectGoogleRateLimit(t *testing.T) {
	limits := looseLimits()
	limits.LinkEmail = domain.Limit{Max: 2, Window: time.Hour}
	h, f := newGoogleHarness(t, setup{limits: &limits})
	c := h.signup("ann@gmail.com")
	wrong := connectBody(h, f, "not the password", "ann-sub", "ann@gmail.com", nil)
	h.expect(h.connect(c.Token, wrong), 403, "")
	h.expect(h.connect(c.Token, wrong), 403, "")
	h.expect(h.connect(c.Token, connectBody(h, f, testPassword, "ann-sub", "ann@gmail.com", nil)), 429, "")
}

func TestGoogleTellsWhatItDidToAnExistingAccount(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})

	h.signup("alice@corp.example")
	h.verify("alice@corp.example", testPassword)
	linked := h.creds(h.expect(h.google(f, "alice-sub", "alice@corp.example", hosted("corp.example")), 200, ""))
	if !strings.Contains(linked.Notice, "already had this email address") || !strings.Contains(linked.Notice, "Forgot password?") {
		t.Errorf("notice = %q", linked.Notice)
	}
	if body := h.lastMail("alice@corp.example", linkedSubject); !strings.Contains(body, "https://accounts.test/forgot-password") {
		t.Errorf("linked email = %q", body)
	}

	h.signup("own@gmail.com")
	replaced := h.googleSignedIn(f, "own-sub", "own@gmail.com")
	if !strings.Contains(replaced.Notice, "never verified it, so it was removed") {
		t.Errorf("notice = %q", replaced.Notice)
	}
	if h.lastMail("own@gmail.com", replacedSubject) == "" {
		t.Error("replacing an account sent no notice")
	}

	// Only the sign-in that did it says so.
	sent := len(h.mails())
	for _, c := range []credentials{
		h.googleSignedIn(f, "own-sub", "own@gmail.com"),
		h.googleSignedIn(f, "new-sub", "new@gmail.com"),
	} {
		if c.Notice != "" {
			t.Errorf("notice = %q", c.Notice)
		}
	}
	if n := len(h.mails()); n != sent {
		t.Errorf("%d more emails", n-sent)
	}
}

// Google checked a third-party address once, so an account made with it has not
// proved the address, and whoever holds it now is told.
func TestGoogleThirdPartyAddressIsNotVerified(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})
	const email = "alex@corp.example"
	former := h.googleSignedIn(f, "former-sub", email)
	if got := h.me(former.Token); got.EmailVerified || former.User.EmailVerified || !got.GoogleLinked {
		t.Errorf("me = %+v", got)
	}
	if body := h.lastMail(email, unprovenSubject); !strings.Contains(body, "https://accounts.test/forgot-password") {
		t.Errorf("notice email = %q", body)
	}
	// A verification link would ask for a password the account does not have.
	h.expect(h.send(call{method: "POST", path: "/api/v1/auth/verify-email/resend", token: former.Token}), 403,
		`This account has no password. "Forgot password?" sets one and verifies the address.`)
	h.expect(h.google(f, "other-sub", email, nil), 409, "")

	// Once Google runs the domain, its owner there gets the address.
	owner := h.creds(h.expect(h.google(f, "owner-sub", email, hosted("corp.example")), 200, ""))
	if owner.User.ID == former.User.ID || !owner.User.EmailVerified || owner.Notice == "" {
		t.Errorf("owner got %+v with notice %q", owner.User, owner.Notice)
	}
	h.expect(h.get("/me", former.Token), 401, "")
	h.expect(h.google(f, "former-sub", email, nil), 409, "")

	// A verified account is never replaced.
	h.expect(h.google(f, "third-sub", email, hosted("corp.example")), 409, "")

	// Without email the sign-up still works.
	quiet, g := newGoogleHarness(t, setup{noMailer: true})
	quiet.googleSignedIn(g, "former-sub", email)
}

func TestGoogleRunsGooglemailAddresses(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})
	kim := h.signup("kim@googlemail.com")
	h.verify("kim@googlemail.com", testPassword)
	if c := h.googleSignedIn(f, "kim-sub", "Kim@GoogleMail.com"); c.User.ID != kim.User.ID {
		t.Error("a verified googlemail.com account was not linked")
	}
	if c := h.googleSignedIn(f, "new-sub", "new@googlemail.com"); !c.User.EmailVerified {
		t.Error("a new googlemail.com account is not verified")
	}
	// Only the whole domain counts.
	h.signup("eve@notgooglemail.com")
	h.verify("eve@notgooglemail.com", testPassword)
	h.expect(h.google(f, "eve-sub", "eve@notgooglemail.com", nil), 409, "")
}
