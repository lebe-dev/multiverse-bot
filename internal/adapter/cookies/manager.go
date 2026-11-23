package cookies

import (
	"context"
	"fmt"
	"os"
	"path/filepath"
	"sync"

	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

// Manager stores cookies in the database and materializes them to temp files
// so that downloaders (including yt-dlp) can read them from disk.
type Manager struct {
	store     domain.CookieStore
	mu        sync.RWMutex
	paths     map[string]string               // platform -> temp file path
	chatPaths map[domain.ChatCookieKey]string // (chatID, platform) -> temp file path
	dir       string                          // temp directory for materialized files
}

func NewManager(store domain.CookieStore) *Manager {
	return &Manager{
		store:     store,
		paths:     make(map[string]string),
		chatPaths: make(map[domain.ChatCookieKey]string),
	}
}

// Materialize loads all global and per-chat cookies from the DB and writes them to temp files.
// Call once at startup.
func (m *Manager) Materialize(ctx context.Context) error {
	platforms, err := m.store.ListCookiePlatforms(ctx)
	if err != nil {
		return fmt.Errorf("listing cookie platforms: %w", err)
	}

	for _, p := range platforms {
		data, err := m.store.GetCookies(ctx, p)
		if err != nil {
			return fmt.Errorf("loading %s cookies: %w", p, err)
		}
		if len(data) == 0 {
			continue
		}
		if err := m.writeFile(p, data); err != nil {
			return fmt.Errorf("materializing %s cookies: %w", p, err)
		}
	}

	chatKeys, err := m.store.ListChatCookies(ctx)
	if err != nil {
		return fmt.Errorf("listing chat cookies: %w", err)
	}

	for _, k := range chatKeys {
		data, err := m.store.GetChatCookies(ctx, k.ChatID, k.Platform)
		if err != nil {
			return fmt.Errorf("loading chat %d %s cookies: %w", k.ChatID, k.Platform, err)
		}
		if len(data) == 0 {
			continue
		}
		if err := m.writeChatFile(k, data); err != nil {
			return fmt.Errorf("materializing chat %d %s cookies: %w", k.ChatID, k.Platform, err)
		}
	}

	return nil
}

// SaveCookies persists global cookies to DB and materializes a temp file.
func (m *Manager) SaveCookies(ctx context.Context, platform string, data []byte) error {
	if err := m.store.SaveCookies(ctx, platform, data); err != nil {
		return err
	}
	return m.writeFile(platform, data)
}

// DeleteCookies removes global cookies from DB and cleans up the temp file.
func (m *Manager) DeleteCookies(ctx context.Context, platform string) error {
	if err := m.store.DeleteCookies(ctx, platform); err != nil {
		return err
	}

	m.mu.Lock()
	defer m.mu.Unlock()

	if p, ok := m.paths[platform]; ok {
		_ = os.Remove(p)
		delete(m.paths, platform)
	}
	return nil
}

// CookieFilePath returns the path to the materialized global cookie file, or "" if none.
func (m *Manager) CookieFilePath(platform string) string {
	m.mu.RLock()
	defer m.mu.RUnlock()
	return m.paths[platform]
}

// HasCookies reports whether global cookies exist for the given platform.
func (m *Manager) HasCookies(platform string) bool {
	m.mu.RLock()
	defer m.mu.RUnlock()
	return m.paths[platform] != ""
}

// SaveChatCookies persists per-chat cookies to DB and materializes a temp file.
func (m *Manager) SaveChatCookies(ctx context.Context, chatID int64, platform string, data []byte) error {
	if err := m.store.SaveChatCookies(ctx, chatID, platform, data); err != nil {
		return err
	}
	return m.writeChatFile(domain.ChatCookieKey{ChatID: chatID, Platform: platform}, data)
}

// DeleteChatCookies removes per-chat cookies from DB and cleans up the temp file.
func (m *Manager) DeleteChatCookies(ctx context.Context, chatID int64, platform string) error {
	if err := m.store.DeleteChatCookies(ctx, chatID, platform); err != nil {
		return err
	}

	m.mu.Lock()
	defer m.mu.Unlock()

	key := domain.ChatCookieKey{ChatID: chatID, Platform: platform}
	if p, ok := m.chatPaths[key]; ok {
		_ = os.Remove(p)
		delete(m.chatPaths, key)
	}
	return nil
}

// ChatCookieFilePath returns the path to the materialized per-chat cookie file, or "" if none.
func (m *Manager) ChatCookieFilePath(chatID int64, platform string) string {
	m.mu.RLock()
	defer m.mu.RUnlock()
	return m.chatPaths[domain.ChatCookieKey{ChatID: chatID, Platform: platform}]
}

// HasChatCookies reports whether per-chat cookies exist for the given chat and platform.
func (m *Manager) HasChatCookies(chatID int64, platform string) bool {
	m.mu.RLock()
	defer m.mu.RUnlock()
	return m.chatPaths[domain.ChatCookieKey{ChatID: chatID, Platform: platform}] != ""
}

// Cleanup removes all temp files.
func (m *Manager) Cleanup() {
	m.mu.Lock()
	defer m.mu.Unlock()

	if m.dir != "" {
		_ = os.RemoveAll(m.dir)
	}
	m.paths = make(map[string]string)
	m.chatPaths = make(map[domain.ChatCookieKey]string)
	m.dir = ""
}

func (m *Manager) ensureDirLocked() error {
	if m.dir != "" {
		return nil
	}
	d, err := os.MkdirTemp("", "multiverse-cookies-*")
	if err != nil {
		return fmt.Errorf("creating temp dir: %w", err)
	}
	m.dir = d
	return nil
}

func (m *Manager) writeFile(platform string, data []byte) error {
	m.mu.Lock()
	defer m.mu.Unlock()

	if err := m.ensureDirLocked(); err != nil {
		return err
	}

	path := filepath.Join(m.dir, platform+"-cookies.txt")
	if err := os.WriteFile(path, data, 0600); err != nil {
		return fmt.Errorf("writing cookie file: %w", err)
	}
	m.paths[platform] = path
	return nil
}

func (m *Manager) writeChatFile(key domain.ChatCookieKey, data []byte) error {
	m.mu.Lock()
	defer m.mu.Unlock()

	if err := m.ensureDirLocked(); err != nil {
		return err
	}

	path := filepath.Join(m.dir, fmt.Sprintf("chat_%d_%s-cookies.txt", key.ChatID, key.Platform))
	if err := os.WriteFile(path, data, 0600); err != nil {
		return fmt.Errorf("writing chat cookie file: %w", err)
	}
	m.chatPaths[key] = path
	return nil
}
