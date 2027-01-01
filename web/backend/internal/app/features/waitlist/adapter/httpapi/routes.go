// Package httpapi serves the waiting list's one public route.
package httpapi

import (
	"context"
	"encoding/json"
	"errors"
	"log/slog"
	"math"
	"mime"
	"strconv"

	"github.com/cloudwego/hertz/pkg/app"
	"github.com/cloudwego/hertz/pkg/protocol/consts"
	"github.com/cloudwego/hertz/pkg/route"

	account "tunnelwand-backend/internal/app/features/auth/domain"
	"tunnelwand-backend/internal/app/features/waitlist/domain"
	"tunnelwand-backend/internal/app/features/waitlist/usecase"
	shared "tunnelwand-backend/internal/app/shared/presentation"
	"tunnelwand-backend/internal/clientip"
)

// SignupPath is where Register mounts the route.
const SignupPath = "/api/v1/beta/signups"

// maxBodyBytes is a few times the largest valid sign-up.
const maxBodyBytes = 2 << 10

type signupRequest struct {
	Email    string `json:"email"`
	Computer string `json:"computer"`
	Phone    string `json:"phone"`
	Model    string `json:"model"`
}

// Register mounts the route at SignupPath.
func Register(r route.IRoutes, svc *usecase.Service, proxies clientip.TrustedProxies) {
	r.POST(SignupPath, func(ctx context.Context, c *app.RequestContext) {
		// A browser sends JSON to another origin only after a preflight, so this
		// keeps other sites' pages from posting here.
		if mediaType, _, err := mime.ParseMediaType(string(c.ContentType())); err != nil || mediaType != "application/json" {
			c.JSON(consts.StatusUnsupportedMediaType, shared.Error("Send JSON", shared.ErrCodeNotSupported))
			return
		}
		body := c.Request.Body()
		if len(body) > maxBodyBytes {
			c.JSON(consts.StatusRequestEntityTooLarge, shared.Error("Request body is too large", shared.ErrCodeBadRequest))
			return
		}
		var req signupRequest
		if err := json.Unmarshal(body, &req); err != nil {
			shared.SendBadRequest(ctx, c, "Invalid request body")
			return
		}
		if err := svc.Join(ctx, domain.Signup(req), clientip.RateLimitKeys(proxies.FromRequest(c))); err != nil {
			fail(ctx, c, err)
			return
		}
		shared.SendSuccess(ctx, c, "You're on the list", nil)
	})
}

// fail turns a service error into a response. Nothing the visitor sent is
// logged.
func fail(ctx context.Context, c *app.RequestContext, err error) {
	var input *account.InputError
	var limited *account.RateLimitError
	switch {
	case errors.As(err, &input):
		shared.SendBadRequest(ctx, c, input.Message)
	case errors.As(err, &limited):
		c.Header("Retry-After", strconv.Itoa(int(math.Ceil(limited.RetryAfter.Seconds()))))
		c.JSON(consts.StatusTooManyRequests, shared.Error("Too many attempts. Try again later.", shared.ErrCodeRateLimited))
	default:
		slog.Error("beta sign-up failed", "error", err)
		shared.SendInternalError(ctx, c, "Something went wrong. Try again.")
	}
}
