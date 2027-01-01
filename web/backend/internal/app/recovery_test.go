package app

import (
	"context"
	"database/sql"
	"encoding/json"
	"net/http"
	"strings"
	"testing"
	"time"

	"github.com/cloudwego/hertz/pkg/app"
	"github.com/cloudwego/hertz/pkg/common/ut"

	"tunnelwand-backend/internal/config"
)

// A route added to the real router panics, which shows both that recovery is
// wired in and what it answers.
func TestPanicIsAnsweredWithTheErrorEnvelope(t *testing.T) {
	// Never connected to.
	db, err := sql.Open("pgx", "postgres://nobody@127.0.0.1:1/none?sslmode=disable")
	if err != nil {
		t.Fatal(err)
	}
	defer db.Close()
	r, err := NewRouter(db, &config.Config{
		Auth: config.AuthConfig{AccessTokenTTL: time.Minute, RefreshTokenTTL: time.Hour},
	}, Options{})
	if err != nil {
		t.Fatal(err)
	}
	defer r.auth.Close(context.Background())
	r.server.GET("/panic", func(context.Context, *app.RequestContext) { panic("secret detail") })

	res := ut.PerformRequest(r.server.Engine, http.MethodGet, "/panic", nil).Result()
	var body struct {
		Status, Message string
		Data            struct {
			Code string `json:"error_code"`
		}
	}
	if err := json.Unmarshal(res.Body(), &body); err != nil {
		t.Fatalf("status %d, body %q: %v", res.StatusCode(), res.Body(), err)
	}
	if res.StatusCode() != http.StatusInternalServerError || body.Status != "error" ||
		body.Data.Code != "INTERNAL_ERROR" || strings.Contains(string(res.Body()), "secret") {
		t.Errorf("status %d, body %s", res.StatusCode(), res.Body())
	}
}
