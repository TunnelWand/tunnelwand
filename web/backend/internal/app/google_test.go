package app

// Google sign-in against a fake Google: a key server and a token endpoint on
// loopback, and ID tokens signed with keys made for the test. Nothing here
// talks to Google.

import (
	"crypto/hmac"
	"crypto/rand"
	"crypto/rsa"
	"crypto/sha256"
	"crypto/x509"
	"encoding/base64"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"regexp"
	"strings"
	"sync"
	"testing"
	"time"

	jose "github.com/go-jose/go-jose/v4"

	"tunnelwand-backend/internal/app/features/auth/adapter/httpapi"
	"tunnelwand-backend/internal/app/features/auth/domain"
	"tunnelwand-backend/internal/config"
)

const (
	webClient     = "web-client.apps.googleusercontent.com"
	desktopClient = "desktop-client.apps.googleusercontent.com"
	desktopSecret = "test-desktop-secret"
	redirectURI   = "http://127.0.0.1:50123/callback"
	codeVerifier  = "test-code-verifier-0123456789-abcdefghijklmnop"
)

type issuedCode struct {
	idToken   string
	challenge string
	redirect  string
}

type fakeGoogle struct {
	t      *testing.T
	server *httptest.Server

	mu   sync.Mutex
	key  *rsa.PrivateKey
	kid  string
	code map[string]issuedCode
	// certsStatus and tokenStatus, when set, make an endpoint fail.
	certsStatus int
	tokenStatus int
	tokenError  string
	now         func() time.Time
}

func newKey(t *testing.T) *rsa.PrivateKey {
	t.Helper()
	k, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatal(err)
	}
	return k
}

func newFakeGoogle(t *testing.T) *fakeGoogle {
	t.Helper()
	f := &fakeGoogle{t: t, key: newKey(t), kid: "key-1", code: map[string]issuedCode{}, now: time.Now}
	mux := http.NewServeMux()
	mux.HandleFunc("GET /certs", func(w http.ResponseWriter, _ *http.Request) {
		f.mu.Lock()
		defer f.mu.Unlock()
		if f.certsStatus != 0 {
			w.WriteHeader(f.certsStatus)
			return
		}
		w.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(w).Encode(jose.JSONWebKeySet{Keys: []jose.JSONWebKey{
			{Key: f.key.Public(), KeyID: f.kid, Algorithm: "RS256", Use: "sig"},
		}})
	})
	mux.HandleFunc("POST /token", func(w http.ResponseWriter, r *http.Request) {
		f.mu.Lock()
		defer f.mu.Unlock()
		w.Header().Set("Content-Type", "application/json")
		refuse := func(status int, code string) {
			w.WriteHeader(status)
			_ = json.NewEncoder(w).Encode(map[string]string{"error": code})
		}
		if f.tokenStatus != 0 {
			refuse(f.tokenStatus, f.tokenError)
			return
		}
		if r.PostFormValue("client_id") != desktopClient || r.PostFormValue("client_secret") != desktopSecret {
			refuse(401, "invalid_client")
			return
		}
		c, ok := f.code[r.PostFormValue("code")]
		sum := sha256.Sum256([]byte(r.PostFormValue("code_verifier")))
		if !ok || r.PostFormValue("grant_type") != "authorization_code" ||
			r.PostFormValue("redirect_uri") != c.redirect ||
			base64.RawURLEncoding.EncodeToString(sum[:]) != c.challenge {
			refuse(400, "invalid_grant")
			return
		}
		delete(f.code, r.PostFormValue("code"))
		_ = json.NewEncoder(w).Encode(map[string]string{"id_token": c.idToken, "access_token": "unused"})
	})
	f.server = httptest.NewServer(mux)
	t.Cleanup(f.server.Close)
	return f
}

// claims are those of a good ID token for person, made for audience.
func (f *fakeGoogle) claims(audience, subject, email, nonce string) map[string]any {
	return map[string]any{
		"iss": "https://accounts.google.com", "aud": audience, "sub": subject,
		"email": email, "email_verified": true, "nonce": nonce,
		"iat": f.now().Unix(), "exp": f.now().Add(time.Hour).Unix(),
	}
}

