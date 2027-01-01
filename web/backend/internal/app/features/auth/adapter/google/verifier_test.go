package google_test

import (
	"context"
	"crypto/rand"
	"crypto/rsa"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	jose "github.com/go-jose/go-jose/v4"

	"tunnelwand-backend/internal/app/features/auth/adapter/google"
	"tunnelwand-backend/internal/app/features/auth/domain"
)

// fake serves what each test sets as Google's keys and token endpoint.
type fake struct {
	certs, token         int // status codes
	tokenBody            string
	verifier             *google.Verifier
	signer, strangerSign jose.Signer
}

func newSigner(t *testing.T) (jose.Signer, jose.JSONWebKey) {
	t.Helper()
	key, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatal(err)
	}
	signer, err := jose.NewSigner(jose.SigningKey{Algorithm: jose.RS256, Key: key},
		(&jose.SignerOptions{}).WithHeader("kid", "k1"))
	if err != nil {
		t.Fatal(err)
	}
	return signer, jose.JSONWebKey{Key: &key.PublicKey, KeyID: "k1", Algorithm: "RS256", Use: "sig"}
}

func newFake(t *testing.T) *fake {
	t.Helper()
	signer, public := newSigner(t)
	stranger, _ := newSigner(t)
	f := &fake{certs: 200, token: 200, signer: signer, strangerSign: stranger}
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path == "/certs" {
			w.WriteHeader(f.certs)
			_ = json.NewEncoder(w).Encode(jose.JSONWebKeySet{Keys: []jose.JSONWebKey{public}})
			return
		}
		w.WriteHeader(f.token)
		_, _ = w.Write([]byte(f.tokenBody))
	}))
	t.Cleanup(server.Close)
	f.verifier = google.New(google.Options{
		WebClientID: "web", DesktopClientID: "desktop", DesktopClientSecret: "secret",
		CertsURL: server.URL + "/certs", TokenURL: server.URL + "/token",
	}, time.Now)
	return f
}

func claims(change ...any) map[string]any {
	c := map[string]any{
		"iss": "https://accounts.google.com", "aud": "web", "sub": "subject", "nonce": "nonce",
		"exp": time.Now().Add(time.Hour).Unix(), "iat": time.Now().Unix(),
		"email": "A@Gmail.com", "email_verified": true,
	}
	for i := 0; i < len(change); i += 2 {
		c[change[i].(string)] = change[i+1]
	}
	return c
}

func sign(t *testing.T, signer jose.Signer, c map[string]any) string {
	t.Helper()
	payload, err := json.Marshal(c)
	if err != nil {
		t.Fatal(err)
	}
	signed, err := signer.Sign(payload)
	if err != nil {
		t.Fatal(err)
	}
	raw, err := signed.CompactSerialize()
	if err != nil {
		t.Fatal(err)
	}
	return raw
}

func (f *fake) identify(idToken string) (domain.GoogleIdentity, error) {
	return f.verifier.Identify(context.Background(), domain.GoogleProof{Nonce: "nonce", IDToken: idToken})
}

var codeProof = domain.GoogleProof{
	Nonce: "nonce", Code: "code", CodeVerifier: strings.Repeat("v", 43),
	RedirectURI: "http://127.0.0.1:5000/callback",
}

func TestIdentifyRefusesBadTokens(t *testing.T) {
	f := newFake(t)
	id, err := f.identify(sign(t, f.signer, claims()))
	if err != nil || id.Subject != "subject" || id.Email != "a@gmail.com" || !id.Authoritative || !id.EmailVerified {
		t.Fatalf("a good token: %+v, %v", id, err)
	}
	for name, raw := range map[string]string{
		"not a token":      "nonsense",
		"someone's key":    sign(t, f.strangerSign, claims()),
		"expired":          sign(t, f.signer, claims("exp", time.Now().Add(-time.Hour).Unix())),
		"wrong issuer":     sign(t, f.signer, claims("iss", "https://evil.example")),
		"wrong audience":   sign(t, f.signer, claims("aud", "other")),
		"two audiences":    sign(t, f.signer, claims("aud", []string{"web", "other"})),
		"wrong nonce":      sign(t, f.signer, claims("nonce", "other")),
		"no subject":       sign(t, f.signer, claims("sub", "")),
		"no address":       sign(t, f.signer, claims("email", "")),
		"mistyped claims":  sign(t, f.signer, claims("email_verified", "yes")),
		"oversize subject": sign(t, f.signer, claims("sub", strings.Repeat("s", 256))),
	} {
		if _, err := f.identify(raw); !errors.Is(err, domain.ErrGoogleToken) {
			t.Errorf("%s: err = %v", name, err)
		}
	}
}

// Google's keys being out of reach is not the caller's fault.
func TestIdentifyReportsUnreachableKeys(t *testing.T) {
	f := newFake(t)
	f.certs = http.StatusInternalServerError
	if _, err := f.identify(sign(t, f.signer, claims())); !errors.Is(err, domain.ErrGoogleUnavailable) {
		t.Errorf("err = %v", err)
	}
}

func TestIdentifyTellsCodeFailuresApart(t *testing.T) {
	f := newFake(t)
	for name, tc := range map[string]struct {
		status int
		body   string
		want   error
	}{
		"refused code":     {400, `{"error":"invalid_grant"}`, domain.ErrGoogleToken},
		"wrong client":     {401, `{"error":"invalid_client"}`, domain.ErrGoogleMisconfigured},
		"wrong grant use":  {400, `{"error":"unauthorized_client"}`, domain.ErrGoogleMisconfigured},
		"proxy error page": {403, `<html>blocked</html>`, domain.ErrGoogleUnavailable},
		"no OAuth error":   {400, `{}`, domain.ErrGoogleUnavailable},
		"server error":     {502, `<html>bad gateway</html>`, domain.ErrGoogleUnavailable},
		"throttled":        {429, `{}`, domain.ErrGoogleUnavailable},
		"empty success":    {200, `{}`, domain.ErrGoogleUnavailable},
		"garbled success":  {200, `{"id_token":`, domain.ErrGoogleUnavailable},
	} {
		f.token, f.tokenBody = tc.status, tc.body
		if _, err := f.verifier.Identify(context.Background(), codeProof); !errors.Is(err, tc.want) {
			t.Errorf("%s: err = %v, want %v", name, err, tc.want)
		}
	}
}

func TestIdentifyGivesUpWithTheRequest(t *testing.T) {
	f := newFake(t)
	ctx, cancel := context.WithCancel(context.Background())
	cancel()
	if _, err := f.verifier.Identify(ctx, codeProof); !errors.Is(err, domain.ErrGoogleUnavailable) {
		t.Errorf("err = %v", err)
	}
}
