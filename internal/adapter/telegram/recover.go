package telegram

import (
	"errors"
	"fmt"
	"log/slog"
	"runtime/debug"

	tele "gopkg.in/telebot.v4"
)

// recoverMiddleware turns a panic in a handler into an error log so it reaches
// error reporting, and keeps the bot running. telebot runs every handler in
// its own goroutine without recovery, so an unrecovered panic would crash the
// whole process.
func recoverMiddleware(log *slog.Logger) tele.MiddlewareFunc {
	return func(next tele.HandlerFunc) tele.HandlerFunc {
		return func(c tele.Context) (err error) {
			defer func() {
				r := recover()
				if r == nil {
					return
				}
				args := append(senderAttrs(c),
					"error", panicError(r),
					"stack", string(debug.Stack()),
				)
				log.Error("handler panicked", args...)
				err = nil
			}()
			return next(c)
		}
	}
}

// goSafe runs fn in a new goroutine and logs a panic instead of crashing.
func goSafe(log *slog.Logger, task string, fn func()) {
	go func() {
		defer func() {
			r := recover()
			if r == nil {
				return
			}
			log.Error("goroutine panicked",
				"task", task,
				"error", panicError(r),
				"stack", string(debug.Stack()),
			)
		}()
		fn()
	}()
}

// recipientGoneErrors mean the user can no longer receive messages from the
// bot. They are expected in normal operation and are not worth reporting.
var recipientGoneErrors = []error{
	tele.ErrBlockedByUser,
	tele.ErrUserIsDeactivated,
	tele.ErrNotStartedByUser,
	tele.ErrKickedFromGroup,
	tele.ErrKickedFromSuperGroup,
	tele.ErrKickedFromChannel,
}

// handlerErrorLogger logs errors returned by handlers and by the poller.
// telebot's default prints them with the standard logger, which bypasses the
// structured log and error reporting.
func handlerErrorLogger(log *slog.Logger) func(error, tele.Context) {
	return func(err error, c tele.Context) {
		args := append(senderAttrs(c), "error", err)
		for _, gone := range recipientGoneErrors {
			if errors.Is(err, gone) {
				log.Warn("recipient unavailable", args...)
				return
			}
		}
		log.Error("handler error", args...)
	}
}

func senderAttrs(c tele.Context) []any {
	if c == nil || c.Sender() == nil {
		return nil
	}
	return []any{"user", c.Sender().Username, "user_id", c.Sender().ID}
}

func panicError(r any) error {
	if err, ok := r.(error); ok {
		return fmt.Errorf("panic: %w", err)
	}
	return fmt.Errorf("panic: %v", r)
}
