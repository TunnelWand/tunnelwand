package main

import (
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestLoadEnvFile(t *testing.T) {
	dir := t.TempDir()
	write := func(name, content string) string {
		t.Helper()
		path := filepath.Join(dir, name)
		if err := os.WriteFile(path, []byte(content), 0o600); err != nil {
			t.Fatal(err)
		}
		return path
	}

	if err := loadEnvFile(filepath.Join(dir, "absent")); err != nil {
		t.Errorf("a missing file is allowed: %v", err)
	}

	t.Setenv("TW_LOAD_ENV_TEST", "")
	os.Unsetenv("TW_LOAD_ENV_TEST") // restored by Setenv's cleanup
	if err := loadEnvFile(write("good", "TW_LOAD_ENV_TEST=yes\n")); err != nil || os.Getenv("TW_LOAD_ENV_TEST") != "yes" {
		t.Errorf("err = %v, value %q", err, os.Getenv("TW_LOAD_ENV_TEST"))
	}

	err := loadEnvFile(write("bad", "TW_A=1\nhunter2 secret\n"))
	if err == nil {
		t.Fatal("a malformed file was ignored")
	}
	if strings.Contains(err.Error(), "hunter2") {
		t.Errorf("the error quotes the file: %v", err)
	}

	if err := loadEnvFile(dir); err == nil {
		t.Error("an unreadable file was ignored")
	}
}
