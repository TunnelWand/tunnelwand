package httpapi

import (
	"context"
	"errors"
	"log/slog"
	"math"
	"strconv"

	"github.com/cloudwego/hertz/pkg/app"
	"github.com/cloudwego/hertz/pkg/protocol/consts"

	"tunnelwand-backend/internal/app/features/auth/domain"
	shared "tunnelwand-backend/internal/app/shared/presentation"
)

// fail turns a service error into a response.
func fail(ctx context.Context, c *app.RequestContext, err error) {
	var input *domain.InputError
	var limited *domain.RateLimitError
	switch {
	case errors.As(err, &input):
		shared.SendBadRequest(ctx, c, input.Message)
	case errors.As(err, &limited):
		c.Header("Retry-After", strconv.Itoa(int(math.Ceil(limited.RetryAfter.Seconds()))))
		c.JSON(consts.StatusTooManyRequests, shared.Error("Too many attempts. Try again later.", shared.ErrCodeRateLimited))
	case errors.Is(err, domain.ErrEmailTaken):
		shared.SendConflict(ctx, c, "Email is already registered")
	case errors.Is(err, domain.ErrUsernameTaken):
		shared.SendConflict(ctx, c, "Username is already taken")
	case errors.Is(err, domain.ErrInvalidCredentials):
		shared.SendUnauthorized(ctx, c, "Invalid email or password")
	case errors.Is(err, domain.ErrWrongPassword):
		shared.SendForbidden(ctx, c, "Incorrect password")
	case errors.Is(err, domain.ErrUnauthenticated):
		shared.SendUnauthorized(ctx, c, "Invalid or expired token")
	case errors.Is(err, domain.ErrInvalidRefreshToken), errors.Is(err, domain.ErrRefreshTokenReused):
		shared.SendUnauthorized(ctx, c, "Invalid or expired refresh token")
	case errors.Is(err, domain.ErrInvalidEmailToken):
		shared.SendBadRequest(ctx, c, "This link is invalid or has expired")
	case errors.Is(err, domain.ErrSessionNotFound):
		shared.SendNotFound(ctx, c, "Session not found")
	case errors.Is(err, domain.ErrNoPassword):
		shared.SendForbidden(ctx, c, "This account has no password. Confirm with Google instead.")
	case errors.Is(err, domain.ErrGoogleConfirm):
		shared.SendForbidden(ctx, c, "Sign in again with the Google account linked to this account")
	case errors.Is(err, domain.ErrGoogleLinkFailed):
		// Not 401, which tells a client that its access token has expired.
		shared.SendForbidden(ctx, c, "Google sign-in failed. Try again.")
	case errors.Is(err, domain.ErrGoogleOtherEmail):
		shared.SendForbidden(ctx, c, "Choose the Google account with the same email address as this account")
	case errors.Is(err, domain.ErrEmailUnverified):
		shared.SendForbidden(ctx, c, `Verify your email address first. "Forgot password?" does that too.`)
	case errors.Is(err, domain.ErrGoogleAlreadyLinked):
		shared.SendConflict(ctx, c, "Google sign-in is already connected to a different account")
	case errors.Is(err, domain.ErrVerifyNeedsPassword):
		shared.SendForbidden(ctx, c, `This account has no password. "Forgot password?" sets one and verifies the address.`)
	case errors.Is(err, domain.ErrGoogleToken):
		slog.Warn("Google sign-in refused", "path", c.FullPath(), "error", err)
		shared.SendUnauthorized(ctx, c, "Google sign-in failed. Try again.")
	case errors.Is(err, domain.ErrGoogleEmail):
		shared.SendForbidden(ctx, c, "Your Google account's email address is not verified")
	case errors.Is(err, domain.ErrGoogleLink):
		shared.SendConflict(ctx, c,
			`An account with this email already exists. Sign in with your password; "Forgot password?" sets a new one.`)
	case errors.Is(err, domain.ErrGoogleNotConfigured):
		c.JSON(consts.StatusServiceUnavailable,
			shared.Error("Google sign-in is not configured on this server", shared.ErrCodeUnavailable))
	case errors.Is(err, domain.ErrGoogleMisconfigured):
		c.JSON(consts.StatusServiceUnavailable,
			shared.Error("Google sign-in is not set up correctly on this server", shared.ErrCodeUnavailable))
	case errors.Is(err, domain.ErrGoogleUnavailable):
		c.JSON(consts.StatusServiceUnavailable,
			shared.Error("Google cannot be reached right now. Try again later.", shared.ErrCodeUnavailable))
	case errors.Is(err, domain.ErrMailBusy):
		c.JSON(consts.StatusServiceUnavailable,
			shared.Error("Email cannot be sent right now. Try again later.", shared.ErrCodeUnavailable))
	case errors.Is(err, domain.ErrMailUnavailable):
		c.JSON(consts.StatusServiceUnavailable,
			shared.Error("Email is not configured on this server", shared.ErrCodeUnavailable))
	default:
		slog.Error("account request failed", "method", string(c.Method()), "path", c.FullPath(), "error", err)
		shared.SendInternalError(ctx, c, "Something went wrong. Try again.")
	}
}