func signRS256(t *testing.T, key *rsa.PrivateKey, kid string, claims map[string]any) string {
	t.Helper()
	signer, err := jose.NewSigner(jose.SigningKey{
		Algorithm: jose.RS256, Key: jose.JSONWebKey{Key: key, KeyID: kid},
	}, nil)
	if err != nil {
		t.Fatal(err)
	}
	payload, err := json.Marshal(claims)
	if err != nil {
		t.Fatal(err)
	}
	signed, err := signer.Sign(payload)
	if err != nil {
		t.Fatal(err)
	}
	token, err := signed.CompactSerialize()
	if err != nil {
		t.Fatal(err)
	}
	return token
}

func (f *fakeGoogle) sign(claims map[string]any) string {
	f.mu.Lock()
	defer f.mu.Unlock()
	return signRS256(f.t, f.key, f.kid, claims)
}

// authorize does what the consent screen would: it hands out a code for the
// PKCE challenge of codeVerifier.
func (f *fakeGoogle) authorize(code string, claims map[string]any) {
	token := f.sign(claims)
	sum := sha256.Sum256([]byte(codeVerifier))
	f.mu.Lock()
	defer f.mu.Unlock()
	f.code[code] = issuedCode{
		idToken: token, redirect: redirectURI, challenge: base64.RawURLEncoding.EncodeToString(sum[:]),
	}
}

func (f *fakeGoogle) set(change func()) {
	f.mu.Lock()
	defer f.mu.Unlock()
	change()
}

func bothClients() config.GoogleConfig {
	return config.GoogleConfig{WebClientID: webClient, DesktopClientID: desktopClient, DesktopClientSecret: desktopSecret}
}

func newGoogleHarness(t *testing.T, s setup) (*harness, *fakeGoogle) {
	t.Helper()
	f := newFakeGoogle(t)
	s.google = f
	if s.googleConfig == nil {
		c := bothClients()
		s.googleConfig = &c
	}
	h := newHarness(t, s)
	f.now = h.clock.Now
	return h, f
}

func (h *harness) nonce(platform string) string {
	h.t.Helper()
	r := h.expect(h.post("/auth/social/google/nonce", map[string]string{"platform": platform}), 200, "")
	var c httpapi.GoogleChallenge
	if err := json.Unmarshal(r.Data, &c); err != nil || c.Nonce == "" {
		h.t.Fatalf("no nonce in %s", r.raw)
	}
	return c.Nonce
}

// idTokenBody is what the Android app sends. change edits the claims.
func idTokenBody(h *harness, f *fakeGoogle, subject, email string, change func(map[string]any)) map[string]string {
	h.t.Helper()
	nonce := h.nonce("android")
	claims := f.claims(webClient, subject, email, nonce)
	if change != nil {
		change(claims)
	}
	return map[string]string{"id_token": f.sign(claims), "nonce": nonce, "platform": "android"}
}

func (h *harness) google(f *fakeGoogle, subject, email string, change func(map[string]any)) response {
	h.t.Helper()
	return h.post("/auth/social/google", idTokenBody(h, f, subject, email, change))
}

func (h *harness) googleSignedIn(f *fakeGoogle, subject, email string) credentials {
	h.t.Helper()
	return h.creds(h.expect(h.google(f, subject, email, nil), 200, "Login successful"))
}

func hosted(domain string) func(map[string]any) {
	return func(c map[string]any) { c["hd"] = domain }
}

type account struct {
	UserID        string `json:"user_id"`
	Email         string `json:"email"`
	Username      string `json:"username"`
	EmailVerified bool   `json:"email_verified"`
	Platform      string `json:"platform"`
	HasPassword   bool   `json:"has_password"`
	GoogleLinked  bool   `json:"google_linked"`
}

func (h *harness) me(token string) account {
	h.t.Helper()
	r := h.expect(h.get("/me", token), 200, "")
	var a account
	if err := json.Unmarshal(r.Data, &a); err != nil {
		h.t.Fatal(err)
	}
	return a
}

// verify marks the account's address as proved, as the owner would.
func (h *harness) verify(email, password string) {
	h.t.Helper()
	token := h.mailedToken(email, "verify-email")
	h.expect(h.post("/auth/verify-email", map[string]string{"token": token, "password": password}), 200, "")
}

