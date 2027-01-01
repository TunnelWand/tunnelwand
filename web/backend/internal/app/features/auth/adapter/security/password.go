// Package security implements password hashing and access tokens.
package security

import (
	"crypto/rand"
	"crypto/subtle"
	"encoding/base64"
	"fmt"
	"runtime"
	"strings"

	"golang.org/x/crypto/argon2"

	"tunnelwand-backend/internal/app/features/auth/usecase"
)

// argon2id parameters (OWASP's 19 MiB / 2 iterations / 1 lane profile).
const (
	argonMemoryKiB = 19 * 1024
	argonTime      = 2
	argonThreads   = 1
	argonSaltLen   = 16
	argonKeyLen    = 32
)

// PasswordHasher hashes and checks passwords with argon2id. The semaphore caps
// the memory that concurrent requests can make the server allocate.
type PasswordHasher struct {
	slots chan struct{}
	// dummy is a hash of a random password. Verifying against it makes a login
	// for an unknown email cost the same as one with a wrong password.
	dummy string
}

var _ usecase.PasswordHasher = (*PasswordHasher)(nil)

// NewPasswordHasher returns a PasswordHasher.
func NewPasswordHasher() (*PasswordHasher, error) {
	h := &PasswordHasher{slots: make(chan struct{}, max(2, runtime.NumCPU()))}
	secret := make([]byte, argonKeyLen)
	if _, err := rand.Read(secret); err != nil {
		return nil, err
	}
	var err error
	if h.dummy, err = h.Hash(base64.RawURLEncoding.EncodeToString(secret)); err != nil {
		return nil, err
	}
	return h, nil
}

func (h *PasswordHasher) derive(password string, salt []byte, time, memory uint32, threads uint8, keyLen uint32) []byte {
	h.slots <- struct{}{}
	defer func() { <-h.slots }()
	return argon2.IDKey([]byte(password), salt, time, memory, threads, keyLen)
}

// Dummy is a hash of a random password.
func (h *PasswordHasher) Dummy() string { return h.dummy }

// Hash returns the password in PHC string format.
func (h *PasswordHasher) Hash(password string) (string, error) {
	salt := make([]byte, argonSaltLen)
	if _, err := rand.Read(salt); err != nil {
		return "", err
	}
	key := h.derive(password, salt, argonTime, argonMemoryKiB, argonThreads, argonKeyLen)
	b64 := base64.RawStdEncoding
	return fmt.Sprintf("$argon2id$v=%d$m=%d,t=%d,p=%d$%s$%s",
		argon2.Version, argonMemoryKiB, argonTime, argonThreads,
		b64.EncodeToString(salt), b64.EncodeToString(key)), nil
}

// Verify reports whether password matches the PHC string, using the parameters
// stored in it, so that raising the constants keeps old hashes valid.
func (h *PasswordHasher) Verify(encoded, password string) bool {
	parts := strings.Split(encoded, "$")
	if len(parts) != 6 || parts[1] != "argon2id" {
		return false
	}
	var version int
	var memory, time uint32
	var threads uint8
	if _, err := fmt.Sscanf(parts[2], "v=%d", &version); err != nil || version != argon2.Version {
		return false
	}
	if _, err := fmt.Sscanf(parts[3], "m=%d,t=%d,p=%d", &memory, &time, &threads); err != nil || time == 0 || threads == 0 {
		return false
	}
	salt, err := base64.RawStdEncoding.DecodeString(parts[4])
	if err != nil {
		return false
	}
	want, err := base64.RawStdEncoding.DecodeString(parts[5])
	if err != nil || len(want) == 0 {
		return false
	}
	got := h.derive(password, salt, time, memory, threads, uint32(len(want)))
	return subtle.ConstantTimeCompare(got, want) == 1
}
