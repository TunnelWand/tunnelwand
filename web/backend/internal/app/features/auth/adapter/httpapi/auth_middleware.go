package httpapi

import (
	"context"

	"github.com/cloudwego/hertz/pkg/app"

	"tunnelwand-backend/internal/app/features/auth/domain"
	shared "tunnelwand-backend/internal/app/shared/presentation"
)

const principalKey = "auth.principal"

func (h *handlers) requireAuth(ctx context.Context, c *app.RequestContext) {
	token := bearerToken(c)
	if token == "" {
		shared.SendUnauthorized(ctx, c, "Authorization header required")
		c.Abort()
		return
	}
	p, err := h.svc.Authenticate(ctx, token)
	if err != nil {
		fail(ctx, c, err)
		c.Abort()
		return
	}
	c.Set(principalKey, p)
	c.Next(ctx)
}

func principal(c *app.RequestContext) domain.Principal {
	return c.MustGet(principalKey).(domain.Principal)
}
