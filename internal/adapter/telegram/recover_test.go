package telegram

import (
	"context"
	"errors"
	"log/slog"
	"runtime"
	"strings"
	"sync"
	"testing"

	tele "gopkg.in/telebot.v4"
)

// recordingHandler keeps every slog record for assertions.
type recordingHandler struct {
	mu      sync.Mutex
	records []slog.Record
}

func (h *recordingHandler) Enabled(context.Context, slog.Level) bool { return true }
func (h *recordingHandler) WithAttrs([]slog.Attr) slog.Handler       { return h }
func (h *recordingHandler) WithGroup(string) slog.Handler            { return h }

func (h *recordingHandler) Handle(_ context.Context, r slog.Record) error {
	h.mu.Lock()
	defer h.mu.Unlock()
	h.records = append(h.records, r)
	return nil
}

func (h *recordingHandler) only(t *testing.T) slog.Record {
	t.Helper()
	h.mu.Lock()
	defer h.mu.Unlock()
	if len(h.records) != 1 {
		t.Fatalf("expected 1 log record, got %d", len(h.records))
	}
	return h.records[0]
}

func attrs(r slog.Record) map[string]slog.Value {
	m := map[string]slog.Value{}
	r.Attrs(func(a slog.Attr) bool {
		m[a.Key] = a.Value
		return true
	})
	return m
}

func newTestContext(t *testing.T) tele.Context {
	t.Helper()
	b, err := tele.NewBot(tele.Settings{Offline: true})
	if err != nil {
		t.Fatalf("new bot: %v", err)
	}
	return b.NewContext(tele.Update{Message: &tele.Message{
		Sender: &tele.User{ID: 42, Username: "alice"},
		Chat:   &tele.Chat{ID: 42},
		Text:   "https://example.com",
	}})
}

func TestRecoverMiddleware_ReportsPanicAndKeepsBotAlive(t *testing.T) {
	rec := &recordingHandler{}
	handler := recoverMiddleware(slog.New(rec))(func(tele.Context) error {
		panic("boom")
	})

	if err := handler(newTestContext(t)); err != nil {
		t.Fatalf("recovered handler returned %v, want nil", err)
	}

	r := rec.only(t)
	if r.Level != slog.LevelError || r.Message != "handler panicked" {
		t.Fatalf("got %v %q, want ERROR \"handler panicked\"", r.Level, r.Message)
	}
	a := attrs(r)
	if err, ok := a["error"].Any().(error); !ok || !strings.Contains(err.Error(), "boom") {
		t.Errorf("error attr = %v, want an error mentioning the panic value", a["error"])
	}
	if !strings.Contains(a["stack"].String(), "recover_test.go") {
		t.Errorf("stack attr does not point at the panicking code: %q", a["stack"].String())
	}
	if a["user_id"].Int64() != 42 {
		t.Errorf("user_id attr = %v, want 42", a["user_id"])
	}
}

func TestRecoverMiddleware_PassesThroughErrors(t *testing.T) {
	rec := &recordingHandler{}
	want := errors.New("plain error")
	handler := recoverMiddleware(slog.New(rec))(func(tele.Context) error { return want })

	if got := handler(newTestContext(t)); !errors.Is(got, want) {
		t.Fatalf("got %v, want %v", got, want)
	}
	if len(rec.records) != 0 {
		t.Errorf("expected no log records, got %d", len(rec.records))
	}
}

func TestHandlerErrorLogger(t *testing.T) {
	tests := []struct {
		name      string
		err       error
		wantLevel slog.Level
	}{
		{name: "user blocked the bot", err: tele.ErrBlockedByUser, wantLevel: slog.LevelWarn},
		{name: "user is deactivated", err: tele.ErrUserIsDeactivated, wantLevel: slog.LevelWarn},
		{name: "bot kicked from group", err: tele.ErrKickedFromGroup, wantLevel: slog.LevelWarn},
		{name: "unexpected error", err: errors.New("telegram: internal server error"), wantLevel: slog.LevelError},
	}

	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			rec := &recordingHandler{}
			handlerErrorLogger(slog.New(rec))(tt.err, newTestContext(t))

			r := rec.only(t)
			if r.Level != tt.wantLevel {
				t.Errorf("level = %v, want %v", r.Level, tt.wantLevel)
			}
			a := attrs(r)
			if a["user"].String() != "alice" {
				t.Errorf("user attr = %v, want alice", a["user"])
			}
		})
	}
}

func TestHandlerErrorLogger_WithoutContext(t *testing.T) {
	rec := &recordingHandler{}
	handlerErrorLogger(slog.New(rec))(errors.New("poller failed"), nil)

	if r := rec.only(t); r.Level != slog.LevelError {
		t.Errorf("level = %v, want ERROR", r.Level)
	}
}

func TestGoSafe_RecoversPanic(t *testing.T) {
	rec := &recordingHandler{}
	done := make(chan struct{})
	goSafe(slog.New(rec), "test task", func() {
		defer close(done)
		panic("boom")
	})
	<-done

	// The recovery runs after fn's own defers; wait until it is logged.
	for range 1000 {
		rec.mu.Lock()
		n := len(rec.records)
		rec.mu.Unlock()
		if n > 0 {
			break
		}
		runtime.Gosched()
	}
	r := rec.only(t)
	if r.Message != "goroutine panicked" {
		t.Errorf("message = %q, want \"goroutine panicked\"", r.Message)
	}
	if attrs(r)["task"].String() != "test task" {
		t.Errorf("task attr = %v", attrs(r)["task"])
	}
}
