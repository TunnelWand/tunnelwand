// Package httpapi serves the account API and pages over HTTP.
package httpapi

import (
	"context"

	"github.com/cloudwego/hertz/pkg/app"
	"github.com/cloudwego/hertz/pkg/route"

	"tunnelwand-backend/internal/app/features/auth/usecase"
	"tunnelwand-backend/internal/clientip"
)

type handlers struct {
	svc     *usecase.Service
	proxies clientip.TrustedProxies
}

// Register mounts the account API on the /api/v1 group.
func Register(v1 *route.RouterGroup, svc *usecase.Service, proxies clientip.TrustedProxies) {
	h := &handlers{svc: svc, proxies: proxies}

	// Responses carry tokens and personal data.
	v1.Use(func(ctx context.Context, c *app.RequestContext) {
		c.Header("Cache-Control", "no-store")
		c.Next(ctx)
	})

	a := v1.Group("/auth")
	a.POST("/signup", h.signup)
	a.POST("/login", h.login)
	a.POST("/refresh", h.refresh)
	a.POST("/logout", h.logout)
	a.POST("/forgot-password", h.forgotPassword)
	a.POST("/reset-password", h.resetPassword)
	a.POST("/verify-email", h.verifyEmail)
	a.POST("/verify-email/resend", h.requireAuth, h.resendVerification)
	a.POST("/social/google/nonce", h.googleNonce)
	a.POST("/social/google", h.googleSignIn)
	// Kept so that clients which ask for another provider get a clear answer.
	a.POST("/social/:provider", h.social)
	a.GET("/oauth/config", h.social)

	v1.GET("/me", h.requireAuth, h.me)
	v1.DELETE("/me", h.requireAuth, h.deleteAccount)
	v1.POST("/me/google", h.requireAuth, h.linkGoogle)
	v1.GET("/me/sessions", h.requireAuth, h.sessions)
	v1.DELETE("/me/sessions/:id", h.requireAuth, h.revokeSession)
}

func (h *handlers) clientIP(c *app.RequestContext) string {
	return h.proxies.FromRequest(c)
}

// ipKeys are the rate-limit buckets of the caller.
func (h *handlers) ipKeys(c *app.RequestContext) []string {
	return clientip.RateLimitKeys(h.clientIP(c))
}
