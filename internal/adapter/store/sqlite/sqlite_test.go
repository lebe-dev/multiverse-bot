package sqlite_test

import (
	"context"
	"errors"
	"testing"

	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/store/sqlite"
	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

func newTestStore(t *testing.T) *sqlite.Store {
	t.Helper()
	store, err := sqlite.New(":memory:")
	if err != nil {
		t.Fatalf("failed to create store: %v", err)
	}
	t.Cleanup(func() { _ = store.Close() })
	return store
}

func TestAddSubscription(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	err := store.AddSubscription(ctx, 1, "UC123", "Test Channel")
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}

	// Duplicate should fail
	err = store.AddSubscription(ctx, 1, "UC123", "Test Channel")
	if !errors.Is(err, domain.ErrAlreadySubscribed) {
		t.Errorf("expected ErrAlreadySubscribed, got %v", err)
	}
}

func TestRemoveSubscription(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	_ = store.AddSubscription(ctx, 1, "UC123", "Test Channel")

	err := store.RemoveSubscription(ctx, 1, "UC123")
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}

	// Remove non-existent should fail
	err = store.RemoveSubscription(ctx, 1, "UC123")
	if !errors.Is(err, domain.ErrNotSubscribed) {
		t.Errorf("expected ErrNotSubscribed, got %v", err)
	}
}

func TestRemoveSubscription_CleansUpSeenVideos(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	_ = store.AddSubscription(ctx, 1, "UC123", "Test Channel")
	_ = store.MarkVideoSeen(ctx, 1, "UC123", "vid1")

	seen, _ := store.HasSeenVideo(ctx, 1, "UC123", "vid1")
	if !seen {
		t.Fatal("expected video to be seen before unsubscribe")
	}

	_ = store.RemoveSubscription(ctx, 1, "UC123")

	seen, _ = store.HasSeenVideo(ctx, 1, "UC123", "vid1")
	if seen {
		t.Error("expected seen_videos to be cleaned up after last subscriber removed")
	}
}

func TestGetSubscriptions(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	_ = store.AddSubscription(ctx, 1, "UC123", "Channel A")
	_ = store.AddSubscription(ctx, 1, "UC456", "Channel B")

	subs, err := store.GetSubscriptions(ctx, 1)
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if len(subs) != 2 {
		t.Errorf("expected 2 subscriptions, got %d", len(subs))
	}
}

func TestCountSubscriptions(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	count, _ := store.CountSubscriptions(ctx, 1)
	if count != 0 {
		t.Errorf("expected 0, got %d", count)
	}

	_ = store.AddSubscription(ctx, 1, "UC123", "Channel A")
	_ = store.AddSubscription(ctx, 1, "UC456", "Channel B")

	count, _ = store.CountSubscriptions(ctx, 1)
	if count != 2 {
		t.Errorf("expected 2, got %d", count)
	}
}

func TestGetAllUniqueChannels(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	_ = store.AddSubscription(ctx, 1, "UC123", "Channel A")
	_ = store.AddSubscription(ctx, 2, "UC123", "Channel A") // same channel, different user
	_ = store.AddSubscription(ctx, 1, "UC456", "Channel B")

	channels, err := store.GetAllUniqueChannels(ctx)
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if len(channels) != 2 {
		t.Errorf("expected 2 unique channels, got %d", len(channels))
	}
}

func TestGetSubscribers(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	_ = store.AddSubscription(ctx, 1, "UC123", "Channel A")
	_ = store.AddSubscription(ctx, 2, "UC123", "Channel A")
	_ = store.AddSubscription(ctx, 3, "UC456", "Channel B")

	subs, err := store.GetSubscribers(ctx, "UC123")
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if len(subs) != 2 {
		t.Errorf("expected 2 subscribers for UC123, got %d", len(subs))
	}
}

func TestSeenVideos(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	seen, err := store.HasSeenVideo(ctx, 1, "UC123", "vid1")
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if seen {
		t.Error("expected video to be unseen initially")
	}

	if err := store.MarkVideoSeen(ctx, 1, "UC123", "vid1"); err != nil {
		t.Fatalf("unexpected error: %v", err)
	}

	seen, err = store.HasSeenVideo(ctx, 1, "UC123", "vid1")
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if !seen {
		t.Error("expected video to be seen after marking")
	}

	// Idempotent
	if err := store.MarkVideoSeen(ctx, 1, "UC123", "vid1"); err != nil {
		t.Errorf("second MarkVideoSeen should be idempotent: %v", err)
	}
}

func TestCleanupExpiredSeen(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	_ = store.MarkVideoSeen(ctx, 1, "UC123", "vid1")

	// Nothing expired yet
	deleted, err := store.CleanupExpiredSeen(ctx)
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if deleted != 0 {
		t.Errorf("expected 0 deleted, got %d", deleted)
	}
}

// ── Story subscription tests ─────────────────────────────────────────────────

func TestAddStorySubscription(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	err := store.AddStorySubscription(ctx, 1, "natgeo")
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}

	err = store.AddStorySubscription(ctx, 1, "natgeo")
	if !errors.Is(err, domain.ErrAlreadySubscribedStory) {
		t.Errorf("expected ErrAlreadySubscribedStory, got %v", err)
	}
}

func TestRemoveStorySubscription(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	_ = store.AddStorySubscription(ctx, 1, "natgeo")

	err := store.RemoveStorySubscription(ctx, 1, "natgeo")
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}

	err = store.RemoveStorySubscription(ctx, 1, "natgeo")
	if !errors.Is(err, domain.ErrNotSubscribedStory) {
		t.Errorf("expected ErrNotSubscribedStory, got %v", err)
	}
}

