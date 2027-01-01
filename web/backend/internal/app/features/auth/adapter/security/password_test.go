package security

import (
	"strings"
	"testing"
)

func TestPasswordHasher(t *testing.T) {
	h, err := NewPasswordHasher()
	if err != nil {
		t.Fatal(err)
	}
	first, err := h.Hash("correct horse")
	if err != nil {
		t.Fatal(err)
	}
	second, err := h.Hash("correct horse")
	if err != nil {
		t.Fatal(err)
	}
	if first == second {
		t.Error("two hashes of one password are equal: no salt")
	}
	if !h.Verify(first, "correct horse") || !h.Verify(second, "correct horse") {
		t.Error("right password rejected")
	}
	if h.Verify(first, "correct horsf") || h.Verify(first, "") {
		t.Error("wrong password accepted")
	}
	if h.Verify(h.dummy, "correct horse") {
		t.Error("dummy hash matched")
	}
	for _, bad := range []string{
		"", "plain", "$2a$10$abcdefghijklmnopqrstuv",
		strings.Replace(first, "argon2id", "argon2i", 1),
		strings.Replace(first, "t=2", "t=0", 1),
		first[:strings.LastIndex(first, "$")+1],
	} {
		if h.Verify(bad, "correct horse") {
			t.Errorf("malformed hash %q accepted", bad)
		}
	}
}
