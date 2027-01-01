package crypto

import (
	"crypto/rand"
	"encoding/hex"
	"fmt"
	"log/slog"

	"golang.org/x/crypto/chacha20poly1305"
)

// ResolveSymmetricKey decodes a hex-encoded symmetric key or generates a random one if empty.
func ResolveSymmetricKey(hexKey string) ([]byte, error) {
	if hexKey == "" {
		slog.Warn("PASETO_SYMMETRIC_KEY not set, generating random key (not suitable for production)")
		key := make([]byte, chacha20poly1305.KeySize)
		if _, err := rand.Read(key); err != nil {
			return nil, err
		}
		return key, nil
	}

	key, err := hex.DecodeString(hexKey)
	if err != nil {
		return nil, fmt.Errorf("invalid hex key: %w", err)
	}
	if len(key) != chacha20poly1305.KeySize {
		return nil, fmt.Errorf("key must be %d bytes, got %d", chacha20poly1305.KeySize, len(key))
	}
	return key, nil
}