func TestGoogleUnconfigured(t *testing.T) {
	h := newHarness(t, setup{})
	const message = "Google sign-in is not configured on this server"
	signedIn := h.signup("alice@example.com")
	for _, r := range []response{
		h.post("/auth/social/google/nonce", map[string]string{"platform": "android"}),
		h.post("/auth/social/google/nonce", nil),
		h.post("/auth/social/google", map[string]string{"id_token": "x", "nonce": "y"}),
		h.post("/auth/social/google", map[string]string{"code": "x", "nonce": "y"}),
		h.post("/auth/social/google", map[string]string{}),
		h.deleteAccount(signedIn.Token, map[string]string{"provider": "google", "id_token": "x", "nonce": "y"}),
	} {
		h.expect(r, 503, message)
	}
	if n := h.count(`SELECT count(*) FROM auth_google_nonces`); n != 0 {
		t.Errorf("%d nonces issued by a server without Google", n)
	}
	h.expect(h.get("/me", signedIn.Token), 200, "")
}

func TestGoogleEachPlatformNeedsItsClient(t *testing.T) {
	for name, tc := range map[string]struct {
		clients      config.GoogleConfig
		works, fails string
		clientID     string
	}{
		"web only":     {config.GoogleConfig{WebClientID: webClient}, "android", "desktop", webClient},
		"desktop only": {config.GoogleConfig{DesktopClientID: desktopClient, DesktopClientSecret: desktopSecret}, "desktop", "android", desktopClient},
	} {
		t.Run(name, func(t *testing.T) {
			h, _ := newGoogleHarness(t, setup{googleConfig: &tc.clients})
			r := h.expect(h.post("/auth/social/google/nonce", map[string]string{"platform": tc.works}), 200, "")
			var c httpapi.GoogleChallenge
			if err := json.Unmarshal(r.Data, &c); err != nil || c.ClientID != tc.clientID || c.ExpiresIn != 600 {
				t.Errorf("challenge = %s", r.raw)
			}
			if strings.Contains(r.raw, desktopSecret) {
				t.Error("the client secret was sent to a client")
			}
			h.expect(h.post("/auth/social/google/nonce", map[string]string{"platform": tc.fails}), 503, "")
		})
	}
}

func TestGoogleOtherProvidersAreRefused(t *testing.T) {
	h, _ := newGoogleHarness(t, setup{})
	c := h.signup("alice@example.com")
	for _, r := range []response{
		h.post("/auth/social/github", map[string]string{"token": "x"}),
		h.post("/auth/social/apple", map[string]string{"token": "x"}),
		h.post("/auth/social/facebook", map[string]string{"token": "x"}),
		h.get("/auth/oauth/config", ""),
		h.deleteAccount(c.Token, map[string]string{"provider": "github"}),
	} {
		h.expect(r, 501, "Only Google sign-in is supported.")
		if r.errorCode() != "NOT_SUPPORTED" {
			t.Errorf("envelope = %s", r.raw)
		}
	}
}

func TestGoogleNewAccount(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})
	first := h.googleSignedIn(f, "sub-1", "New.Person+x@Gmail.com")
	got := h.me(first.Token)
	if got.Email != "new.person+x@gmail.com" || !got.EmailVerified || got.HasPassword || !got.GoogleLinked || got.Platform != "android" {
		t.Errorf("me = %+v", got)
	}
	if !regexp.MustCompile(`^[A-Za-z0-9_]{3,32}$`).MatchString(got.Username) {
		t.Errorf("username %q is not one sign-up would accept", got.Username)
	}

	// The subject identifies the person, whatever the address says by now.
	again := h.googleSignedIn(f, "sub-1", "renamed@gmail.com")
	if again.User.ID != first.User.ID || again.User.Email != "new.person+x@gmail.com" {
		t.Errorf("second sign-in got %+v", again.User)
	}
	other := h.googleSignedIn(f, "sub-2", "other@gmail.com")
	if other.User.ID == first.User.ID {
		t.Error("two subjects share an account")
	}

	// The session is like any other.
	refreshed := h.creds(h.expect(h.refresh(first.RefreshToken), 200, ""))
	h.expect(h.get("/me", refreshed.Token), 200, "")
	h.expect(h.refresh(first.RefreshToken), 401, "") // reuse revokes
	h.expect(h.get("/me", refreshed.Token), 401, "")

	// No password gets into an account that has none.
	for _, password := range []string{testPassword, "password"} {
		h.expect(h.login("new.person+x@gmail.com", password), 401, "Invalid email or password")
	}
	h.expect(h.post("/auth/signup", map[string]string{
		"email": "new.person+x@gmail.com", "username": "someone", "password": testPassword,
	}), 409, "Email is already registered")
	if n := len(h.mails()); n != 0 {
		t.Errorf("%d emails sent for Google sign-ins", n)
	}
}

