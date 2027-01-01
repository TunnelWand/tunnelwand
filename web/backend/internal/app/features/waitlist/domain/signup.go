// Package domain holds the waiting list's entry and its rules.
package domain

import (
	"strings"
	"time"
	"unicode"
	"unicode/utf8"

	account "tunnelwand-backend/internal/app/features/auth/domain"
)

// MaxModelRunes matches the website form's maxlength.
const MaxModelRunes = 80

// Signup is one entry of the waiting list.
type Signup struct {
	Email    string
	Computer string
	Phone    string
	// Model is the Android phone's model, empty if not given.
	Model string
}

// Validate returns s with its fields normalised, or an *account.InputError.
func (s Signup) Validate() (Signup, error) {
	email, ok := account.NormalizeEmail(s.Email)
	if !ok {
		return Signup{}, &account.InputError{Message: "Enter a valid email address"}
	}
	s.Email = email
	switch s.Computer {
	case "Windows", "Linux", "Mac":
	default:
		return Signup{}, &account.InputError{Message: "Choose your computer"}
	}
	switch s.Phone {
	case "Android", "iPhone":
	default:
		return Signup{}, &account.InputError{Message: "Choose your phone"}
	}
	s.Model = strings.TrimSpace(s.Model)
	if utf8.RuneCountInString(s.Model) > MaxModelRunes ||
		strings.ContainsFunc(s.Model, func(r rune) bool { return !unicode.IsPrint(r) }) {
		return Signup{}, &account.InputError{Message: "Enter a shorter phone model, without special characters"}
	}
	// The form hides the field for an iPhone.
	if s.Phone != "Android" {
		s.Model = ""
	}
	return s, nil
}

// Limits are the rate limits, per client IP and per email address. Neither
// window may be longer than account.MaxLimitWindow.
type Limits struct {
	IP, Email account.Limit
}

// DefaultLimits are the production limits.
func DefaultLimits() Limits {
	return Limits{
		IP:    account.Limit{Max: 10, Window: time.Hour},
		Email: account.Limit{Max: 5, Window: time.Hour},
	}
}
