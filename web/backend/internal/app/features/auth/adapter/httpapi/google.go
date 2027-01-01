package httpapi

import (
	"context"
	"log/slog"

	"github.com/cloudwego/hertz/pkg/app"
	"github.com/cloudwego/hertz/pkg/protocol/consts"

	"tunnelwand-backend/internal/app/features/auth/domain"
	shared "tunnelwand-backend/internal/app/shared/presentation"
)

// googleRequest carries a Google sign-in: an ID token (Android) or an
// authorization code (desktop).
type googleRequest struct {
	Nonce        string `json:"nonce"`
	IDToken      string `json:"id_token"`
	Code         string `json:"code"`
	CodeVerifier string `json:"code_verifier"`
	RedirectURI  string `json:"redirect_uri"`
	Platform     string `json:"platform"`
}

func (r googleRequest) proof() domain.GoogleProof {
	return domain.GoogleProof{
		Nonce: r.Nonce, IDToken: r.IDToken,
		Code: r.Code, CodeVerifier: r.CodeVerifier, RedirectURI: r.RedirectURI,
	}
}

func (h *handlers) googleNonce(ctx context.Context, c *app.RequestContext) {
	var req googleRequest
	if len(c.Request.Body()) > 0 && !bind(ctx, c, &req) {
		return
	}
	challenge, err := h.svc.StartGoogleSignIn(ctx, req.Platform, h.ipKeys(c))
	if err != nil {
		fail(ctx, c, err)
		return
	}
	shared.SendSuccess(ctx, c, "Sign in with Google", GoogleChallenge(*challenge))
}

func (h *handlers) googleSignIn(ctx context.Context, c *app.RequestContext) {
	var req googleRequest
	if !bind(ctx, c, &req) {
		return
	}
	creds, err := h.svc.SignInWithGoogle(ctx, req.proof(), req.Platform, h.clientIP(c), h.ipKeys(c))
	if err != nil {
		fail(ctx, c, err)
		return
	}
	slog.Info("google login", "user_id", creds.User.ID, "ip", h.clientIP(c))
	shared.SendSuccess(ctx, c, "Login successful", credentials(creds))
}

type linkGoogleRequest struct {
	Password string `json:"password"`
	googleRequest
}

func (h *handlers) linkGoogle(ctx context.Context, c *app.RequestContext) {
	var req linkGoogleRequest
	if !bind(ctx, c, &req) {
		return
	}
	if err := h.svc.LinkGoogle(ctx, principal(c), req.Password, req.proof(), h.ipKeys(c)); err != nil {
		fail(ctx, c, err)
		return
	}
	slog.Info("google connected", "user_id", principal(c).UserID, "ip", h.clientIP(c))
	shared.SendSuccess(ctx, c, "Google sign-in connected", nil)
}

func (h *handlers) social(_ context.Context, c *app.RequestContext) {
	c.JSON(consts.StatusNotImplemented, shared.Error(socialUnsupported, shared.ErrCodeNotSupported))
}

// socialUnsupported answers requests for any provider but Google.
const socialUnsupported = "Only Google sign-in is supported."
