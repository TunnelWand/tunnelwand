package httpapi

import (
	"context"
	"errors"
	"log/slog"

	"github.com/cloudwego/hertz/pkg/app"

	"tunnelwand-backend/internal/app/features/auth/domain"
	shared "tunnelwand-backend/internal/app/shared/presentation"
)

type credentialsRequest struct {
	Email    string `json:"email"`
	Username string `json:"username"`
	Password string `json:"password"`
	Platform string `json:"platform"`
}

type tokenRequest struct {
	Token        string `json:"token"`
	RefreshToken string `json:"refresh_token"`
	Password     string `json:"password"`
}

func (h *handlers) signup(ctx context.Context, c *app.RequestContext) {
	var req credentialsRequest
	if !bind(ctx, c, &req) {
		return
	}
	creds, err := h.svc.Signup(ctx, req.Email, req.Username, req.Password, req.Platform, h.clientIP(c), h.ipKeys(c))
	if err != nil {
		fail(ctx, c, err)
		return
	}
	slog.Info("signup", "user_id", creds.User.ID, "ip", h.clientIP(c))
	shared.SendCreated(ctx, c, "User created", credentials(creds))
}

func (h *handlers) login(ctx context.Context, c *app.RequestContext) {
	var req credentialsRequest
	if !bind(ctx, c, &req) {
		return
	}
	creds, err := h.svc.Login(ctx, req.Email, req.Password, req.Platform, h.clientIP(c), h.ipKeys(c))
	if err != nil {
		if errors.Is(err, domain.ErrInvalidCredentials) {
			slog.Warn("login failed", "ip", h.clientIP(c))
		}
		fail(ctx, c, err)
		return
	}
	slog.Info("login", "user_id", creds.User.ID, "ip", h.clientIP(c))
	shared.SendSuccess(ctx, c, "Login successful", credentials(creds))
}

func (h *handlers) refresh(ctx context.Context, c *app.RequestContext) {
	var req tokenRequest
	if !bind(ctx, c, &req) {
		return
	}
	creds, err := h.svc.Refresh(ctx, req.RefreshToken, h.clientIP(c), h.ipKeys(c))
	if err != nil {
		fail(ctx, c, err)
		return
	}
	shared.SendSuccess(ctx, c, "Tokens refreshed", credentials(creds))
}

func (h *handlers) logout(ctx context.Context, c *app.RequestContext) {
	var req tokenRequest
	if len(c.Request.Body()) > 0 && !bind(ctx, c, &req) {
		return
	}
	if err := h.svc.Logout(ctx, bearerToken(c), req.RefreshToken, h.ipKeys(c)); err != nil {
		fail(ctx, c, err)
		return
	}
	shared.SendSuccess(ctx, c, "Logged out", nil)
}
