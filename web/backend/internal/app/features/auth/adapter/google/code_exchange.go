package google

import (
	"context"
	"encoding/json"
	"fmt"
	"io"
	"log/slog"
	"net/http"
	"net/url"
	"regexp"
	"strings"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

var codeVerifierPattern = regexp.MustCompile(`^[A-Za-z0-9._~-]{43,128}$`)

func isLoopbackCallback(raw string) bool {
	u, err := url.Parse(raw)
	if err != nil || u.Port() == "" {
		return false
	}
	return (u.Hostname() == "127.0.0.1" || u.Hostname() == "::1") &&
		raw == "http://"+u.Host+"/callback"
}

// idToken returns the ID token of a proof and the client it has to be for.
func (g *Verifier) idToken(ctx context.Context, p domain.GoogleProof) (token, audience string, err error) {
	switch {
	case p.IDToken != "" && p.Code == "":
		if g.options.WebClientID == "" {
			return "", "", domain.ErrGoogleNotConfigured
		}
		return p.IDToken, g.options.WebClientID, nil
	case p.Code != "" && p.IDToken == "":
		clientID := g.desktopClientID()
		if clientID == "" {
			return "", "", domain.ErrGoogleNotConfigured
		}
		if !isLoopbackCallback(p.RedirectURI) {
			return "", "", &domain.InputError{Message: "redirect_uri must be http://127.0.0.1:<port>/callback"}
		}
		if !codeVerifierPattern.MatchString(p.CodeVerifier) {
			return "", "", &domain.InputError{Message: "code_verifier is missing or malformed"}
		}
		token, err = g.redeem(ctx, p)
		return token, clientID, err
	default:
		if g.options.WebClientID == "" && g.desktopClientID() == "" {
			return "", "", domain.ErrGoogleNotConfigured
		}
		return "", "", &domain.InputError{Message: "Send either id_token or code"}
	}
}

// redeem exchanges the desktop app's authorization code for an ID token. The
// client secret stays on this server; PKCE ties the code to the app instance
// that asked for it.
func (g *Verifier) redeem(ctx context.Context, p domain.GoogleProof) (string, error) {
	form := url.Values{
		"grant_type":    {"authorization_code"},
		"code":          {p.Code},
		"code_verifier": {p.CodeVerifier},
		"redirect_uri":  {p.RedirectURI},
		"client_id":     {g.options.DesktopClientID},
		"client_secret": {g.options.DesktopClientSecret},
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, g.options.TokenURL, strings.NewReader(form.Encode()))
	if err != nil {
		return "", err
	}
	req.Header.Set("Content-Type", "application/x-www-form-urlencoded")
	res, err := g.client.Do(req)
	if err != nil {
		slog.Error("Google token endpoint unreachable", "error", err)
		return "", domain.ErrGoogleUnavailable
	}
	defer res.Body.Close()

	var body struct {
		IDToken string `json:"id_token"`
		Error   string `json:"error"`
	}
	decodeErr := json.NewDecoder(io.LimitReader(res.Body, maxGoogleResponseBytes)).Decode(&body)
	switch {
	case res.StatusCode == http.StatusOK && decodeErr == nil && body.IDToken != "":
		return body.IDToken, nil
	case body.Error == "invalid_client" || body.Error == "unauthorized_client":
		slog.Error("Google rejected GOOGLE_DESKTOP_CLIENT_ID or GOOGLE_DESKTOP_CLIENT_SECRET", "error", body.Error)
		return "", domain.ErrGoogleMisconfigured
	// Only an OAuth error says the code was judged and refused. An answer
	// without one came from something in the way, such as a proxy's error page.
	case res.StatusCode >= 500 || res.StatusCode == http.StatusTooManyRequests || res.StatusCode == http.StatusOK ||
		body.Error == "":
		slog.Error("Google token endpoint failed", "status", res.StatusCode)
		return "", domain.ErrGoogleUnavailable
	default:
		return "", fmt.Errorf("%w: code refused (%s)", domain.ErrGoogleToken, body.Error)
	}
}
