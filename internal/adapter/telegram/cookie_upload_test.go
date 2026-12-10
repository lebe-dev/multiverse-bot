package telegram

import (
	"context"
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"os"
	"strings"
	"testing"
	"time"

	tele "gopkg.in/telebot.v4"

	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/cookies"
	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/store/sqlite"
)

const emptyCookieExport = netscapeCookieHeader + "\n" +
	"# https://curl.haxx.se/rfc/cookie_spec.html\n" +
	"# This is a generated file! Do not edit.\n"

func TestPrepareCookieUpload(t *testing.T) {
	const redditSession = ".reddit.com\tTRUE\t/\tTRUE\t0\treddit_session\tsynthetic\n"
	now := time.Unix(1_800_000_000, 0)
	tests := []struct {
		name    string
		site    string
		input   string
		problem string
	}{
		{name: "empty", input: "\n\r\n", problem: "нет cookies"},
		{name: "header and comments only", input: emptyCookieExport, problem: "нет cookies"},
		{name: "JSON", input: `[{"name":"reddit_session","value":"synthetic"}]`, problem: "формате Netscape"},
		{name: "truncated row", input: emptyCookieExport + ".reddit.com\tTRUE\t/", problem: "формате Netscape"},
		{name: "bad row after valid row", input: redditSession + "corrupt", problem: "формате Netscape"},
		{name: "invalid expiration", input: strings.Replace(redditSession, "\t0\t", "\tgarbage\t", 1), problem: "формате Netscape"},
		{name: "invalid boolean", input: strings.Replace(redditSession, "\tTRUE\t/", "\ttrue\t/", 1), problem: "формате Netscape"},
		{name: "expired", input: strings.Replace(redditSession, "\t0\t", "\t1799999999\t", 1), problem: "с действующим сроком"},
		{name: "empty value", input: strings.Replace(redditSession, "synthetic", "", 1), problem: "с действующим сроком"},
		{name: "wrong site", input: strings.Replace(redditSession, "reddit.com", "fake-reddit.com", 1), problem: "для этого сервиса"},
		{name: "session with no header", input: redditSession},
		{name: "HttpOnly with BOM and CRLF", input: "\uFEFF" + netscapeCookieHeader + "\r\n#HttpOnly_" + strings.ReplaceAll(redditSession, "\n", "\r\n")},
		{name: "additional expired cookie", input: redditSession + ".reddit.com\tTRUE\t/\tTRUE\t1\told_cookie\told\n"},
		{name: "fractional expiration", input: strings.Replace(redditSession, "\t0\t", "\t1900000000.125\t", 1)},
		{name: "blank expiration", input: strings.Replace(redditSession, "\t0\t", "\t\t", 1)},
		{name: "Threads legacy domain", site: "threads.com", input: ".threads.net\tTRUE\t/\tTRUE\t0\tsessionid\tsynthetic\n"},
		{name: "Threads Instagram domain", site: "threads.com", input: ".instagram.com\tTRUE\t/\tTRUE\t0\tsessionid\tsynthetic\n"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			site := tt.site
			if site == "" {
				site = "reddit.com"
			}
			data, problem := prepareCookieUpload([]byte(tt.input), site, now)
			if tt.problem != "" {
				if data != nil || !strings.Contains(problem, tt.problem) {
					t.Fatalf("expected rejection containing %q, got %q", tt.problem, problem)
				}
				return
			}
			if problem != "" || !strings.HasPrefix(string(data), netscapeCookieHeader) {
				t.Fatalf("expected a Netscape upload, got problem %q", problem)
			}
		})
	}
}

func TestCookieUploadRejectsEmptyReplacement(t *testing.T) {
	store, err := sqlite.New(":memory:")
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = store.Close() })
	manager := cookies.NewManager(store)
	t.Cleanup(manager.Cleanup)
	bot := &Bot{cookies: manager, log: slog.Default()}
	const valid = netscapeCookieHeader + "\n.reddit.com\tTRUE\t/\tTRUE\t0\treddit_session\tsynthetic\n"
	pending := pendingCookieUpload{platform: "reddit", chatID: 42}

	validUpload := &cookieUploadContext{text: valid}
	if err := bot.saveCookiesFromText(validUpload, pending); err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(validUpload.reply, "сохранены") {
		t.Fatalf("expected success, got %q", validUpload.reply)
	}

	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/bottest/getFile":
			_, _ = io.WriteString(w, `{"ok":true,"result":{"file_path":"cookies.txt"}}`)
		case "/file/bottest/cookies.txt":
			_, _ = io.WriteString(w, emptyCookieExport)
		default:
			http.NotFound(w, r)
		}
	}))
	t.Cleanup(server.Close)
	bot.bot, err = tele.NewBot(tele.Settings{Offline: true, Token: "test", URL: server.URL, Client: server.Client()})
	if err != nil {
		t.Fatal(err)
	}
	for _, source := range []string{"text", "document"} {
		t.Run(source, func(t *testing.T) {
			invalidUpload := &cookieUploadContext{text: emptyCookieExport}
			var err error
			if source == "text" {
				err = bot.saveCookiesFromText(invalidUpload, pending)
			} else {
				doc := &tele.Document{File: tele.File{FileID: "test", FileSize: int64(len(emptyCookieExport))}}
				err = bot.saveCookiesFromFile(invalidUpload, doc, pending)
			}
			if err != nil {
				t.Fatal(err)
			}
			if !strings.Contains(invalidUpload.reply, "В файле нет cookies.") {
				t.Fatalf("expected empty export error, got %q", invalidUpload.reply)
			}
		})
	}
	saved, err := store.GetChatCookies(context.Background(), pending.chatID, pending.platform)
	if err != nil || string(saved) != valid {
		t.Fatalf("stored cookies were replaced, err = %v", err)
	}
	materialized, err := os.ReadFile(manager.ChatCookieFilePath(pending.chatID, pending.platform))
	if err != nil || string(materialized) != valid {
		t.Fatalf("materialized cookies were replaced, err = %v", err)
	}
}

type cookieUploadContext struct {
	tele.Context
	text  string
	reply string
}

func (c *cookieUploadContext) Text() string { return c.text }

func (c *cookieUploadContext) Send(what any, _ ...any) error {
	c.reply = what.(string)
	return nil
}
