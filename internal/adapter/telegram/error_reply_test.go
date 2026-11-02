package telegram

import (
	"errors"
	"fmt"
	"testing"

	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

func TestExpectedFailureFor(t *testing.T) {
	tests := []struct {
		name       string
		err        error
		wantOK     bool
		wantLogMsg string
	}{
		{
			name:       "unavailable content",
			err:        fmt.Errorf("lovethreads: %w: post is private", domain.ErrContentUnavailable),
			wantOK:     true,
			wantLogMsg: "content unavailable",
		},
		{
			name:       "post without media",
			err:        fmt.Errorf("threads: %w: photo post", domain.ErrNoMedia),
			wantOK:     true,
			wantLogMsg: "no media in post",
		},
		{
			name:   "real download failure",
			err:    fmt.Errorf("%w: connection reset", domain.ErrDownloadFailed),
			wantOK: false,
		},
		{
			name:   "unknown error",
			err:    errors.New("boom"),
			wantOK: false,
		},
	}

	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			got, ok := expectedFailureFor(tt.err)
			if ok != tt.wantOK {
				t.Fatalf("expectedFailureFor(%v) ok = %v, want %v", tt.err, ok, tt.wantOK)
			}
			if !ok {
				return
			}
			if got.logMsg != tt.wantLogMsg {
				t.Errorf("logMsg = %q, want %q", got.logMsg, tt.wantLogMsg)
			}
			if got.reply == "" {
				t.Error("reply must not be empty")
			}
		})
	}
}