func TestGoogleLongOrOddAddressGetsAUsername(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})
	for i, email := range []string{strings.Repeat("a", 60) + "@gmail.com", "+++@gmail.com"} {
		c := h.googleSignedIn(f, strings.Repeat("s", i+1), email)
		if !regexp.MustCompile(`^[A-Za-z0-9_]{3,32}$`).MatchString(c.User.Username) {
			t.Errorf("%s: username %q", email, c.User.Username)
		}
	}
}

func TestGoogleDesktopCodeFlow(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})
	body := func(code, nonce string) map[string]string {
		return map[string]string{
			"code": code, "code_verifier": codeVerifier, "redirect_uri": redirectURI,
			"nonce": nonce, "platform": "desktop",
		}
	}
	nonce := h.nonce("desktop")
	f.authorize("code-1", f.claims(desktopClient, "sub-1", "dev@gmail.com", nonce))
	c := h.creds(h.expect(h.post("/auth/social/google", body("code-1", nonce)), 200, "Login successful"))
	if got := h.me(c.Token); got.Platform != "desktop" || got.Email != "dev@gmail.com" {
		t.Errorf("me = %+v", got)
	}
	// Neither the code nor the nonce works twice.
	h.expect(h.post("/auth/social/google", body("code-1", nonce)), 401, "Google sign-in failed. Try again.")
	f.authorize("code-2", f.claims(desktopClient, "sub-1", "dev@gmail.com", nonce))
	h.expect(h.post("/auth/social/google", body("code-2", nonce)), 401, "")

	for name, tc := range map[string]struct {
		audience string
		change   func(map[string]string)
		status   int
	}{
		"wrong verifier":       {desktopClient, func(b map[string]string) { b["code_verifier"] = strings.Repeat("z", 43) }, 401},
		"no verifier":          {desktopClient, func(b map[string]string) { delete(b, "code_verifier") }, 400},
		"short verifier":       {desktopClient, func(b map[string]string) { b["code_verifier"] = "short" }, 400},
		"other port":           {desktopClient, func(b map[string]string) { b["redirect_uri"] = "http://127.0.0.1:1/callback" }, 401},
		"remote redirect":      {desktopClient, func(b map[string]string) { b["redirect_uri"] = "https://evil.example/callback" }, 400},
		"userinfo redirect":    {desktopClient, func(b map[string]string) { b["redirect_uri"] = "http://127.0.0.1:80@evil.example/callback" }, 400},
		"redirect with query":  {desktopClient, func(b map[string]string) { b["redirect_uri"] = redirectURI + "?x=1" }, 400},
		"another nonce":        {desktopClient, func(b map[string]string) { b["nonce"] = h.nonce("desktop") }, 401},
		"no nonce":             {desktopClient, func(b map[string]string) { delete(b, "nonce") }, 401},
		"token for web client": {webClient, func(map[string]string) {}, 401},
		"code and id_token":    {desktopClient, func(b map[string]string) { b["id_token"] = "x" }, 400},
	} {
		t.Run(name, func(t *testing.T) {
			h.t = t
			n := h.nonce("desktop")
			f.authorize(name, f.claims(tc.audience, "sub-9", "nine@gmail.com", n))
			b := body(name, n)
			tc.change(b)
			h.expect(h.post("/auth/social/google", b), tc.status, "")
		})
	}
	h.t = t
	if n := h.count(`SELECT count(*) FROM auth_users`); n != 1 {
		t.Errorf("%d users, want 1", n)
	}
}

