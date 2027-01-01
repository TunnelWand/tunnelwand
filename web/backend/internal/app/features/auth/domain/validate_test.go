package domain

import (
	"reflect"
	"strings"
	"testing"
)

func TestNormalizeEmail(t *testing.T) {
	for in, want := range map[string]string{" A@Example.COM ": "a@example.com", "a+b@x.io": "a+b@x.io"} {
		if got, ok := NormalizeEmail(in); !ok || got != want {
			t.Errorf("NormalizeEmail(%q) = %q, %v", in, got, ok)
		}
	}
	for _, in := range []string{
		"", "a", "a@", "@b.com", "a b@c.com", "<a@b.com>", "Name <a@b.com>", "a@b.com, c@d.com",
		"a@b.com\x00", strings.Repeat("a", 250) + "@b.com",
	} {
		if _, ok := NormalizeEmail(in); ok {
			t.Errorf("NormalizeEmail(%q) accepted", in)
		}
	}
}

// Counters are purged after MaxLimitWindow, which must cover every window.
func TestLimitWindowsAreCovered(t *testing.T) {
	limits := reflect.ValueOf(DefaultLimits())
	for i := range limits.NumField() {
		name := limits.Type().Field(i).Name
		l := limits.Field(i).Interface().(Limit)
		if l.Max <= 0 || l.Window <= 0 || l.Window > MaxLimitWindow {
			t.Errorf("%s = %+v", name, l)
		}
	}
}
