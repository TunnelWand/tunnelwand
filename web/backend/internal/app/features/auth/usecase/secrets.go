package usecase

import (
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
)

// randomToken returns 256 random bits, URL-safe. Refresh and email tokens are
// made of these; the database only ever sees their SHA-256.
func randomToken() (string, error) {
	b := make([]byte, 32)
	if _, err := rand.Read(b); err != nil {
		return "", err
	}
	return base64.RawURLEncoding.EncodeToString(b), nil
}

// tokenHash is what is stored and looked up. The tokens carry 256 bits of
// entropy, so a fast unsalted hash is enough, and looking up by hash reveals
// nothing about a guessed token through timing.
func tokenHash(token string) []byte {
	sum := sha256.Sum256([]byte(token))
	return sum[:]
}
