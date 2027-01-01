package app

import (
	"context"
	"database/sql"
	"fmt"
	"log/slog"
	"net"
	"strings"
	"time"

	"github.com/cloudwego/hertz/pkg/app"
	"github.com/cloudwego/hertz/pkg/app/middlewares/server/recovery"
	"github.com/cloudwego/hertz/pkg/app/server"
	hertzconfig "github.com/cloudwego/hertz/pkg/common/config"
	"github.com/cloudwego/hertz/pkg/common/utils"
	"github.com/cloudwego/hertz/pkg/protocol/consts"

	"tunnelwand-backend/internal/app/features/auth/adapter/httpapi"
	"tunnelwand-backend/internal/app/features/auth/domain"
	"tunnelwand-backend/internal/app/features/auth/usecase"
	waitlistapi "tunnelwand-backend/internal/app/features/waitlist/adapter/httpapi"
	waitlistdomain "tunnelwand-backend/internal/app/features/waitlist/domain"
	shared "tunnelwand-backend/internal/app/shared/presentation"
	"tunnelwand-backend/internal/config"
	"tunnelwand-backend/internal/mail"
)

// maxBodyBytes is far above any request this API accepts.
const maxBodyBytes = 64 << 10

// healthTimeout bounds the database ping of /health.
const healthTimeout = 5 * time.Second

type Router struct {
	server *server.Hertz
	db     *sql.DB
	auth   *usecase.Service
}

// Options replace parts of the router. The zero value is what production uses.
type Options struct {
	// Mailer replaces the SMTP mailer built from the configuration.
	Mailer mail.Mailer
	// Limits replaces domain.DefaultLimits.
	Limits *domain.Limits
	// WaitlistLimits replaces the waiting list's DefaultLimits.
	WaitlistLimits *waitlistdomain.Limits
	// Now replaces the clock.
	Now func() time.Time
	// Listener is used instead of the configured host and port.
	Listener net.Listener
	// GoogleCertsURL and GoogleTokenURL replace Google's endpoints in tests.
	GoogleCertsURL string
	GoogleTokenURL string
}

// NewRouter builds the server. The database must already be migrated.
func NewRouter(db *sql.DB, cfg *config.Config, opts Options) (*Router, error) {
	authService, err := newAuthService(db, cfg, opts)
	if err != nil {
		return nil, err
	}
	waitlistService, err := newWaitlistService(db, cfg, opts)
	if err != nil {
		return nil, err
	}

	serverOptions := []hertzconfig.Option{
		server.WithHostPorts(fmt.Sprintf("%s:%s", cfg.Server.Host, cfg.Server.Port)),
		server.WithExitWaitTime(5 * time.Second),
		server.WithReadTimeout(cfg.Server.ReadTimeout),
		server.WithWriteTimeout(cfg.Server.WriteTimeout),
		server.WithIdleTimeout(cfg.Server.IdleTimeout),
		server.WithMaxRequestBodySize(maxBodyBytes),
	}
	if opts.Listener != nil {
		serverOptions = append(serverOptions, server.WithListener(opts.Listener))
	}
	h := server.New(serverOptions...)
	h.Use(recoveryMiddleware())
	h.SetClientIPFunc(cfg.TrustedProxies.FromRequest)

	r := &Router{server: h, db: db, auth: authService}

	// The waiting list is called by the website, everything else by the apps,
	// and neither list of origins opens the other's routes.
	h.Use(pathMiddleware(waitlistapi.SignupPath,
		corsPolicy(cfg.CORS.WaitlistOrigins, "POST,OPTIONS", "Content-Type"),
		corsMiddleware(cfg.CORS.AllowedOrigins)))
	// An answer later than the write timeout cannot be delivered, so the work
	// for it, and the database connection it holds, is given up then.
	h.Use(deadlineMiddleware(cfg.Server.WriteTimeout))
	h.GET("/health", func(ctx context.Context, c *app.RequestContext) {
		health := r.checkHealth(ctx)
		statusCode := consts.StatusOK
		if health["status"] != "healthy" {
			statusCode = consts.StatusServiceUnavailable
		}
		c.JSON(statusCode, health)
	})
	h.GET("/ping", func(ctx context.Context, c *app.RequestContext) {
		c.JSON(consts.StatusOK, utils.H{"message": "pong"})
	})
	httpapi.Register(h.Group("/api/v1"), authService, cfg.TrustedProxies)
	httpapi.RegisterPages(h.Group(""))
	waitlistapi.Register(h, waitlistService, cfg.TrustedProxies)

	return r, nil
}

// recoveryMiddleware answers a panicking handler with the API's error envelope.
func recoveryMiddleware() app.HandlerFunc {
	return recovery.Recovery(recovery.WithRecoveryHandler(
		func(_ context.Context, c *app.RequestContext, cause any, stack []byte) {
			// Only the type: the value may hold what the request carried.
			slog.Error("request panicked", "method", string(c.Method()), "path", c.FullPath(),
				"type", fmt.Sprintf("%T", cause), "stack", string(stack))
			c.AbortWithStatusJSON(consts.StatusInternalServerError,
				shared.Error("Something went wrong. Try again.", shared.ErrCodeInternalError))
		}))
}

