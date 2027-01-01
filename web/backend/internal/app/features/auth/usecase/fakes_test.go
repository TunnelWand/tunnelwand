package usecase_test

import (
	"context"
	"errors"
	"sync"
	"testing"
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
	"tunnelwand-backend/internal/app/features/auth/usecase"
)

// These fakes hold just enough state to show which decisions the use cases
// take. Embedding the interface makes any method a test did not expect panic.
// The SQL behind them is covered by the integration tests in internal/app.

var now = time.Date(2030, 1, 2, 3, 4, 5, 0, time.UTC)

// errBoom is the failure the fakes inject.
var errBoom = errors.New("boom")

// script records the storage calls a request makes and can fail any one of
// them. Calls made by background mail jobs are told apart by their context,
// which alone has a deadline, and are not recorded.
type script struct {
	mu      sync.Mutex
	calls   []string
	failAt  int    // index into calls, -1 for none
	failJob string // name of a call to fail in a background job
}

func (s *script) step(ctx context.Context, name string) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	if _, job := ctx.Deadline(); job {
		if name == s.failJob {
			return errBoom
		}
		return nil
	}
	s.calls = append(s.calls, name)
	if len(s.calls)-1 == s.failAt {
		return errBoom
	}
	return nil
}

type fakeRepo struct {
	*script
	accounts map[string]domain.Account // by email
	// byID and bySubject are what the other lookups find.
	byID      domain.Account
	bySubject *domain.Account
	hits      map[string]int
	tx        *fakeTx
}

func (r *fakeRepo) InTx(ctx context.Context, fn func(usecase.Tx) error) error {
	if err := r.step(ctx, "begin"); err != nil {
		return err
	}
	err := fn(r.tx)
	if err == nil {
		err = r.step(ctx, "commit")
	}
	if _, job := ctx.Deadline(); !job {
		r.tx.committed = err == nil
	}
	return err
}

func (r *fakeRepo) UserByEmail(ctx context.Context, email string) (domain.Account, bool, error) {
	u, ok := r.accounts[email]
	return u, ok, r.step(ctx, "UserByEmail")
}

func (r *fakeRepo) UserByID(ctx context.Context, id string) (domain.Account, bool, error) {
	u := r.byID
	u.ID = id
	return u, true, r.step(ctx, "UserByID")
}

func (r *fakeRepo) UserByGoogleSubject(ctx context.Context, _ string) (domain.Account, bool, error) {
	if r.bySubject == nil {
		return domain.Account{}, false, r.step(ctx, "UserByGoogleSubject")
	}
	return *r.bySubject, true, r.step(ctx, "UserByGoogleSubject")
}

func (r *fakeRepo) ActiveSession(ctx context.Context, sessionID, userID string, _ time.Time) (domain.Principal, bool, error) {
	return domain.Principal{SessionID: sessionID, UserID: userID}, true, r.step(ctx, "ActiveSession")
}

func (r *fakeRepo) Sessions(ctx context.Context, _ string, _ time.Time) ([]domain.Session, error) {
	return nil, r.step(ctx, "Sessions")
}

func (r *fakeRepo) RevokeSession(ctx context.Context, _, _ string, _ time.Time) (bool, error) {
	return true, r.step(ctx, "RevokeSession")
}

func (r *fakeRepo) RevokeByRefreshToken(ctx context.Context, _ []byte, _ time.Time) error {
	return r.step(ctx, "RevokeByRefreshToken")
}

func (r *fakeRepo) EmailTokenOwner(ctx context.Context, _ domain.TokenPurpose, _ []byte, _ time.Time) (string, error) {
	return "user", r.step(ctx, "EmailTokenOwner")
}

func (r *fakeRepo) InsertNonce(ctx context.Context, _ []byte, _ time.Time) error {
	return r.step(ctx, "InsertNonce")
}

func (r *fakeRepo) ConsumeNonce(ctx context.Context, _ []byte, _ time.Time) (bool, error) {
	return true, r.step(ctx, "ConsumeNonce")
}

func (r *fakeRepo) Hit(ctx context.Context, key []byte, _ time.Duration, now time.Time) (int, time.Time, error) {
	if err := r.step(ctx, "Hit"); err != nil {
		return 0, time.Time{}, err
	}
	r.mu.Lock()
	defer r.mu.Unlock()
	r.hits[string(key)]++
	return r.hits[string(key)], now, nil
}

