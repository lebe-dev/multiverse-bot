package gdrive

import (
	"encoding/json"
	"errors"
	"io/fs"
	"log/slog"
	"os"
	"sync"

	"golang.org/x/oauth2"
)

// TokenStore persists per-user OAuth2 tokens to a JSON file.
type TokenStore struct {
	mu   sync.RWMutex
	data map[int64]*oauth2.Token
	file string
	log  *slog.Logger
}

func NewTokenStore(file string, log *slog.Logger) *TokenStore {
	s := &TokenStore{data: make(map[int64]*oauth2.Token), file: file, log: log}
	s.load()
	return s
}

func (s *TokenStore) Get(userID int64) *oauth2.Token {
	s.mu.RLock()
	defer s.mu.RUnlock()
	return s.data[userID]
}

func (s *TokenStore) Save(userID int64, token *oauth2.Token) {
	s.mu.Lock()
	s.data[userID] = token
	s.mu.Unlock()
	if err := s.persist(); err != nil {
		s.log.Error("failed to persist drive tokens", "error", err)
	}
}

func (s *TokenStore) Delete(userID int64) {
	s.mu.Lock()
	delete(s.data, userID)
	s.mu.Unlock()
	if err := s.persist(); err != nil {
		s.log.Error("failed to persist drive tokens after delete", "error", err)
	}
}

func (s *TokenStore) load() {
	data, err := os.ReadFile(s.file)
	if err != nil {
		if !errors.Is(err, fs.ErrNotExist) {
			s.log.Error("failed to read drive tokens", "file", s.file, "error", err)
		}
		return
	}

	s.mu.Lock()
	parseErr := json.Unmarshal(data, &s.data)
	if parseErr != nil {
		s.data = make(map[int64]*oauth2.Token)
	}
	s.mu.Unlock()

	if parseErr != nil {
		s.log.Error("failed to parse drive tokens, starting empty", "file", s.file, "error", parseErr)
	}
}

func (s *TokenStore) persist() error {
	s.mu.RLock()
	data, err := json.MarshalIndent(s.data, "", "  ")
	s.mu.RUnlock()
	if err != nil {
		return err
	}
	return os.WriteFile(s.file, data, 0o600)
}
