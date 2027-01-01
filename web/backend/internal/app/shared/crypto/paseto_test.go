package crypto

import (
	"encoding/hex"
	"testing"

	"golang.org/x/crypto/chacha20poly1305"
)

func TestResolveSymmetricKey_ValidHex(t *testing.T) {
	key := make([]byte, chacha20poly1305.KeySize)
	for i := range key {
		key[i] = byte(i)
	}
	hexKey := hex.EncodeToString(key)

	result, err := ResolveSymmetricKey(hexKey)
	if err != nil {
		t.Fatalf("expected no error, got %v", err)
	}
	if len(result) != chacha20poly1305.KeySize {
		t.Errorf("expected %d bytes, got %d", chacha20poly1305.KeySize, len(result))
	}
	if hex.EncodeToString(result) != hexKey {
		t.Error("returned key does not match input")
	}
}

func TestResolveSymmetricKey_EmptyGeneratesRandom(t *testing.T) {
	key1, err := ResolveSymmetricKey("")
	if err != nil {
		t.Fatalf("expected no error, got %v", err)
	}
	if len(key1) != chacha20poly1305.KeySize {
		t.Errorf("expected %d bytes, got %d", chacha20poly1305.KeySize, len(key1))
	}

	key2, err := ResolveSymmetricKey("")
	if err != nil {
		t.Fatalf("expected no error, got %v", err)
	}
	if hex.EncodeToString(key1) == hex.EncodeToString(key2) {
		t.Error("expected different random keys on each call")
	}
}

func TestResolveSymmetricKey_InvalidHex(t *testing.T) {
	_, err := ResolveSymmetricKey("not-valid-hex")
	if err == nil {
		t.Error("expected error for invalid hex")
	}
}

func TestResolveSymmetricKey_WrongKeySize(t *testing.T) {
	shortKey := hex.EncodeToString(make([]byte, 16)) // 16 bytes instead of 32
	_, err := ResolveSymmetricKey(shortKey)
	if err == nil {
		t.Error("expected error for wrong key size")
	}
}
