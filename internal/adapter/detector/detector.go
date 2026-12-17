package detector

import (
	"regexp"

	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

type entry struct {
	platform domain.Platform
	re       *regexp.Regexp
}

type RegexDetector struct {
	patterns []entry
}

func New() *RegexDetector {
	return &RegexDetector{
		patterns: []entry{
			{domain.PlatformYouTube, regexp.MustCompile(`(?i)(?:youtube\.com|youtu\.be)/`)},
			{domain.PlatformInstagram, regexp.MustCompile(`(?i)instagram\.com/(?:p|reel|reels|tv|share)/`)},
			{domain.PlatformTwitter, regexp.MustCompile(`(?i)(?:twitter\.com|x\.com)/`)},
			{domain.PlatformThreads, regexp.MustCompile(`(?i)threads\.(?:net|com)/`)},
			{domain.PlatformGiphy, regexp.MustCompile(`(?i)(?:(?:^|[/.])giphy\.com/(?:gifs|stickers|embed|media)/|i\.giphy\.com/|gph\.is/)`)},
			{domain.PlatformReddit, regexp.MustCompile(`(?i)(?:(?:^|[/.])reddit\.com/(?:r/[^/\s]+/(?:comments|s)/|u(?:ser)?/[^/\s]+/comments/|comments/|gallery/|video/|over18\?)|(?:^|[/.])redd\.it/[a-z0-9]+)`)},
		},
	}
}

func (d *RegexDetector) DisablePlatform(p domain.Platform) {
	filtered := d.patterns[:0]
	for _, e := range d.patterns {
		if e.platform != p {
			filtered = append(filtered, e)
		}
	}
	d.patterns = filtered
}

func (d *RegexDetector) Detect(url string) domain.Platform {
	for _, e := range d.patterns {
		if e.re.MatchString(url) {
			return e.platform
		}
	}
	return domain.PlatformUnknown
}
