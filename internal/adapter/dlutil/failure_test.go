package dlutil

import (
	"errors"
	"fmt"
	"testing"

	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

func TestFailure(t *testing.T) {
	cause := errors.New("connection reset")

	tests := []struct {
		name    string
		err     error
		wantIs  error
		wantNot error
	}{
		{
			name:    "generic error becomes a download failure",
			err:     cause,
			wantIs:  domain.ErrDownloadFailed,
			wantNot: domain.ErrContentUnavailable,
		},
		{
			name:    "unavailable content keeps its classification",
			err:     fmt.Errorf("%w: post is private", domain.ErrContentUnavailable),
			wantIs:  domain.ErrContentUnavailable,
			wantNot: domain.ErrDownloadFailed,
		},
		{
			name:    "missing media keeps its classification",
			err:     fmt.Errorf("%w: photo post", domain.ErrNoMedia),
			wantIs:  domain.ErrNoMedia,
			wantNot: domain.ErrDownloadFailed,
		},
	}

	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			got := Failure(tt.err)
			if !errors.Is(got, tt.wantIs) {
				t.Errorf("Failure(%v) = %v, want it to match %v", tt.err, got, tt.wantIs)
			}
			if errors.Is(got, tt.wantNot) {
				t.Errorf("Failure(%v) = %v, must not match %v", tt.err, got, tt.wantNot)
			}
			if !errors.Is(got, tt.err) {
				t.Errorf("Failure(%v) lost the original error chain", tt.err)
			}
		})
	}
}
