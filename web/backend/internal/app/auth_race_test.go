package app

// These tests hold a row lock to pin a request between checking something and
// acting on it, change that something underneath it, and let it continue.

import (
	"testing"
	"time"
)

// whileLocked runs change in a transaction, starts request, waits until the
// request is blocked on the transaction's lock, then commits.
func (h *harness) whileLocked(change string, request func() response) response {
	h.t.Helper()
	tx, err := h.db.Begin()
	if err != nil {
		h.t.Fatal(err)
	}
	defer tx.Rollback() //nolint:errcheck // no-op after Commit
	if _, err := tx.Exec(change); err != nil {
		h.t.Fatal(err)
	}
	var pid int
	if err := tx.QueryRow(`SELECT pg_backend_pid()`).Scan(&pid); err != nil {
		h.t.Fatal(err)
	}

	done := make(chan response, 1)
	go func() { done <- request() }()

	deadline := time.Now().Add(5 * time.Second)
	for h.count(`SELECT count(*) FROM pg_stat_activity WHERE $1 = ANY (pg_blocking_pids(pid))`, pid) == 0 {
		select {
		case r := <-done:
			h.t.Fatalf("request did not wait for the lock: %d %s", r.status, r.raw)
		default:
		}
		if time.Now().After(deadline) {
			h.t.Fatal("request never blocked")
		}
		time.Sleep(5 * time.Millisecond)
	}
	if err := tx.Commit(); err != nil {
		h.t.Fatal(err)
	}
	return <-done
}

func TestPasswordChangedDuringLogin(t *testing.T) {
	h := newHarness(t, setup{})
	h.signup("alice@example.com")

	r := h.whileLocked(`UPDATE auth_users SET password_hash = 'changed'`, func() response {
		return h.login("alice@example.com", testPassword)
	})
	h.expect(r, 401, "Invalid email or password")
	if n := h.count(`SELECT count(*) FROM auth_sessions`); n != 1 {
		t.Errorf("sessions = %d, the old password opened one", n)
	}
}

func TestPasswordChangedDuringAccountDeletion(t *testing.T) {
	h := newHarness(t, setup{})
	c := h.signup("alice@example.com")
	h.mails() // the queued verification job locks the user row too

	r := h.whileLocked(`UPDATE auth_users SET password_hash = 'changed'`, func() response {
		return h.deleteAccount(c.Token, map[string]string{"password": testPassword})
	})
	h.expect(r, 403, "Incorrect password")
	if n := h.count(`SELECT count(*) FROM auth_users`); n != 1 {
		t.Errorf("users = %d, want the account kept", n)
	}
}

func TestSessionRevokedDuringRefresh(t *testing.T) {
	h := newHarness(t, setup{})
	c := h.signup("alice@example.com")

	r := h.whileLocked(`UPDATE auth_sessions SET revoked_at = now()`, func() response {
		return h.refresh(c.RefreshToken)
	})
	h.expect(r, 401, "Invalid or expired refresh token")
	if n := h.count(`SELECT count(*) FROM auth_refresh_tokens`); n != 1 {
		t.Errorf("refresh tokens = %d, a revoked session got a new one", n)
	}
}