func (r *fakeRepo) ClearHits(ctx context.Context, _ []byte) error { return r.step(ctx, "ClearHits") }

func (r *fakeRepo) Purge(context.Context, time.Time, time.Duration) error { return nil }

// fakeTx also records the changes made in the transaction, in order.
type fakeTx struct {
	*script
	ops       []string
	committed bool

	tokenUsed bool
	issued    int
	oldest    time.Time
	// linkErr is returned by LinkVerifiedGoogle once.
	linkErr error
}

func (t *fakeTx) do(ctx context.Context, name, op string) error {
	if _, job := ctx.Deadline(); !job && op != "" {
		t.ops = append(t.ops, op)
	}
	return t.step(ctx, name)
}

func (t *fakeTx) UserByID(ctx context.Context, id string) (domain.Account, bool, error) {
	return domain.Account{ID: id}, true, t.do(ctx, "UserByID", "")
}

func (t *fakeTx) InsertUser(ctx context.Context, _ domain.Account, _ time.Time) error {
	return t.do(ctx, "InsertUser", "insert user")
}

func (t *fakeTx) LockUser(ctx context.Context, _ string) error { return t.do(ctx, "LockUser", "") }

func (t *fakeTx) PasswordUnchanged(ctx context.Context, _, _ string, _ usecase.Lock) (bool, error) {
	return true, t.do(ctx, "PasswordUnchanged", "")
}

func (t *fakeTx) GoogleSubjectUnchanged(ctx context.Context, _, _ string, _ usecase.Lock) (bool, error) {
	return true, t.do(ctx, "GoogleSubjectUnchanged", "")
}

func (t *fakeTx) LockGoogleLinked(ctx context.Context, _ string) (bool, bool, error) {
	return false, true, t.do(ctx, "LockGoogleLinked", "")
}

func (t *fakeTx) LinkVerifiedGoogle(ctx context.Context, _, _ string, _ time.Time) (bool, error) {
	if err := t.linkErr; err != nil {
		t.linkErr = nil
		return false, err
	}
	return true, t.do(ctx, "LinkVerifiedGoogle", "link google")
}

func (t *fakeTx) LinkGoogle(ctx context.Context, _, _ string, _ time.Time) (bool, error) {
	return true, t.do(ctx, "LinkGoogle", "link google")
}

func (t *fakeTx) MarkEmailVerified(ctx context.Context, _ string, _ time.Time) error {
	return t.do(ctx, "MarkEmailVerified", "mark verified")
}

func (t *fakeTx) ResetPassword(ctx context.Context, _, _ string, _ time.Time) (string, bool, error) {
	return "a@example.com", true, t.do(ctx, "ResetPassword", "set password")
}

func (t *fakeTx) DeleteUnverifiedUser(ctx context.Context, _ string) (bool, error) {
	return true, t.do(ctx, "DeleteUnverifiedUser", "delete unverified user")
}

func (t *fakeTx) DeleteUser(ctx context.Context, _ string) error {
	return t.do(ctx, "DeleteUser", "delete user")
}

func (t *fakeTx) InsertSession(ctx context.Context, _, _, _ string, _ []byte, _, _ time.Time) (string, error) {
	return "session", t.do(ctx, "InsertSession", "insert session")
}

func (t *fakeTx) RefreshTokenSession(ctx context.Context, _ []byte) (string, bool, error) {
	return "session", true, t.do(ctx, "RefreshTokenSession", "")
}

func (t *fakeTx) LockSession(ctx context.Context, _ string, _ time.Time) (string, string, bool, error) {
	return "user", "web", true, t.do(ctx, "LockSession", "lock session")
}

func (t *fakeTx) UseRefreshToken(ctx context.Context, _ []byte, _ time.Time) (bool, error) {
	return !t.tokenUsed, t.do(ctx, "UseRefreshToken", "use token")
}

func (t *fakeTx) RefreshTokensSince(ctx context.Context, _ string, _ time.Time) (int, time.Time, error) {
	return t.issued, t.oldest, t.do(ctx, "RefreshTokensSince", "")
}