func TestRemoveStorySubscription_CleansUpSeenStories(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	_ = store.AddStorySubscription(ctx, 1, "natgeo")
	_ = store.MarkStorySeen(ctx, 1, "natgeo", "story1")

	seen, _ := store.HasSeenStory(ctx, 1, "natgeo", "story1")
	if !seen {
		t.Fatal("expected story to be seen before unsubscribe")
	}

	_ = store.RemoveStorySubscription(ctx, 1, "natgeo")

	seen, _ = store.HasSeenStory(ctx, 1, "natgeo", "story1")
	if seen {
		t.Error("expected seen_stories to be cleaned up after last subscriber removed")
	}
}

func TestGetStorySubscriptions(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	_ = store.AddStorySubscription(ctx, 1, "natgeo")
	_ = store.AddStorySubscription(ctx, 1, "nasa")

	subs, err := store.GetStorySubscriptions(ctx, 1)
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if len(subs) != 2 {
		t.Errorf("expected 2 subscriptions, got %d", len(subs))
	}
}

func TestCountStorySubscriptions(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	count, _ := store.CountStorySubscriptions(ctx, 1)
	if count != 0 {
		t.Errorf("expected 0, got %d", count)
	}

	_ = store.AddStorySubscription(ctx, 1, "natgeo")
	_ = store.AddStorySubscription(ctx, 1, "nasa")

	count, _ = store.CountStorySubscriptions(ctx, 1)
	if count != 2 {
		t.Errorf("expected 2, got %d", count)
	}
}

func TestGetAllUniqueStoryUsernames(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	_ = store.AddStorySubscription(ctx, 1, "natgeo")
	_ = store.AddStorySubscription(ctx, 2, "natgeo")
	_ = store.AddStorySubscription(ctx, 1, "nasa")

	usernames, err := store.GetAllUniqueStoryUsernames(ctx)
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if len(usernames) != 2 {
		t.Errorf("expected 2 unique usernames, got %d", len(usernames))
	}
}

func TestGetStorySubscribers(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	_ = store.AddStorySubscription(ctx, 1, "natgeo")
	_ = store.AddStorySubscription(ctx, 2, "natgeo")
	_ = store.AddStorySubscription(ctx, 3, "nasa")

	subs, err := store.GetStorySubscribers(ctx, "natgeo")
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if len(subs) != 2 {
		t.Errorf("expected 2 subscribers for natgeo, got %d", len(subs))
	}
}

func TestSeenStories(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	seen, err := store.HasSeenStory(ctx, 1, "natgeo", "story1")
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if seen {
		t.Error("expected story to be unseen initially")
	}

	if err := store.MarkStorySeen(ctx, 1, "natgeo", "story1"); err != nil {
		t.Fatalf("unexpected error: %v", err)
	}

	seen, err = store.HasSeenStory(ctx, 1, "natgeo", "story1")
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if !seen {
		t.Error("expected story to be seen after marking")
	}

	// Idempotent
	if err := store.MarkStorySeen(ctx, 1, "natgeo", "story1"); err != nil {
		t.Errorf("second MarkStorySeen should be idempotent: %v", err)
	}
}

func TestCleanupExpiredSeenStories(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	_ = store.MarkStorySeen(ctx, 1, "natgeo", "story1")

	deleted, err := store.CleanupExpiredSeenStories(ctx)
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if deleted != 0 {
		t.Errorf("expected 0 deleted, got %d", deleted)
	}
}

func TestChatCookies(t *testing.T) {
	store := newTestStore(t)
	ctx := context.Background()

	got, err := store.GetChatCookies(ctx, 100, "reddit")
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if got != nil {
		t.Fatalf("expected nil initially, got %q", got)
	}

	if err := store.SaveChatCookies(ctx, 100, "reddit", []byte("chat100-v1")); err != nil {
		t.Fatalf("SaveChatCookies(100): %v", err)
	}
	if err := store.SaveChatCookies(ctx, -200, "reddit", []byte("group200-v1")); err != nil {
		t.Fatalf("SaveChatCookies(-200): %v", err)
	}
	if err := store.SaveChatCookies(ctx, 100, "reddit", []byte("chat100-v2")); err != nil {
		t.Fatalf("SaveChatCookies upsert: %v", err)
	}

	got100, err := store.GetChatCookies(ctx, 100, "reddit")
	if err != nil || string(got100) != "chat100-v2" {
		t.Errorf("GetChatCookies(100) = %q, %v; want chat100-v2", got100, err)
	}
	got200, err := store.GetChatCookies(ctx, -200, "reddit")
	if err != nil || string(got200) != "group200-v1" {
		t.Errorf("GetChatCookies(-200) = %q, %v; want group200-v1", got200, err)
	}

	keys, err := store.ListChatCookies(ctx)
	if err != nil {
		t.Fatalf("ListChatCookies: %v", err)
	}
	if len(keys) != 2 || keys[0] != (domain.ChatCookieKey{ChatID: -200, Platform: "reddit"}) || keys[1] != (domain.ChatCookieKey{ChatID: 100, Platform: "reddit"}) {
		t.Errorf("ListChatCookies = %+v, want [-200, 100]", keys)
	}

	if err := store.DeleteChatCookies(ctx, 100, "reddit"); err != nil {
		t.Fatalf("DeleteChatCookies(100): %v", err)
	}
	got100, _ = store.GetChatCookies(ctx, 100, "reddit")
	if got100 != nil {
		t.Errorf("expected nil after delete, got %q", got100)
	}
	// Other chat's cookies remain untouched.
	got200, _ = store.GetChatCookies(ctx, -200, "reddit")
	if string(got200) != "group200-v1" {
		t.Errorf("chat -200 cookies should be untouched, got %q", got200)
	}
}