func TestGoogleRejectsBadIDTokens(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})
	stranger := newKey(t)
	b64 := base64.RawURLEncoding.EncodeToString
	unsigned := func(alg string, claims map[string]any) string {
		header, _ := json.Marshal(map[string]string{"alg": alg, "kid": f.kid, "typ": "JWT"})
		payload, _ := json.Marshal(claims)
		return b64(header) + "." + b64(payload) + "."
	}
	set := func(key string, value any) func(map[string]any) {
		return func(c map[string]any) { c[key] = value }
	}
	drop := func(key string) func(map[string]any) {
		return func(c map[string]any) { delete(c, key) }
	}

	for name, change := range map[string]func(map[string]any){
		"wrong issuer":        set("iss", "https://accounts.evil.example"),
		"issuer with suffix":  set("iss", "https://accounts.google.com.evil.example"),
		"no issuer":           drop("iss"),
		"wrong audience":      set("aud", "someone-else.apps.googleusercontent.com"),
		"desktop audience":    set("aud", desktopClient),
		"extra audience":      set("aud", []string{webClient, "someone-else"}),
		"no audience":         drop("aud"),
		"expired":             set("exp", time.Now().Add(-time.Minute).Unix()),
		"no expiry":           drop("exp"),
		"not valid yet":       set("nbf", time.Now().Add(time.Hour).Unix()),
		"no subject":          drop("sub"),
		"no email":            drop("email"),
		"email not an email":  set("email", "nobody"),
		"no nonce claim":      drop("nonce"),
		"nonce of its own":    set("nonce", "made-up"),
		"verified as string":  set("email_verified", "true"),
		"huge subject":        set("sub", strings.Repeat("s", 256)),
		"email with new line": set("email", "a@gmail.com\r\nBcc: b@gmail.com"),
	} {
		t.Run(name, func(t *testing.T) {
			h.t = t
			h.expect(h.google(f, "sub-1", "a@gmail.com", change), 401, "Google sign-in failed. Try again.")
		})
	}

	for name, forge := range map[string]func(map[string]any) string{
		"signed by another key, same kid": func(c map[string]any) string { return signRS256(t, stranger, f.kid, c) },
		"signed by an unknown key":        func(c map[string]any) string { return signRS256(t, stranger, "key-x", c) },
		"alg none":                        func(c map[string]any) string { return unsigned("none", c) },
		"signature stripped":              func(c map[string]any) string { return unsigned("RS256", c) },
		"HS256 keyed with the public key": func(c map[string]any) string {
			public, err := x509.MarshalPKIXPublicKey(f.key.Public())
			if err != nil {
				t.Fatal(err)
			}
			body := strings.TrimSuffix(unsigned("HS256", c), ".")
			mac := hmac.New(sha256.New, public)
			mac.Write([]byte(body))
			return body + "." + b64(mac.Sum(nil))
		},
		"payload altered": func(c map[string]any) string {
			parts := strings.Split(f.sign(c), ".")
			c["sub"] = "somebody-else"
			payload, _ := json.Marshal(c)
			return parts[0] + "." + b64(payload) + "." + parts[2]
		},
		"not a token": func(map[string]any) string { return "not-a-token" },
	} {
		t.Run(name, func(t *testing.T) {
			h.t = t
			nonce := h.nonce("android")
			token := forge(f.claims(webClient, "sub-1", "a@gmail.com", nonce))
			h.expect(h.post("/auth/social/google", map[string]string{"id_token": token, "nonce": nonce}), 401, "")
		})
	}
	h.t = t

	for _, change := range []func(map[string]any){set("email_verified", false), drop("email_verified")} {
		h.expect(h.google(f, "sub-1", "a@gmail.com", change), 403, "Your Google account's email address is not verified")
	}
	if n := h.count(`SELECT count(*) FROM auth_users`); n != 0 {
		t.Fatalf("%d users made from bad tokens", n)
	}
	// Google also uses the issuer without a scheme.
	h.expect(h.google(f, "sub-1", "a@gmail.com", set("iss", "accounts.google.com")), 200, "")
}

func TestGoogleNonce(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})
	send := func(body map[string]string) response { return h.post("/auth/social/google", body) }

	body := idTokenBody(h, f, "sub-1", "a@gmail.com", nil)
	h.expect(send(body), 200, "")
	h.expect(send(body), 401, "") // a replayed token

	// Signed by Google, but this server never issued the nonce.
	h.expect(send(map[string]string{
		"id_token": f.sign(f.claims(webClient, "sub-1", "a@gmail.com", "never-issued")), "nonce": "never-issued",
	}), 401, "")

	late := h.nonce("android")
	h.clock.Advance(11 * time.Minute)
	h.expect(send(map[string]string{
		"id_token": f.sign(f.claims(webClient, "sub-1", "a@gmail.com", late)), "nonce": late,
	}), 401, "")

	// Only a hash is kept.
	raw := h.nonce("android")
	if n := h.count(`SELECT count(*) FROM auth_google_nonces WHERE nonce_hash = $1`, []byte(raw)); n != 0 {
		t.Error("a nonce is stored as it is")
	}
}

