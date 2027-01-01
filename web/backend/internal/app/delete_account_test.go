package app

import (
	"crypto/hmac"
	"crypto/sha256"
	"encoding/hex"
	"testing"
)

func (h *harness) deleteAccount(token string, body any) response {
	h.t.Helper()
	return h.send(call{method: "DELETE", path: "/api/v1/me", token: token, body: body})
}

func TestDeleteAccount(t *testing.T) {
	h := newHarness(t, setup{})
	first := h.signup("alice@example.com")
	second := h.creds(h.expect(h.login("alice@example.com", testPassword), 200, ""))
	other := h.signup("bob@example.com")

	h.expect(h.deleteAccount("", map[string]string{"password": testPassword}), 401, "Authorization header required")
	h.expect(h.deleteAccount(first.Token, nil), 400, "Password is required")
	h.expect(h.deleteAccount(first.Token, map[string]string{"password": "wrong password"}), 403, "Incorrect password")
	h.expect(h.deleteAccount(first.Token, map[string]string{"provider": "google", "id_token": "x"}), 503, "")
	h.expect(h.get("/me", first.Token), 200, "")

	h.expect(h.deleteAccount(first.Token, map[string]string{"password": testPassword}), 200, "Account deleted")

	// Every session stops working at once.
	for _, c := range []credentials{first, second} {
		h.expect(h.get("/me", c.Token), 401, "")
		h.expect(h.refresh(c.RefreshToken), 401, "")
	}
	h.expect(h.login("alice@example.com", testPassword), 401, "Invalid email or password")

	h.mails() // let queued mail finish before counting
	for _, table := range []string{"auth_users", "auth_sessions", "auth_refresh_tokens"} {
		if n := h.count(`SELECT count(*) FROM ` + table); n != 1 {
			t.Errorf("%s has %d rows, want only bob's", table, n)
		}
	}
	if n := h.count(`SELECT count(*) FROM auth_email_tokens WHERE user_id <> $1`, other.User.ID); n != 0 {
		t.Errorf("%d email tokens outlived the account", n)
	}
	h.expect(h.get("/me", other.Token), 200, "")
	h.signup("alice@example.com") // the address is free again
}

// rateKeyFor is the key of a rate-limit counter on a server with testKey.
func rateKeyFor(t *testing.T, bucket, subject string) []byte {
	t.Helper()
	secret, err := hex.DecodeString(testKey)
	if err != nil {
		t.Fatal(err)
	}
	sum := func(key []byte, data string) []byte {
		mac := hmac.New(sha256.New, key)
		mac.Write([]byte(data))
		return mac.Sum(nil)
	}
	return sum(sum(secret, "tunnelwand rate limit keys"), bucket+"\x00"+subject)
}

// What is counted against an email address must not outlive the account more
// than it has to, nor be checkable from the database alone.
func TestDeleteAccountCounters(t *testing.T) {
	h := newHarness(t, setup{})
	c := h.signup("alice@example.com")
	h.expect(h.login("alice@example.com", "wrong password"), 401, "")
	h.expect(h.deleteAccount(c.Token, map[string]string{"password": "wrong password"}), 403, "")

	counted := func(bucket string) bool {
		t.Helper()
		return h.count(`SELECT count(*) FROM auth_rate_limits WHERE key = $1`, rateKeyFor(t, bucket, "alice@example.com")) == 1
	}
	for _, bucket := range []string{"signup:email", "login:email", "delete:email"} {
		if !counted(bucket) {
			t.Fatalf("no %s counter: the test no longer computes the key as the server does", bucket)
		}
		plain := sha256.Sum256([]byte(bucket + "\x00alice@example.com"))
		if h.count(`SELECT count(*) FROM auth_rate_limits WHERE key = $1`, plain[:]) != 0 {
			t.Errorf("%s counter is keyed by a hash anyone can compute", bucket)
		}
	}

	h.expect(h.deleteAccount(c.Token, map[string]string{"password": testPassword}), 200, "Account deleted")
	for _, bucket := range []string{"login:email", "delete:email"} {
		if counted(bucket) {
			t.Errorf("%s counter outlived the account", bucket)
		}
	}
	// Kept, or deleting and signing up again would reset the cap on mail.
	if !counted("signup:email") {
		t.Error("deleting the account reset the sign-up counter")
	}
}
