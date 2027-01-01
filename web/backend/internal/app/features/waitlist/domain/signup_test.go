package domain

import (
	"strings"
	"testing"

	account "tunnelwand-backend/internal/app/features/auth/domain"
)

func TestValidate(t *testing.T) {
	valid := Signup{Email: "  Ada@Example.COM ", Computer: "Linux", Phone: "Android", Model: " Pixel 8 "}
	got, err := valid.Validate()
	if want := (Signup{"ada@example.com", "Linux", "Android", "Pixel 8"}); err != nil || got != want {
		t.Fatalf("got %+v, %v; want %+v", got, err, want)
	}

	iphone := valid
	iphone.Phone = "iPhone"
	if got, err := iphone.Validate(); err != nil || got.Model != "" {
		t.Errorf("an iPhone keeps no model: %+v, %v", got, err)
	}
	longest := valid
	longest.Model = strings.Repeat("é", MaxModelRunes)
	if _, err := longest.Validate(); err != nil {
		t.Errorf("a model of %d runes: %v", MaxModelRunes, err)
	}

	for name, change := range map[string]func(*Signup){
		"no email":         func(s *Signup) { s.Email = "" },
		"not an address":   func(s *Signup) { s.Email = "ada" },
		"display name":     func(s *Signup) { s.Email = "Ada <ada@example.com>" },
		"long email":       func(s *Signup) { s.Email = strings.Repeat("a", 250) + "@x.io" },
		"no computer":      func(s *Signup) { s.Computer = "" },
		"other computer":   func(s *Signup) { s.Computer = "linux" },
		"no phone":         func(s *Signup) { s.Phone = "" },
		"other phone":      func(s *Signup) { s.Phone = "Nokia" },
		"long model":       func(s *Signup) { s.Model = strings.Repeat("a", MaxModelRunes+1) },
		"control in model": func(s *Signup) { s.Model = "a\x00b" },
		"newline in model": func(s *Signup) { s.Model = "a\nb" },
	} {
		s := valid
		change(&s)
		if _, err := s.Validate(); err == nil {
			t.Errorf("%s: accepted", name)
		}
	}
}

// Longer windows would be cut short by auth's purge of the shared counters.
func TestLimitWindowsOutliveNoPurge(t *testing.T) {
	l := DefaultLimits()
	if l.IP.Window > account.MaxLimitWindow || l.Email.Window > account.MaxLimitWindow {
		t.Errorf("a window is longer than %s", account.MaxLimitWindow)
	}
}
