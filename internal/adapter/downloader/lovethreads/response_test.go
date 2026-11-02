package lovethreads

import (
	"errors"
	"strings"
	"testing"

	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

func TestParseResponse(t *testing.T) {
	tests := []struct {
		name        string
		body        string
		wantURLs    int
		wantIs      error
		wantMessage string
	}{
		{
			name:     "video links",
			body:     `{"status":"ok","data":"<a title=\"Download Video\" href=\"https://lovethreads.net/dl/v.mp4\">Download</a>"}`,
			wantURLs: 1,
		},
		{
			name:        "private post message",
			body:        `{"status":"ok","p":"instagram","mess":"Error: Post is private. Please use the <a href=\"/en/private-threads-downloader\"><b>Download Private Threads</b></a> feature.","url":"https://www.threads.com/share/_-qs5kjHX/"}`,
			wantIs:      domain.ErrContentUnavailable,
			wantMessage: "lovethreads.net: Error: Post is private. Please use the Download Private Threads feature.",
		},
		{
			name:        "other service message",
			body:        `{"status":"ok","mess":"Error: Too many requests"}`,
			wantMessage: "lovethreads.net: Error: Too many requests",
		},
		{
			name:        "photo only post",
			body:        `{"status":"ok","data":"<li><span class=\"icon-dlimage\"></span><select class=\"photo-option\"><option value=\"https://img.jpg\">1080x1350</option></select></li>"}`,
			wantIs:      domain.ErrNoMedia,
			wantMessage: "post contains only images",
		},
		{
			name:        "unrecognized markup",
			body:        `{"status":"ok","data":"<div>something new</div>"}`,
			wantMessage: "no video links in lovethreads.net response",
		},
		{
			name:        "empty response",
			body:        `{"status":"ok"}`,
			wantMessage: "lovethreads.net returned an empty response",
		},
		{
			name:        "failed status with message",
			body:        `{"status":"error","mess":"Invalid URL"}`,
			wantMessage: "lovethreads.net status error: Invalid URL",
		},
		{
			name:        "invalid JSON",
			body:        `<html>Cloudflare</html>`,
			wantMessage: "parse lovethreads.net response",
		},
	}

	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			urls, err := parseResponse([]byte(tt.body))
			if tt.wantMessage == "" {
				if err != nil {
					t.Fatalf("unexpected error: %v", err)
				}
				if len(urls) != tt.wantURLs {
					t.Fatalf("got %d URLs, want %d", len(urls), tt.wantURLs)
				}
				return
			}
			if err == nil {
				t.Fatalf("expected an error containing %q", tt.wantMessage)
			}
			if !strings.Contains(err.Error(), tt.wantMessage) {
				t.Errorf("error %q does not contain %q", err, tt.wantMessage)
			}
			if tt.wantIs != nil && !errors.Is(err, tt.wantIs) {
				t.Errorf("error %v does not match %v", err, tt.wantIs)
			}
			if tt.wantIs == nil && (errors.Is(err, domain.ErrContentUnavailable) || errors.Is(err, domain.ErrNoMedia)) {
				t.Errorf("error %v must stay an unexpected failure", err)
			}
		})
	}
}
