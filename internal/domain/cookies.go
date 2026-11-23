package domain

import "context"

// ChatCookieKey identifies a per-chat cookie entry.
type ChatCookieKey struct {
	ChatID   int64
	Platform string
}

// CookieStore persists platform cookies (Netscape format) in the database.
type CookieStore interface {
	SaveCookies(ctx context.Context, platform string, data []byte) error
	GetCookies(ctx context.Context, platform string) ([]byte, error)
	DeleteCookies(ctx context.Context, platform string) error
	ListCookiePlatforms(ctx context.Context) ([]string, error)

	SaveChatCookies(ctx context.Context, chatID int64, platform string, data []byte) error
	GetChatCookies(ctx context.Context, chatID int64, platform string) ([]byte, error)
	DeleteChatCookies(ctx context.Context, chatID int64, platform string) error
	ListChatCookies(ctx context.Context) ([]ChatCookieKey, error)
}
