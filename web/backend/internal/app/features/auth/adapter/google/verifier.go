// Package google proves who somebody is with Google: the ID token and, for the
// desktop app, the authorization code it is redeemed from. What that proof
// means for TunnelWand accounts is decided by the use cases.
package google

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"net/http"
	"strings"
	"time"

	"github.com/coreos/go-oidc/v3/oidc"

	"tunnelwand-backend/internal/app/features/auth/domain"
	"tunnelwand-backend/internal/app/features/auth/usecase"
)

const (
	googleIssuer   = "https://accounts.google.com"
	googleCertsURL = "https://www.googleapis.com/oauth2/v3/certs"
	googleTokenURL = "https://oauth2.googleapis.com/token"

	maxGoogleResponseBytes = 64 << 10
)

// Options configure Google sign-in. A platform whose client is not set
// cannot sign in with Google.
type Options struct {
	// WebClientID is the audience of the ID tokens Android gets.
	WebClientID string
	// DesktopClientID and DesktopClientSecret redeem the desktop app's
	// authorization codes.
	DesktopClientID     string
	DesktopClientSecret string
	// CertsURL and TokenURL replace Google's endpoints. Only tests set them: no
	// configuration reaches them.
	CertsURL string
	TokenURL string
}

// Verifier is a usecase.GoogleVerifier.
type Verifier struct {
	options  Options
	client   *http.Client
	verifier *oidc.IDTokenVerifier
}

var _ usecase.GoogleVerifier = (*Verifier)(nil)

// New returns a Verifier that checks expiry against now.
func New(o Options, now usecase.Clock) *Verifier {
	if o.CertsURL == "" {
		o.CertsURL = googleCertsURL
	}
	if o.TokenURL == "" {
		o.TokenURL = googleTokenURL
	}
	client := &http.Client{Timeout: 10 * time.Second}
	keys := oidc.NewRemoteKeySet(oidc.ClientContext(context.Background(), client), o.CertsURL)
	return &Verifier{
		options: o,
		client:  client,
		verifier: oidc.NewVerifier(googleIssuer, googleKeys{keys}, &oidc.Config{
			// The audience depends on how the token was obtained and is
			// checked in verify.
			SkipClientIDCheck:    true,
			SupportedSigningAlgs: []string{oidc.RS256},
			Now:                  now,
		}),
	}
}

// keysFetchFailed is the context key of a *bool that googleKeys sets when
// Google's keys could not be fetched, which is not the caller's fault. The
// verifier flattens errors to text, so it cannot be told from the error.
type keysFetchFailed struct{}

type googleKeys struct{ remote *oidc.RemoteKeySet }

func (k googleKeys) VerifySignature(ctx context.Context, jwt string) ([]byte, error) {
	payload, err := k.remote.VerifySignature(ctx, jwt)
	// go-oidc wraps another error only when fetching the keys failed.
	if errors.Unwrap(err) != nil {
		if failed, ok := ctx.Value(keysFetchFailed{}).(*bool); ok {
			*failed = true
		}
	}
	return payload, err
}

// ClientID returns the Google client of a platform, empty if that platform
// cannot sign in with Google.
func (g *Verifier) ClientID(platform string) string {
	if platform == "desktop" {
		return g.desktopClientID()
	}
	return g.options.WebClientID
}

func (g *Verifier) desktopClientID() string {
	if g.options.DesktopClientSecret == "" {
		return ""
	}
	return g.options.DesktopClientID
}

// Identify checks the proof and returns who it says the person is.
func (g *Verifier) Identify(ctx context.Context, proof domain.GoogleProof) (domain.GoogleIdentity, error) {
	raw, audience, err := g.idToken(ctx, proof)
	if err != nil {
		return domain.GoogleIdentity{}, err
	}
	return g.verify(ctx, raw, audience, proof.Nonce)
}

// verify checks an ID token: Google's signature, the issuer, the expiry, that
// it was made for audience and carries nonce. It does not check that the nonce
// is one of ours, nor that the email address is verified.
func (g *Verifier) verify(ctx context.Context, raw, audience, nonce string) (domain.GoogleIdentity, error) {
	var fetchFailed bool
	token, err := g.verifier.Verify(context.WithValue(ctx, keysFetchFailed{}, &fetchFailed), raw)
	if fetchFailed {
		slog.Error("fetching Google's signing keys failed", "error", err)
		return domain.GoogleIdentity{}, domain.ErrGoogleUnavailable
	}
	if err != nil {
		return domain.GoogleIdentity{}, fmt.Errorf("%w: %v", domain.ErrGoogleToken, err)
	}
	if len(token.Audience) != 1 || token.Audience[0] != audience {
		return domain.GoogleIdentity{}, fmt.Errorf("%w: wrong audience", domain.ErrGoogleToken)
	}
	if token.Subject == "" || len(token.Subject) > 255 {
		return domain.GoogleIdentity{}, fmt.Errorf("%w: no subject", domain.ErrGoogleToken)
	}
	if nonce == "" || token.Nonce != nonce {
		return domain.GoogleIdentity{}, fmt.Errorf("%w: wrong nonce", domain.ErrGoogleToken)
	}
	var claims struct {
		Email         string `json:"email"`
		EmailVerified bool   `json:"email_verified"`
		HostedDomain  string `json:"hd"`
	}
	if err := token.Claims(&claims); err != nil {
		return domain.GoogleIdentity{}, fmt.Errorf("%w: %v", domain.ErrGoogleToken, err)
	}
	email, ok := domain.NormalizeEmail(claims.Email)
	if !ok {
		return domain.GoogleIdentity{}, fmt.Errorf("%w: no email address", domain.ErrGoogleToken)
	}
	return domain.GoogleIdentity{
		Subject:       token.Subject,
		Email:         email,
		EmailVerified: claims.EmailVerified,
		Authoritative: claims.HostedDomain != "" || isGmail(email),
	}, nil
}

// isGmail reports whether the address is a Gmail one. Google uses both domains
// for the same mailboxes, and sends no hd claim for either.
func isGmail(email string) bool {
	return strings.HasSuffix(email, "@gmail.com") || strings.HasSuffix(email, "@googlemail.com")
}
