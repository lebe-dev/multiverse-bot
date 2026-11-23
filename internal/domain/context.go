package domain

import "context"

type chatIDKey struct{}

// WithChatID attaches the originating Telegram chat ID to ctx.
func WithChatID(ctx context.Context, chatID int64) context.Context {
	return context.WithValue(ctx, chatIDKey{}, chatID)
}

// ChatIDFromContext returns the Telegram chat ID stored in ctx, if any.
func ChatIDFromContext(ctx context.Context) (int64, bool) {
	id, ok := ctx.Value(chatIDKey{}).(int64)
	return id, ok && id != 0
}