func TestGoogleLinking(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})
	const conflict = `An account with this email already exists. Sign in with your password; "Forgot password?" sets a new one.`

	gmail := h.signup("gina@gmail.com")
	h.verify("gina@gmail.com", testPassword)
	work := h.signup("wes@corp.example")
	h.verify("wes@corp.example", testPassword)
	third := h.signup("tom@yahoo.example")
	h.verify("tom@yahoo.example", testPassword)

	// Gmail and Workspace addresses: Google runs the mailbox.
	linked := h.googleSignedIn(f, "gina-sub", "GINA@gmail.com")
	if linked.User.ID != gmail.User.ID {
		t.Fatal("a second account was made for a verified address")
	}
	if got := h.me(linked.Token); !got.HasPassword || !got.GoogleLinked {
		t.Errorf("me = %+v", got)
	}
	h.expect(h.login("gina@gmail.com", testPassword), 200, "")
	h.expect(h.get("/me", gmail.Token), 200, "")
	r := h.creds(h.expect(h.google(f, "wes-sub", "wes@corp.example", hosted("corp.example")), 200, ""))
	if r.User.ID != work.User.ID {
		t.Error("a Workspace address was not linked")
	}

	// Elsewhere Google only checked once, so it does not open the account.
	h.expect(h.google(f, "tom-sub", "tom@yahoo.example", nil), 409, conflict)
	if got := h.me(third.Token); got.GoogleLinked {
		t.Error("linked on an address Google does not run")
	}

	// Another Google account with a linked address gets nothing, even if
	// Google runs the mailbox: the address may have changed hands.
	h.expect(h.google(f, "gina-sub-2", "gina@gmail.com", nil), 409, conflict)
	// With nothing to link to, such an address makes a new account.
	h.expect(h.google(f, "new-sub", "new@yahoo.example", nil), 200, "")
}

// Somebody signs up with an address that is not theirs and waits for its owner
// to use Google.
func TestGoogleReplacesSquattedAccount(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})
	squatter := h.signup("victim@gmail.com")
	mailed := h.mailedToken("victim@gmail.com", "verify-email")

	owner := h.googleSignedIn(f, "victim-sub", "victim@gmail.com")
	if owner.User.ID == squatter.User.ID {
		t.Fatal("the owner was let into the squatter's account")
	}
	if got := h.me(owner.Token); got.HasPassword || !got.GoogleLinked || !got.EmailVerified {
		t.Errorf("me = %+v", got)
	}
	h.expect(h.get("/me", squatter.Token), 401, "")
	h.expect(h.refresh(squatter.RefreshToken), 401, "")
	h.expect(h.login("victim@gmail.com", testPassword), 401, "Invalid email or password")
	h.expect(h.post("/auth/verify-email", map[string]string{"token": mailed, "password": testPassword}), 400, "")
	if n := h.count(`SELECT count(*) FROM auth_users`); n != 1 {
		t.Errorf("%d users, want 1", n)
	}
	if n := h.count(`SELECT count(*) FROM auth_sessions WHERE user_id <> $1`, owner.User.ID); n != 0 {
		t.Errorf("%d of the squatter's sessions are left", n)
	}
}

func TestGoogleLeavesUnverifiedAccountItCannotVouchFor(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})
	c := h.signup("pat@yahoo.example")
	h.expect(h.google(f, "pat-sub", "pat@yahoo.example", nil), 409, "")
	if got := h.me(c.Token); got.GoogleLinked || got.EmailVerified || !got.HasPassword {
		t.Errorf("me = %+v", got)
	}
}

