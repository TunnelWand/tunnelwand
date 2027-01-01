package config

import (
	"strings"
	"testing"
	"time"
)

func TestLoadRejectsUnreadableSettings(t *testing.T) {
	for key, value := range map[string]string{
		"REFRESH_TOKEN_TTL": "30d",
		"ACCESS_TOKEN_TTL":  "900",
		"SMTP_PORT":         "submission",
		"SMTP_USE_TLS":      "yes",
		"DB_MAX_OPEN_CONNS": "ten",
		"AUTO_MIGRATE":      "off",
	} {
		t.Run(key, func(t *testing.T) {
			t.Setenv("APP_ENV", envDevelopment)
			t.Setenv(key, value)
			_, err := Load()
			if err == nil || !strings.Contains(err.Error(), key) {
				t.Fatalf("Load with %s=%q: err = %v", key, value, err)
			}
			if strings.Contains(err.Error(), value) {
				t.Errorf("the error quotes the value: %v", err)
			}
		})
	}
}

func TestEnvReader(t *testing.T) {
	var env envReader
	t.Setenv("TW_EMPTY", "")
	t.Setenv("TW_SET", "2m")
	if env.duration("TW_EMPTY", time.Hour) != time.Hour || env.duration("TW_SET", time.Hour) != 2*time.Minute {
		t.Error("wrong value")
	}
	if len(env.errs) != 0 {
		t.Errorf("errs = %v", env.errs)
	}
}
