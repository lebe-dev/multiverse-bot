// Package observability wires the bot's error reporting to Sentry.
//
// Scope is intentionally narrow: only error events with stack traces are sent.
// Performance tracing, profiling, and other advanced Sentry features stay off.
package observability

import (
	"fmt"
	"log/slog"
	"runtime/debug"
	"time"

	"github.com/getsentry/sentry-go"
)

// flushTimeout bounds how long Flush waits for buffered events on shutdown.
const flushTimeout = 2 * time.Second

// SentryOptions configures the Sentry client. Tracing is never enabled.
type SentryOptions struct {
	DSN         string
	Environment string
	Release     string
}

// InitSentry initialises the global Sentry hub for error reporting only.
//
// It returns a flush function that should be deferred in main to drain
// buffered events before exit. When DSN is empty Sentry stays disabled and the
// returned flush is a no-op.
func InitSentry(opts SentryOptions) (flush func(), err error) {
	if opts.DSN == "" {
		return func() {}, nil
	}

	if err := sentry.Init(sentry.ClientOptions{
		Dsn:           opts.DSN,
		Environment:   opts.Environment,
		Release:       opts.Release,
		EnableTracing: false,
	}); err != nil {
		return func() {}, err
	}

	return func() { sentry.Flush(flushTimeout) }, nil
}

// RecoverAndReport logs a panic and reports it through the configured logger,
// then re-panics so the process crashes exactly as it would without the
// handler. Error-level records reach Sentry through the slog handler, so the
// panic is both logged and reported. Use as `defer RecoverAndReport(log)` at
// the top of goroutines.
func RecoverAndReport(log *slog.Logger) {
	r := recover()
	if r == nil {
		return
	}
	err := fmt.Errorf("panic: %v", r)
	if panicErr, ok := r.(error); ok {
		err = fmt.Errorf("panic: %w", panicErr)
	}
	log.Error("goroutine panicked", "error", err, "stack", string(debug.Stack()))
	// The process exits right after the re-panic, so buffered events have to be
	// drained here.
	sentry.Flush(flushTimeout)
	panic(r)
}