// A reset hands the account to whoever reads the address, so nobody else keeps
// a way in.
func TestPasswordResetUnlinksGoogle(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})
	// A third-party address, as a former holder of it could still have in
	// their Google account.
	old := h.creds(h.expect(h.google(f, "old-sub", "shared@yahoo.example", nil), 200, ""))

	const next = "a brand new password"
	h.expect(h.post("/auth/forgot-password", map[string]string{"email": "shared@yahoo.example"}), 200, "")
	h.expect(h.post("/auth/reset-password", map[string]string{
		"token": h.mailedToken("shared@yahoo.example", "reset-password"), "password": next,
	}), 200, "")

	h.expect(h.get("/me", old.Token), 401, "")
	h.expect(h.google(f, "old-sub", "shared@yahoo.example", nil), 409, "")
	c := h.creds(h.expect(h.login("shared@yahoo.example", next), 200, ""))
	if got := h.me(c.Token); got.GoogleLinked || !got.HasPassword || c.User.ID != old.User.ID {
		t.Errorf("me = %+v", got)
	}

	// A Gmail user is linked again by signing in with Google.
	g := h.googleSignedIn(f, "gm-sub", "gm@gmail.com")
	h.expect(h.post("/auth/forgot-password", map[string]string{"email": "gm@gmail.com"}), 200, "")
	h.expect(h.post("/auth/reset-password", map[string]string{
		"token": h.mailedToken("gm@gmail.com", "reset-password"), "password": next,
	}), 200, "")
	back := h.googleSignedIn(f, "gm-sub", "gm@gmail.com")
	if got := h.me(back.Token); back.User.ID != g.User.ID || !got.GoogleLinked || !got.HasPassword {
		t.Errorf("me = %+v", got)
	}
}

func TestDeleteAccountWithGoogle(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})
	c := h.googleSignedIn(f, "sub-1", "a@gmail.com")
	second := h.googleSignedIn(f, "sub-1", "a@gmail.com")
	bystander := h.googleSignedIn(f, "sub-2", "b@gmail.com")
	const confirm = "Sign in again with the Google account linked to this account"

	proof := func(subject string, change func(map[string]any)) map[string]string {
		b := idTokenBody(h, f, subject, "a@gmail.com", change)
		b["provider"] = "google"
		return b
	}

	h.expect(h.deleteAccount(c.Token, map[string]string{"password": testPassword}), 403,
		"This account has no password. Confirm with Google instead.")
	h.expect(h.deleteAccount(c.Token, nil), 400, "Password is required")
	h.expect(h.deleteAccount("", proof("sub-1", nil)), 401, "")
	h.expect(h.deleteAccount(c.Token, proof("sub-2", nil)), 403, confirm)
	h.expect(h.deleteAccount(c.Token, proof("sub-unknown", nil)), 403, confirm)
	h.expect(h.deleteAccount(c.Token, proof("sub-1", func(m map[string]any) {
		m["exp"] = time.Now().Add(-time.Minute).Unix()
	})), 403, confirm)

	// The sign-in that opened the session does not confirm its deletion.
	used := idTokenBody(h, f, "sub-1", "a@gmail.com", nil)
	h.expect(h.post("/auth/social/google", used), 200, "")
	used["provider"] = "google"
	h.expect(h.deleteAccount(c.Token, used), 403, confirm)

	// Nor does one that is not fresh.
	stale := proof("sub-1", nil)
	h.clock.Advance(11 * time.Minute)
	c = h.creds(h.expect(h.refresh(c.RefreshToken), 200, ""))
	h.expect(h.deleteAccount(c.Token, stale), 403, confirm)
	h.expect(h.get("/me", c.Token), 200, "")

	h.expect(h.deleteAccount(c.Token, proof("sub-1", nil)), 200, "Account deleted")
	h.expect(h.get("/me", c.Token), 401, "")
	h.expect(h.refresh(second.RefreshToken), 401, "")
	if n := h.count(`SELECT count(*) FROM auth_users`); n != 1 {
		t.Errorf("%d users, want only the bystander", n)
	}
	if n := h.count(`SELECT count(*) FROM auth_sessions WHERE user_id <> $1`, bystander.User.ID); n != 0 {
		t.Errorf("%d sessions outlived the account", n)
	}
	if next := h.googleSignedIn(f, "sub-1", "a@gmail.com"); next.User.ID == c.User.ID {
		t.Error("the deleted account came back")
	}
}

