package httpapi

import (
	"context"
	"embed"

	"github.com/cloudwego/hertz/pkg/app"
	"github.com/cloudwego/hertz/pkg/protocol/consts"
	"github.com/cloudwego/hertz/pkg/route"
)

//go:embed web
var pageFiles embed.FS

// pagePolicy allows the pages their own script and stylesheet and calls to this
// server, and nothing else.
const pagePolicy = "default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'self'; " +
	"base-uri 'none'; form-action 'none'; frame-ancestors 'none'"

// RegisterPages mounts the two pages that emailed links open, which read the
// token from the URL fragment and post it in a request body, and the page that
// asks for a reset link.
func RegisterPages(r *route.RouterGroup) {
	serve := func(path, file, contentType string) {
		body, err := pageFiles.ReadFile("web/" + file)
		if err != nil {
			panic(err) // embedded at build time
		}
		r.GET(path, func(_ context.Context, c *app.RequestContext) {
			c.Header("Content-Security-Policy", pagePolicy)
			c.Header("Referrer-Policy", "no-referrer")
			c.Header("X-Content-Type-Options", "nosniff")
			c.Header("Cache-Control", "no-store")
			c.Data(consts.StatusOK, contentType, body)
		})
	}
	serve("/forgot-password", "forgot-password.html", "text/html; charset=utf-8")
	serve("/reset-password", "reset-password.html", "text/html; charset=utf-8")
	serve("/verify-email", "verify-email.html", "text/html; charset=utf-8")
	serve("/account.js", "account.js", "text/javascript; charset=utf-8")
	serve("/account.css", "account.css", "text/css; charset=utf-8")
}
