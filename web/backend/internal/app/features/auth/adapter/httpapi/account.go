package httpapi

import (
	"context"

	"github.com/cloudwego/hertz/pkg/app"
	"github.com/cloudwego/hertz/pkg/common/utils"

	shared "tunnelwand-backend/internal/app/shared/presentation"
)

func (h *handlers) me(ctx context.Context, c *app.RequestContext) {
	p := principal(c)
	shared.SendSuccess(ctx, c, "User retrieved", utils.H{
		"user_id":        p.UserID,
		"email":          p.Email,
		"username":       p.Username,
		"email_verified": p.EmailVerified,
		"platform":       p.Platform,
		"has_password":   p.HasPassword,
		"google_linked":  p.GoogleLinked,
	})
}

func (h *handlers) sessions(ctx context.Context, c *app.RequestContext) {
	list, err := h.svc.Sessions(ctx, principal(c))
	if err != nil {
		fail(ctx, c, err)
		return
	}
	shared.SendSuccess(ctx, c, "Sessions retrieved", sessions(list))
}

func (h *handlers) revokeSession(ctx context.Context, c *app.RequestContext) {
	if err := h.svc.RevokeSession(ctx, principal(c), c.Param("id")); err != nil {
		fail(ctx, c, err)
		return
	}
	shared.SendSuccess(ctx, c, "Session revoked", nil)
}

type deleteAccountRequest struct {
	Password string `json:"password"`
	Provider string `json:"provider"`
	googleRequest
}

func (h *handlers) deleteAccount(ctx context.Context, c *app.RequestContext) {
	var req deleteAccountRequest
	if len(c.Request.Body()) > 0 && !bind(ctx, c, &req) {
		return
	}
	var err error
	switch req.Provider {
	case "":
		err = h.svc.DeleteAccount(ctx, principal(c), req.Password, h.ipKeys(c))
	case "google":
		err = h.svc.DeleteAccountWithGoogle(ctx, principal(c), req.proof(), h.ipKeys(c))
	default:
		h.social(ctx, c)
		return
	}
	if err != nil {
		fail(ctx, c, err)
		return
	}
	shared.SendSuccess(ctx, c, "Account deleted", nil)
}
