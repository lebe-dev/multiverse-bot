package cookies_test

import (
	"context"
	"os"
	"testing"

	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/cookies"
	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/store/sqlite"
)

func TestManager_ChatCookiesIsolationAndMaterialize(t *testing.T) {
	store, err := sqlite.New(":memory:")
	if err != nil {
		t.Fatalf("sqlite.New: %v", err)
	}
	t.Cleanup(func() { _ = store.Close() })

	ctx := context.Background()
	mgr := cookies.NewManager(store)
	t.Cleanup(mgr.Cleanup)

	if err := mgr.SaveChatCookies(ctx, 111, "reddit", []byte("cookie-111")); err != nil {
		t.Fatalf("SaveChatCookies(111): %v", err)
	}
	if err := mgr.SaveChatCookies(ctx, -222, "reddit", []byte("cookie-222")); err != nil {
		t.Fatalf("SaveChatCookies(-222): %v", err)
	}

	if !mgr.HasChatCookies(111, "reddit") || !mgr.HasChatCookies(-222, "reddit") {
		t.Fatal("expected both chats to have cookies")
	}
	if mgr.HasChatCookies(333, "reddit") {
		t.Fatal("chat 333 must not have cookies")
	}
	if mgr.HasCookies("reddit") {
		t.Fatal("global reddit cookies must remain empty")
	}

	p111 := mgr.ChatCookieFilePath(111, "reddit")
	p222 := mgr.ChatCookieFilePath(-222, "reddit")
	if p111 == "" || p222 == "" || p111 == p222 {
		t.Fatalf("expected distinct file paths, got %q and %q", p111, p222)
	}

	data111, err := os.ReadFile(p111)
	if err != nil || string(data111) != "cookie-111" {
		t.Fatalf("file 111 = %q, %v; want cookie-111", data111, err)
	}

	// Verify fresh manager materializes persisted per-chat cookies on startup.
	mgr2 := cookies.NewManager(store)
	t.Cleanup(mgr2.Cleanup)
	if err := mgr2.Materialize(ctx); err != nil {
		t.Fatalf("Materialize: %v", err)
	}
	data222, err := os.ReadFile(mgr2.ChatCookieFilePath(-222, "reddit"))
	if err != nil || string(data222) != "cookie-222" {
		t.Fatalf("materialized file -222 = %q, %v; want cookie-222", data222, err)
	}

	// Deleting chat 111 removes only chat 111's file.
	if err := mgr.DeleteChatCookies(ctx, 111, "reddit"); err != nil {
		t.Fatalf("DeleteChatCookies(111): %v", err)
	}
	if mgr.HasChatCookies(111, "reddit") {
		t.Error("expected chat 111 cookies to be deleted")
	}
	if _, err := os.Stat(p111); !os.IsNotExist(err) {
		t.Errorf("expected file %q to be removed, stat err = %v", p111, err)
	}
	if !mgr.HasChatCookies(-222, "reddit") {
		t.Error("expected chat -222 cookies to remain")
	}
}
