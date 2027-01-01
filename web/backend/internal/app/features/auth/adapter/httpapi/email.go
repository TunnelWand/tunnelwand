package httpapi

import (
	"context"

	"github.com/cloudwego/hertz/pkg/app"

	shared "tunnelwand-backend/internal/app/shared/presentation"
)

func (h *handlers) forgotPassword(ctx context.Context, c *app.RequestContext) {
	var req credentialsRequest
	if !bind(ctx, c, &req) {
		return
	}
	if err := h.svc.ForgotPassword(ctx, req.Email, h.ipKeys(c)); err != nil {
		fail(ctx, c, err)
		return
	}
	shared.SendSuccess(ctx, c, "If an account exists for that email, a reset link has been sent", nil)
}

func (h *handlers) resetPassword(ctx context.Context, c *app.RequestContext) {
	var req tokenRequest
	if !bind(ctx, c, &req) {
		return
	}
	unlinked, err := h.svc.ResetPassword(ctx, req.Token, req.Password, h.ipKeys(c))
	if err != nil {
		fail(ctx, c, err)
		return
	}
	message := "Password updated. Sign in with your new password."
	if unlinked {
		message = "Password updated and Google sign-in removed. Sign in with your new password; " +
			"you can connect Google again from the desktop app's Profile page."
	}
	shared.SendSuccess(ctx, c, message, nil)
}

func (h *handlers) verifyEmail(ctx context.Context, c *app.RequestContext) {
	var req tokenRequest
	if !bind(ctx, c, &req) {
		return
	}
	if err := h.svc.VerifyEmail(ctx, req.Token, req.Password, h.ipKeys(c)); err != nil {
		fail(ctx, c, err)
		return
	}
	shared.SendSuccess(ctx, c, "Email verified", nil)
}

func (h *handlers) resendVerification(ctx context.Context, c *app.RequestContext) {
	sent, err := h.svc.ResendVerification(ctx, principal(c), h.ipKeys(c))
	if err != nil {
		fail(ctx, c, err)
		return
	}
	message := "Verification email sent"
	if !sent {
		message = "Email is already verified"
	}
	shared.SendSuccess(ctx, c, message, nil)
}
