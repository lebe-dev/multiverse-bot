package sqlite

import (
	"context"
	"database/sql"
	"errors"

	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

func (s *Store) SaveCookies(ctx context.Context, platform string, data []byte) error {
	_, err := s.db.ExecContext(ctx,
		`INSERT INTO cookies (platform, data, updated_at) VALUES (?, ?, CURRENT_TIMESTAMP)
		 ON CONFLICT(platform) DO UPDATE SET data = excluded.data, updated_at = CURRENT_TIMESTAMP`,
		platform, data,
	)
	return err
}

func (s *Store) GetCookies(ctx context.Context, platform string) ([]byte, error) {
	var data []byte
	err := s.db.QueryRowContext(ctx,
		`SELECT data FROM cookies WHERE platform = ?`, platform,
	).Scan(&data)
	if errors.Is(err, sql.ErrNoRows) {
		return nil, nil
	}
	return data, err
}

func (s *Store) DeleteCookies(ctx context.Context, platform string) error {
	_, err := s.db.ExecContext(ctx,
		`DELETE FROM cookies WHERE platform = ?`, platform,
	)
	return err
}

func (s *Store) ListCookiePlatforms(ctx context.Context) ([]string, error) {
	rows, err := s.db.QueryContext(ctx, `SELECT platform FROM cookies ORDER BY platform`)
	if err != nil {
		return nil, err
	}
	defer func() { _ = rows.Close() }()

	var platforms []string
	for rows.Next() {
		var p string
		if err := rows.Scan(&p); err != nil {
			return nil, err
		}
		platforms = append(platforms, p)
	}
	return platforms, rows.Err()
}

func (s *Store) SaveChatCookies(ctx context.Context, chatID int64, platform string, data []byte) error {
	_, err := s.db.ExecContext(ctx,
		`INSERT INTO chat_cookies (chat_id, platform, data, updated_at) VALUES (?, ?, ?, CURRENT_TIMESTAMP)
		 ON CONFLICT(chat_id, platform) DO UPDATE SET data = excluded.data, updated_at = CURRENT_TIMESTAMP`,
		chatID, platform, data,
	)
	return err
}

func (s *Store) GetChatCookies(ctx context.Context, chatID int64, platform string) ([]byte, error) {
	var data []byte
	err := s.db.QueryRowContext(ctx,
		`SELECT data FROM chat_cookies WHERE chat_id = ? AND platform = ?`, chatID, platform,
	).Scan(&data)
	if errors.Is(err, sql.ErrNoRows) {
		return nil, nil
	}
	return data, err
}

func (s *Store) DeleteChatCookies(ctx context.Context, chatID int64, platform string) error {
	_, err := s.db.ExecContext(ctx,
		`DELETE FROM chat_cookies WHERE chat_id = ? AND platform = ?`, chatID, platform,
	)
	return err
}

func (s *Store) ListChatCookies(ctx context.Context) ([]domain.ChatCookieKey, error) {
	rows, err := s.db.QueryContext(ctx, `SELECT chat_id, platform FROM chat_cookies ORDER BY chat_id, platform`)
	if err != nil {
		return nil, err
	}
	defer func() { _ = rows.Close() }()

	var keys []domain.ChatCookieKey
	for rows.Next() {
		var k domain.ChatCookieKey
		if err := rows.Scan(&k.ChatID, &k.Platform); err != nil {
			return nil, err
		}
		keys = append(keys, k)
	}
	return keys, rows.Err()
}
