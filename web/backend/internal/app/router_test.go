package app

import (
	"context"
	"testing"

	"github.com/cloudwego/hertz/pkg/common/ut"
	"github.com/cloudwego/hertz/pkg/protocol/consts"
)

func TestCORSMiddleware_ExactOriginMatch(t *testing.T) {
	ctx := ut.CreateUtRequestContext(consts.MethodGet, "/api/v1/me", nil, ut.Header{Key: "Origin", Value: "https://app.example.com"})
	corsMiddleware([]string{"https://app.example.com"})(context.Background(), ctx)

	got := string(ctx.Response.Header.Get("Access-Control-Allow-Origin"))
	if got != "https://app.example.com" {
		t.Errorf("expected allowed exact origin to be echoed back, got %q", got)
	}
}

func TestCORSMiddleware_UnknownOriginNotReflected(t *testing.T) {
	ctx := ut.CreateUtRequestContext(consts.MethodGet, "/api/v1/me", nil, ut.Header{Key: "Origin", Value: "https://evil.example.com"})
	corsMiddleware([]string{"https://app.example.com"})(context.Background(), ctx)

	got := string(ctx.Response.Header.Get("Access-Control-Allow-Origin"))
	if got != "" {
		t.Errorf("expected no CORS header for a disallowed origin, got %q", got)
	}
}

func TestCORSMiddleware_EmptyAllowlistDeniesEverything(t *testing.T) {
	ctx := ut.CreateUtRequestContext(consts.MethodGet, "/api/v1/me", nil, ut.Header{Key: "Origin", Value: "https://app.example.com"})
	corsMiddleware(nil)(context.Background(), ctx)

	got := string(ctx.Response.Header.Get("Access-Control-Allow-Origin"))
	if got != "" {
		t.Errorf("expected empty allowlist to deny all origins, got %q", got)
	}
}

func TestCORSMiddleware_PortWildcardMatchesAnyPort(t *testing.T) {
	for _, origin := range []string{"http://localhost:1420", "http://localhost:5173"} {
		ctx := ut.CreateUtRequestContext(consts.MethodGet, "/api/v1/me", nil, ut.Header{Key: "Origin", Value: origin})
		corsMiddleware([]string{"http://localhost:*"})(context.Background(), ctx)

		got := string(ctx.Response.Header.Get("Access-Control-Allow-Origin"))
		if got != origin {
			t.Errorf("expected %q to match localhost wildcard, got %q", origin, got)
		}
	}
}

func TestCORSMiddleware_PortWildcardRejectsLookalikeHost(t *testing.T) {
	// "http://localhost.evil.com:1420" must NOT match "http://localhost:*".
	ctx := ut.CreateUtRequestContext(consts.MethodGet, "/api/v1/me", nil, ut.Header{Key: "Origin", Value: "http://localhost.evil.com:1420"})
	corsMiddleware([]string{"http://localhost:*"})(context.Background(), ctx)

	got := string(ctx.Response.Header.Get("Access-Control-Allow-Origin"))
	if got != "" {
		t.Errorf("expected lookalike host not to match port wildcard, got %q", got)
	}
}

func TestCORSMiddleware_PortWildcardRejectsNonNumericSuffix(t *testing.T) {
	// A non-numeric suffix after the prefix must not be treated as a port.
	ctx := ut.CreateUtRequestContext(consts.MethodGet, "/api/v1/me", nil, ut.Header{Key: "Origin", Value: "http://localhost:1420evil.com"})
	corsMiddleware([]string{"http://localhost:*"})(context.Background(), ctx)

	got := string(ctx.Response.Header.Get("Access-Control-Allow-Origin"))
	if got != "" {
		t.Errorf("expected non-numeric port suffix not to match, got %q", got)
	}
}

func TestCORSMiddleware_ExplicitWildcardAllowsAnyOrigin(t *testing.T) {
	ctx := ut.CreateUtRequestContext(consts.MethodGet, "/api/v1/me", nil, ut.Header{Key: "Origin", Value: "https://anything.example.com"})
	corsMiddleware([]string{"*"})(context.Background(), ctx)

	got := string(ctx.Response.Header.Get("Access-Control-Allow-Origin"))
	if got != "https://anything.example.com" {
		t.Errorf("expected explicit wildcard entry to allow any origin, got %q", got)
	}
}

func TestCORSMiddleware_PreflightNoContentEvenWhenDenied(t *testing.T) {
	ctx := ut.CreateUtRequestContext(consts.MethodOptions, "/api/v1/me", nil, ut.Header{Key: "Origin", Value: "https://evil.example.com"})
	corsMiddleware([]string{"https://app.example.com"})(context.Background(), ctx)

	if ctx.Response.StatusCode() != consts.StatusNoContent {
		t.Errorf("expected preflight to still get 204, got %d", ctx.Response.StatusCode())
	}
	if got := string(ctx.Response.Header.Get("Access-Control-Allow-Origin")); got != "" {
		t.Errorf("expected no ACAO header on a denied preflight, got %q", got)
	}
}
