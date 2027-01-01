package httpapi

import (
	"bytes"
	"net/http"
	"testing"

	"github.com/cloudwego/hertz/pkg/common/config"
	"github.com/cloudwego/hertz/pkg/common/ut"
	"github.com/cloudwego/hertz/pkg/route"

	"tunnelwand-backend/internal/clientip"
)

// A body that cannot be read is refused before the service is called: there is
// none here, so reaching it would panic.
func TestMalformedBodyIsRefused(t *testing.T) {
	engine := route.NewEngine(config.NewOptions(nil))
	Register(engine.Group("/api/v1"), nil, clientip.TrustedProxies{})
	for _, path := range []string{
		"/auth/signup", "/auth/login", "/auth/refresh", "/auth/logout", "/auth/forgot-password",
		"/auth/reset-password", "/auth/verify-email", "/auth/social/google/nonce", "/auth/social/google",
	} {
		for _, body := range []string{"{", `"text"`, `{"password": 1, "email": 1, "nonce": 1, "token": 1}`} {
			res := ut.PerformRequest(engine, http.MethodPost, "/api/v1"+path,
				&ut.Body{Body: bytes.NewBufferString(body), Len: len(body)}).Result()
			if res.StatusCode() != http.StatusBadRequest {
				t.Errorf("%s with %s: status %d", path, body, res.StatusCode())
			}
		}
	}
}

func TestProtectedRoutesNeedABearerToken(t *testing.T) {
	engine := route.NewEngine(config.NewOptions(nil))
	Register(engine.Group("/api/v1"), nil, clientip.TrustedProxies{})
	for _, header := range []string{"", "Bearer", "Bearer   ", "Basic dXNlcg=="} {
		res := ut.PerformRequest(engine, http.MethodGet, "/api/v1/me", nil,
			ut.Header{Key: "Authorization", Value: header}).Result()
		if res.StatusCode() != http.StatusUnauthorized {
			t.Errorf("%q: status %d", header, res.StatusCode())
		}
	}
}