func (t *fakeTx) InsertRefreshToken(ctx context.Context, _ string, _ []byte, _ time.Time) error {
	return t.do(ctx, "InsertRefreshToken", "insert token")
}

func (t *fakeTx) RenewSession(ctx context.Context, _, _ string, _, _ time.Time) error {
	return t.do(ctx, "RenewSession", "renew session")
}

func (t *fakeTx) RevokeSessionByID(ctx context.Context, _ string, _ time.Time) error {
	return t.do(ctx, "RevokeSessionByID", "revoke session")
}

func (t *fakeTx) RevokeUserSessions(ctx context.Context, _ string, _ time.Time) error {
	return t.do(ctx, "RevokeUserSessions", "revoke sessions")
}

func (t *fakeTx) InsertEmailToken(ctx context.Context, _ string, _ domain.TokenPurpose, _ []byte, _, _ time.Time) error {
	return t.do(ctx, "InsertEmailToken", "")
}

func (t *fakeTx) ConsumeEmailToken(ctx context.Context, _ domain.TokenPurpose, _ []byte, _ time.Time) (bool, error) {
	return true, t.do(ctx, "ConsumeEmailToken", "consume token")
}

func (t *fakeTx) DeleteEmailTokens(ctx context.Context, _ string, _ domain.TokenPurpose) error {
	return t.do(ctx, "DeleteEmailTokens", "")
}

func (t *fakeTx) DeleteOtherEmailTokens(ctx context.Context, _ string, _ []byte) error {
	return t.do(ctx, "DeleteOtherEmailTokens", "")
}

func (t *fakeTx) DeleteRateLimit(ctx context.Context, _ []byte) error {
	return t.do(ctx, "DeleteRateLimit", "")
}

type fakeMailer struct {
	mu   sync.Mutex
	sent []usecase.Message
	err  error
}

func (m *fakeMailer) Send(_ context.Context, msg usecase.Message) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	m.sent = append(m.sent, msg)
	return m.err
}

type fakeHasher struct {
	verified []string
	match    bool
	err      error
}

func (h *fakeHasher) Hash(string) (string, error) { return "hashed", h.err }

func (h *fakeHasher) Dummy() string { return "dummy" }

func (h *fakeHasher) Verify(encoded, _ string) bool {
	h.verified = append(h.verified, encoded)
	return h.match
}

type fakeTokens struct{ usecase.TokenIssuer }

func (fakeTokens) Parse(string) (domain.AccessClaims, error) {
	return domain.AccessClaims{UserID: "user", SessionID: "session"}, nil
}

func (fakeTokens) Issue(string, string, string, string) string { return "access" }
func (fakeTokens) TTL() time.Duration                          { return time.Minute }

type fakeGoogle struct {
	identity domain.GoogleIdentity
	err      error
}

func (fakeGoogle) ClientID(string) string { return "client" }

func (g fakeGoogle) Identify(context.Context, domain.GoogleProof) (domain.GoogleIdentity, error) {
	return g.identity, g.err
}

type fixture struct {
	repo    *fakeRepo
	tx      *fakeTx
	hasher  *fakeHasher
	mailer  *fakeMailer
	service *usecase.Service
}

// newFixture builds a Service on the fakes, with the default limits unless
// change alters them.
func newFixture(t *testing.T, google usecase.GoogleVerifier, change func(*domain.Limits)) *fixture {
	t.Helper()
	calls := &script{failAt: -1}
	tx := &fakeTx{script: calls}
	f := &fixture{
		repo:   &fakeRepo{script: calls, accounts: map[string]domain.Account{}, hits: map[string]int{}, tx: tx},
		tx:     tx,
		hasher: &fakeHasher{},
		mailer: &fakeMailer{},
	}
	limits := domain.DefaultLimits()
	if change != nil {
		change(&limits)
	}
	f.service = usecase.New(usecase.Options{
		Repo: f.repo, Hasher: f.hasher, Mailer: f.mailer, Tokens: fakeTokens{}, Google: google,
		Key: make([]byte, 32), RefreshTTL: time.Hour, Limits: limits,
		Now: func() time.Time { return now },
	})
	t.Cleanup(func() { f.service.Close(context.Background()) })
	return f
}
