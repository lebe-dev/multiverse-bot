package detector_test

import (
	"testing"

	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/detector"
	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

func TestRegexDetector_Detect(t *testing.T) {
	d := detector.New()

	tests := []struct {
		name     string
		url      string
		expected domain.Platform
	}{
		{"youtube long", "https://www.youtube.com/watch?v=dQw4w9WgXcQ", domain.PlatformYouTube},
		{"youtube short", "https://youtu.be/dQw4w9WgXcQ", domain.PlatformYouTube},
		{"instagram reel", "https://www.instagram.com/reel/ABC123/", domain.PlatformInstagram},
		{"instagram post", "https://www.instagram.com/p/ABC123/", domain.PlatformInstagram},
		{"instagram reels", "https://www.instagram.com/reels/ABC123/", domain.PlatformInstagram},
		{"instagram share", "https://www.instagram.com/share/K8Ovi7qyV", domain.PlatformInstagram},
		{"instagram share reel", "https://instagram.com/share/reel/ABC123/?igsh=xyz", domain.PlatformInstagram},
		{"twitter", "https://twitter.com/user/status/123456", domain.PlatformTwitter},
		{"x.com", "https://x.com/user/status/123456", domain.PlatformTwitter},
		{"threads.net", "https://www.threads.net/@user/post/ABC123", domain.PlatformThreads},
		{"threads.com", "https://www.threads.com/@vuthiduyen48/post/DVTksS6iWNk", domain.PlatformThreads},
		{"giphy gif", "https://giphy.com/gifs/RespectiveCollective-dance-ai-kitty-GK7dGndK4kyOozR9Xk", domain.PlatformGiphy},
		{"giphy sticker", "https://giphy.com/stickers/cat-GK7dGndK4kyOozR9Xk", domain.PlatformGiphy},
		{"giphy media", "https://media2.giphy.com/media/GK7dGndK4kyOozR9Xk/giphy.gif", domain.PlatformGiphy},
		{"giphy i", "https://i.giphy.com/GK7dGndK4kyOozR9Xk.webp", domain.PlatformGiphy},
		{"giphy short", "https://gph.is/g/ZWdKzkD", domain.PlatformGiphy},
		{"giphy home", "https://giphy.com/", domain.PlatformUnknown},
		{"reddit post", "https://www.reddit.com/r/golang/comments/1abc2de/my_post/", domain.PlatformReddit},
		{"reddit old", "https://old.reddit.com/r/golang/comments/1abc2de", domain.PlatformReddit},
		{"reddit mobile", "https://m.reddit.com/r/golang/comments/1abc2de/", domain.PlatformReddit},
		{"reddit share", "https://www.reddit.com/r/golang/s/AbCdEf1234", domain.PlatformReddit},
		{"reddit user post", "https://www.reddit.com/user/alice/comments/1abc2de/post/", domain.PlatformReddit},
		{"reddit u post", "https://www.reddit.com/u/alice/comments/1abc2de/", domain.PlatformReddit},
		{"reddit bare comments", "https://www.reddit.com/comments/1abc2de/", domain.PlatformReddit},
		{"reddit gallery", "https://www.reddit.com/gallery/1abc2de", domain.PlatformReddit},
		{"reddit video", "https://www.reddit.com/video/abcdef123456", domain.PlatformReddit},
		{"reddit short", "https://redd.it/1abc2de", domain.PlatformReddit},
		{"reddit v.redd.it", "https://v.redd.it/abcdef123456", domain.PlatformReddit},
		{"reddit i.redd.it", "https://i.redd.it/abcdef123456.gif", domain.PlatformReddit},
		{"reddit preview.redd.it", "https://preview.redd.it/abcdef123456.gif?format=mp4&s=abc", domain.PlatformReddit},
		{"reddit over18", "https://www.reddit.com/over18?dest=https%3A%2F%2Fwww.reddit.com%2Fr%2Fnsfw%2Fcomments%2F1abc2de%2F", domain.PlatformReddit},
		{"reddit subreddit home", "https://www.reddit.com/r/golang/", domain.PlatformUnknown},
		{"reddit home", "https://www.reddit.com/", domain.PlatformUnknown},
		{"reddit lookalike", "https://notreddit.com/r/golang/comments/1abc2de/", domain.PlatformUnknown},
		{"unknown", "https://example.com/video", domain.PlatformUnknown},
		{"empty", "", domain.PlatformUnknown},
	}

	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			got := d.Detect(tt.url)
			if got != tt.expected {
				t.Errorf("Detect(%q) = %v, want %v", tt.url, got, tt.expected)
			}
		})
	}
}