func TestDeleteLinkedAccount(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})

	// With Google, by the desktop's code flow.
	h.signup("one@gmail.com")
	h.verify("one@gmail.com", testPassword)
	one := h.googleSignedIn(f, "one-sub", "one@gmail.com")
	nonce := h.nonce("desktop")
	f.authorize("delete-code", f.claims(desktopClient, "one-sub", "one@gmail.com", nonce))
	h.expect(h.deleteAccount(one.Token, map[string]string{
		"provider": "google", "code": "delete-code", "code_verifier": codeVerifier,
		"redirect_uri": redirectURI, "nonce": nonce,
	}), 200, "Account deleted")

	// Or with the password, which it still has.
	h.signup("two@gmail.com")
	h.verify("two@gmail.com", testPassword)
	two := h.googleSignedIn(f, "two-sub", "two@gmail.com")
	h.expect(h.deleteAccount(two.Token, map[string]string{"password": testPassword}), 200, "Account deleted")

	// A password account that never used Google cannot be confirmed with it.
	three := h.signup("three@gmail.com")
	b := idTokenBody(h, f, "three-sub", "three@gmail.com", nil)
	b["provider"] = "google"
	h.expect(h.deleteAccount(three.Token, b), 403, "")
	h.expect(h.get("/me", three.Token), 200, "")
}

func TestGoogleUnavailable(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})
	const unreachable = "Google cannot be reached right now. Try again later."

	f.set(func() { f.certsStatus = 500 })
	h.expect(h.google(f, "sub-1", "a@gmail.com", nil), 503, unreachable)
	f.set(func() { f.certsStatus = 0 })
	h.expect(h.google(f, "sub-1", "a@gmail.com", nil), 200, "")

	// Keys already fetched keep working, and a new one is picked up.
	f.set(func() { f.certsStatus = 500 })
	h.expect(h.google(f, "sub-1", "a@gmail.com", nil), 200, "")
	f.set(func() { f.certsStatus, f.key, f.kid = 0, newKey(t), "key-2" })
	h.expect(h.google(f, "sub-1", "a@gmail.com", nil), 200, "")

	code := func(status int, errorCode string) response {
		f.set(func() { f.tokenStatus, f.tokenError = status, errorCode })
		return h.post("/auth/social/google", map[string]string{
			"code": "c", "code_verifier": codeVerifier, "redirect_uri": redirectURI, "nonce": h.nonce("desktop"),
		})
	}
	h.expect(code(500, ""), 503, unreachable)
	h.expect(code(429, "rate_limit_exceeded"), 503, unreachable)
	h.expect(code(401, "invalid_client"), 503, "Google sign-in is not set up correctly on this server")
	h.expect(code(400, "invalid_grant"), 401, "")
	h.expect(code(200, ""), 503, unreachable) // an answer without a token

	f.server.Close()
	h.expect(code(0, ""), 503, unreachable)
}

func TestGoogleConcurrentFirstSignIn(t *testing.T) {
	h, f := newGoogleHarness(t, setup{})
	// Also where an unverified account has to be replaced.
	h.signup("taken@gmail.com")
	for _, email := range []string{"fresh@gmail.com", "taken@gmail.com"} {
		var bodies []map[string]string
		for range 8 {
			bodies = append(bodies, idTokenBody(h, f, "sub-"+email, email, nil))
		}
		results := make([]response, len(bodies))
		var wg sync.WaitGroup
		for i, b := range bodies {
			wg.Go(func() { results[i] = h.post("/auth/social/google", b) })
		}
		wg.Wait()
		ids := map[string]bool{}
		for _, r := range results {
			h.expect(r, 200, "")
			ids[h.creds(r).User.ID] = true
		}
		if len(ids) != 1 {
			t.Errorf("%s: %d accounts, want 1", email, len(ids))
		}
	}
	if n := h.count(`SELECT count(*) FROM auth_users`); n != 2 {
		t.Errorf("%d users, want 2", n)
	}
}

func TestGoogleRateLimits(t *testing.T) {
	limits := looseLimits()
	limits.GoogleNonceIP = domain.Limit{Max: 3, Window: time.Hour}
	limits.GoogleIP = domain.Limit{Max: 2, Window: time.Hour}
	h, _ := newGoogleHarness(t, setup{limits: &limits})
	for range 3 {
		h.nonce("android")
	}
	h.expect(h.post("/auth/social/google/nonce", nil), 429, "")
	bad := map[string]string{"id_token": "x", "nonce": "y"}
	h.expect(h.post("/auth/social/google", bad), 401, "")
	h.expect(h.post("/auth/social/google", bad), 401, "")
	if r := h.expect(h.post("/auth/social/google", bad), 429, ""); r.header.Get("Retry-After") == "" {
		t.Error("no Retry-After")
	}
}