// pathMiddleware runs at for requests to path, and otherwise for the rest. It
// goes by the request's path, as a preflight matches no route.
func pathMiddleware(path string, at, otherwise app.HandlerFunc) app.HandlerFunc {
	return func(ctx context.Context, c *app.RequestContext) {
		if string(c.Path()) == path {
			at(ctx, c)
			return
		}
		otherwise(ctx, c)
	}
}

// corsMiddleware is the policy of the account API, which the apps call.
func corsMiddleware(allowedOrigins []string) app.HandlerFunc {
	return corsPolicy(allowedOrigins, "GET,POST,PUT,PATCH,DELETE,OPTIONS", strings.Join([]string{
		"Accept",
		"Authorization",
		"Content-Type",
		"X-Requested-With",
	}, ", "))
}

// corsPolicy only ever echoes back an Origin that matches an entry in
// allowedOrigins — it never reflects an arbitrary Origin header. Each entry
// is either an exact origin ("https://app.example.com"), a host with a
// wildcard port ("http://localhost:*", matching any all-digit port on that
// scheme+host), or the literal "*" allowing any origin (opt-in only, never a
// default — see config.CORSConfig). An empty allowedOrigins list denies all
// cross-origin requests: no Access-Control-Allow-Origin header is sent, and
// preflight requests still get a plain 204 with no CORS headers attached, so
// the browser blocks the follow-up request. Credentials are never allowed.
func corsPolicy(allowedOrigins []string, methods, headers string) app.HandlerFunc {
	allowAny := false
	exact := make(map[string]struct{}, len(allowedOrigins))
	var portWildcardPrefixes []string
	for _, o := range allowedOrigins {
		switch {
		case o == "*":
			allowAny = true
		case strings.HasSuffix(o, ":*"):
			portWildcardPrefixes = append(portWildcardPrefixes, strings.TrimSuffix(o, "*"))
		default:
			exact[o] = struct{}{}
		}
	}

	isAllowedOrigin := func(origin string) bool {
		if origin == "" {
			return false
		}
		if allowAny {
			return true
		}
		if _, ok := exact[origin]; ok {
			return true
		}
		for _, prefix := range portWildcardPrefixes {
			if rest, ok := strings.CutPrefix(origin, prefix); ok && rest != "" && isAllDigits(rest) {
				return true
			}
		}
		return false
	}

	return func(ctx context.Context, c *app.RequestContext) {
		origin := string(c.GetHeader("Origin"))
		if isAllowedOrigin(origin) {
			c.Header("Access-Control-Allow-Origin", origin)
			c.Header("Vary", "Origin")

			c.Header("Access-Control-Allow-Methods", methods)
			c.Header("Access-Control-Allow-Headers", headers)
			c.Header("Access-Control-Max-Age", "86400")
		}

		if string(c.Method()) == consts.MethodOptions {
			c.AbortWithStatus(consts.StatusNoContent)
			return
		}

		c.Next(ctx)
	}
}

// deadlineMiddleware cancels the context of a request that runs longer than
// timeout. Hertz does not do that itself, so a stuck query would keep its
// connection for ever. Zero or less sets no deadline.
func deadlineMiddleware(timeout time.Duration) app.HandlerFunc {
	return func(ctx context.Context, c *app.RequestContext) {
		if timeout > 0 {
			var cancel context.CancelFunc
			ctx, cancel = context.WithTimeout(ctx, timeout)
			defer cancel()
		}
		c.Next(ctx)
	}
}

func isAllDigits(s string) bool {
	for _, r := range s {
		if r < '0' || r > '9' {
			return false
		}
	}
	return true
}

// Run serves until Shutdown. Signals are the caller's business.
func (r *Router) Run() error {
	return r.server.Run()
}

// Shutdown stops accepting requests, then finishes queued email.
func (r *Router) Shutdown(ctx context.Context) error {
	err := r.server.Shutdown(ctx)
	r.auth.Close(ctx)
	return err
}

// FlushMail waits until queued email has been handed to the mailer.
func (r *Router) FlushMail() {
	r.auth.Flush()
}

func (r *Router) checkHealth(ctx context.Context) utils.H {
	health := utils.H{
		"status":    "healthy",
		"timestamp": time.Now().UTC().Format(time.RFC3339),
		"service":   "tunnelwand-backend",
	}

	ctx, cancel := context.WithTimeout(ctx, healthTimeout)
	defer cancel()
	if err := r.db.PingContext(ctx); err != nil {
		health["status"] = "unhealthy"
		health["database"] = "ping failed"
		return health
	}

	health["database"] = "healthy"
	return health
}
