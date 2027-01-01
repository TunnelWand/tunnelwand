package domain

import (
	"fmt"
	"net/mail"
	"regexp"
	"strings"
	"unicode"
	"unicode/utf8"
)

const (
	minPasswordRunes = 8
	// MaxPasswordBytes bounds what is ever hashed.
	MaxPasswordBytes = 256
	maxEmailBytes    = 254
)

var usernamePattern = regexp.MustCompile(`^[A-Za-z0-9_.-]{3,32}$`)

// NormalizeEmail lower-cases a bare address and reports whether it is one.
func NormalizeEmail(raw string) (string, bool) {
	email := strings.ToLower(strings.TrimSpace(raw))
	if len(email) > maxEmailBytes || strings.ContainsFunc(email, func(r rune) bool {
		return unicode.IsSpace(r) || unicode.IsControl(r)
	}) {
		return email, false
	}
	addr, err := mail.ParseAddress(email)
	return email, err == nil && addr.Address == email
}

// CheckUsername accepts an already trimmed username.
func CheckUsername(username string) error {
	if !usernamePattern.MatchString(username) {
		return &InputError{"Username must be 3 to 32 letters, numbers, dots, dashes or underscores"}
	}
	return nil
}

// CheckNewPassword accepts a password that is about to be set.
func CheckNewPassword(password string) error {
	if utf8.RuneCountInString(password) < minPasswordRunes {
		return &InputError{fmt.Sprintf("Password must be at least %d characters", minPasswordRunes)}
	}
	if len(password) > MaxPasswordBytes {
		return &InputError{fmt.Sprintf("Password must be at most %d bytes", MaxPasswordBytes)}
	}
	return nil
}

// NormalizePlatform returns the platform a client named, desktop if none.
func NormalizePlatform(raw string) (string, error) {
	switch p := strings.ToLower(strings.TrimSpace(raw)); p {
	case "":
		return "desktop", nil
	case "desktop", "android", "ios", "web":
		return p, nil
	default:
		return "", &InputError{"Unknown platform"}
	}
}
