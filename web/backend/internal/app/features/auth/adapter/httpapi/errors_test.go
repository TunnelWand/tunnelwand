package httpapi

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"go/ast"
	"go/parser"
	"go/token"
	"strings"
	"testing"
	"time"

	"github.com/cloudwego/hertz/pkg/app"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

type answer struct {
	status int
	code   string
}

var answers = map[string]struct {
	err  error
	want answer
}{
	"ErrEmailTaken":          {domain.ErrEmailTaken, answer{409, "CONFLICT"}},
	"ErrUsernameTaken":       {domain.ErrUsernameTaken, answer{409, "CONFLICT"}},
	"ErrInvalidCredentials":  {domain.ErrInvalidCredentials, answer{401, "UNAUTHORIZED"}},
	"ErrWrongPassword":       {domain.ErrWrongPassword, answer{403, "FORBIDDEN"}},
	"ErrUnauthenticated":     {domain.ErrUnauthenticated, answer{401, "UNAUTHORIZED"}},
	"ErrInvalidRefreshToken": {domain.ErrInvalidRefreshToken, answer{401, "UNAUTHORIZED"}},
	"ErrRefreshTokenReused":  {domain.ErrRefreshTokenReused, answer{401, "UNAUTHORIZED"}},
	"ErrInvalidEmailToken":   {domain.ErrInvalidEmailToken, answer{400, "BAD_REQUEST"}},
	"ErrSessionNotFound":     {domain.ErrSessionNotFound, answer{404, "NOT_FOUND"}},
	"ErrMailUnavailable":     {domain.ErrMailUnavailable, answer{503, "SERVICE_UNAVAILABLE"}},
	"ErrMailBusy":            {domain.ErrMailBusy, answer{503, "SERVICE_UNAVAILABLE"}},
	"ErrVerifyNeedsPassword": {domain.ErrVerifyNeedsPassword, answer{403, "FORBIDDEN"}},
	"ErrGoogleNotConfigured": {domain.ErrGoogleNotConfigured, answer{503, "SERVICE_UNAVAILABLE"}},
	"ErrGoogleMisconfigured": {domain.ErrGoogleMisconfigured, answer{503, "SERVICE_UNAVAILABLE"}},
	"ErrGoogleUnavailable":   {domain.ErrGoogleUnavailable, answer{503, "SERVICE_UNAVAILABLE"}},
	"ErrGoogleToken":         {domain.ErrGoogleToken, answer{401, "UNAUTHORIZED"}},
	"ErrGoogleEmail":         {domain.ErrGoogleEmail, answer{403, "FORBIDDEN"}},
	"ErrGoogleLink":          {domain.ErrGoogleLink, answer{409, "CONFLICT"}},
	"ErrGoogleConfirm":       {domain.ErrGoogleConfirm, answer{403, "FORBIDDEN"}},
	"ErrNoPassword":          {domain.ErrNoPassword, answer{403, "FORBIDDEN"}},
	"ErrGoogleLinkFailed":    {domain.ErrGoogleLinkFailed, answer{403, "FORBIDDEN"}},
	"ErrGoogleOtherEmail":    {domain.ErrGoogleOtherEmail, answer{403, "FORBIDDEN"}},
	"ErrGoogleAlreadyLinked": {domain.ErrGoogleAlreadyLinked, answer{409, "CONFLICT"}},
	"ErrEmailUnverified":     {domain.ErrEmailUnverified, answer{403, "FORBIDDEN"}},
}

func respond(err error) (*app.RequestContext, answer, string) {
	c := app.NewContext(0)
	fail(context.Background(), c, err)
	var body struct {
		Message string `json:"message"`
		Data    struct {
			Code string `json:"error_code"`
		} `json:"data"`
	}
	_ = json.Unmarshal(c.Response.Body(), &body)
	return c, answer{c.Response.StatusCode(), body.Data.Code}, body.Message
}

// Errors arrive wrapped, and what they are wrapped in must not be sent.
func TestFailAnswersEachError(t *testing.T) {
	for name, tc := range answers {
		_, got, message := respond(fmt.Errorf("internal detail: %w", tc.err))
		if got != tc.want {
			t.Errorf("%s: %+v, want %+v", name, got, tc.want)
		}
		if strings.Contains(message, "internal detail") {
			t.Errorf("%s: message leaks %q", name, message)
		}
	}
}

// A new domain error without an answer here would be sent as a 500.
func TestEveryDomainErrorHasAnAnswer(t *testing.T) {
	file, err := parser.ParseFile(token.NewFileSet(), "../../domain/errors.go", nil, 0)
	if err != nil {
		t.Fatal(err)
	}
	found := 0
	ast.Inspect(file, func(n ast.Node) bool {
		spec, ok := n.(*ast.ValueSpec)
		if !ok {
			return true
		}
		for _, name := range spec.Names {
			found++
			// ErrAccountChanged is retried or translated inside the use cases.
			if _, ok := answers[name.Name]; !ok && name.Name != "ErrAccountChanged" {
				t.Errorf("%s is not answered", name.Name)
			}
		}
		return true
	})
	if found < len(answers) {
		t.Errorf("found %d errors", found)
	}
}

func TestFailHidesUnexpectedErrors(t *testing.T) {
	for _, err := range []error{
		errors.New(`ERROR: relation "auth_users" does not exist (SQLSTATE 42P01)`),
		context.DeadlineExceeded,
		domain.ErrAccountChanged,
	} {
		c, got, message := respond(err)
		if got != (answer{500, "INTERNAL_ERROR"}) || message != "Something went wrong. Try again." {
			t.Errorf("%v: %+v %q", err, got, message)
		}
		if strings.Contains(string(c.Response.Body()), "auth_users") {
			t.Errorf("body leaks: %s", c.Response.Body())
		}
	}
}

func TestFailAnswersRequestErrors(t *testing.T) {
	_, got, message := respond(&domain.InputError{Message: "Unknown platform"})
	if got != (answer{400, "BAD_REQUEST"}) || message != "Unknown platform" {
		t.Errorf("input: %+v %q", got, message)
	}
	c, got, _ := respond(&domain.RateLimitError{RetryAfter: 1500 * time.Millisecond})
	if got != (answer{429, "RATE_LIMIT_EXCEEDED"}) || c.Response.Header.Get("Retry-After") != "2" {
		t.Errorf("limit: %+v, Retry-After %q", got, c.Response.Header.Get("Retry-After"))
	}
}
