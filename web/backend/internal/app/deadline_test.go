package app

import (
	"context"
	"database/sql"
	"testing"
	"time"

	"github.com/cloudwego/hertz/pkg/app"
)

// deadlineSeen runs the middleware and returns how long the next handler has.
func deadlineSeen(t *testing.T, timeout time.Duration) (left time.Duration, ok bool) {
	t.Helper()
	var seen context.Context
	c := app.NewContext(0)
	c.SetHandlers(app.HandlersChain{
		deadlineMiddleware(timeout),
		func(ctx context.Context, _ *app.RequestContext) {
			seen = ctx
			deadline, has := ctx.Deadline()
			left, ok = time.Until(deadline), has
		},
	})
	c.Next(context.Background())
	if seen == nil {
		t.Fatal("the handler was not reached")
	}
	if ok && seen.Err() == nil {
		t.Error("the context was not released")
	}
	return left, ok
}

func TestRequestsHaveADeadline(t *testing.T) {
	if left, ok := deadlineSeen(t, time.Minute); !ok || left > time.Minute || left < 50*time.Second {
		t.Errorf("left = %v, %v", left, ok)
	}
	if _, ok := deadlineSeen(t, 0); ok {
		t.Error("a deadline without a timeout")
	}
}

func TestHealthReportsAnUnreachableDatabase(t *testing.T) {
	db, err := sql.Open("pgx", "postgres://nobody@127.0.0.1:1/none?sslmode=disable")
	if err != nil {
		t.Fatal(err)
	}
	defer db.Close()
	health := (&Router{db: db}).checkHealth(context.Background())
	if health["status"] != "unhealthy" || health["database"] != "ping failed" {
		t.Errorf("health = %v", health)
	}
}
