package observability

import (
	"bytes"
	"log/slog"
	"strings"
	"testing"
)

func TestInitSentry_EmptyDSNDisabled(t *testing.T) {
	flush, err := InitSentry(SentryOptions{})
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if flush == nil {
		t.Fatal("expected non-nil no-op flush")
	}
	flush() // must not panic
}

func TestInitSentry_InvalidDSN(t *testing.T) {
	flush, err := InitSentry(SentryOptions{DSN: "not-a-valid-dsn"})
	if err == nil {
		t.Fatal("expected error for invalid DSN")
	}
	if flush == nil {
		t.Fatal("expected non-nil flush even on error")
	}
	flush()
}

// A panic recovered from a goroutine must be logged before it is re-raised so
// it is visible in the application log as well as in Sentry.
func TestRecoverAndReport_LogsPanicAndRepanics(t *testing.T) {
	var buf bytes.Buffer
	log := slog.New(slog.NewJSONHandler(&buf, nil))

	func() {
		defer func() {
			if r := recover(); r == nil {
				t.Fatal("expected panic to be re-raised")
			}
		}()
		defer RecoverAndReport(log)
		panic("boom")
	}()

	out := buf.String()
	if !strings.Contains(out, "goroutine panicked") {
		t.Errorf("expected panic message in log, got %q", out)
	}
	if !strings.Contains(out, `"error":"panic: boom"`) {
		t.Errorf("expected panic error in log, got %q", out)
	}
	if !strings.Contains(out, `"stack":`) {
		t.Errorf("expected stack trace in log, got %q", out)
	}
}
