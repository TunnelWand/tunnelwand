package httpapi

import (
	"context"
	"encoding/json"
	"strings"

	"github.com/cloudwego/hertz/pkg/app"

	shared "tunnelwand-backend/internal/app/shared/presentation"
)

// bind reads the JSON body. Only the body is read, so that no secret can be
// taken from a query string and end up in a log.
func bind(ctx context.Context, c *app.RequestContext, v any) bool {
	if err := json.Unmarshal(c.Request.Body(), v); err != nil {
		shared.SendBadRequest(ctx, c, "Invalid request body")
		return false
	}
	return true
}

func bearerToken(c *app.RequestContext) string {
	scheme, token, ok := strings.Cut(string(c.GetHeader("Authorization")), " ")
	if !ok || !strings.EqualFold(scheme, "bearer") {
		return ""
	}
	return strings.TrimSpace(token)
}
