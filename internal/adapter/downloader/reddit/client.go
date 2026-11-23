// Package reddit extracts and downloads videos, GIFs, and images from Reddit posts.
package reddit

import (
	"bufio"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"html"
	"io"
	"net"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"regexp"
	"strconv"
	"strings"
	"time"

	utls "github.com/refraction-networking/utls"

	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

const (
	defaultUserAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
	maxRedirectHops  = 10
	maxJSONSize      = 16 << 20  // 16 MB
	maxManifestSize  = 2 << 20   // 2 MB
	maxMediaSize     = 512 << 20 // 512 MB
	maxGalleryItems  = 10        // Telegram album limit
)

var (
	defaultAPIHosts = []string{"https://www.reddit.com", "https://old.reddit.com"}
	postIDRe        = regexp.MustCompile(`^[A-Za-z0-9]{4,16}$`)
)

type mediaKind int

const (
	mediaKindVideo mediaKind = iota
	mediaKindItems
)

type extractedVideo struct {
	DASHURL     string
	HLSURL      string
	FallbackURL string
	IsGIF       bool
}

type extractedItem struct {
	URL  string
	Type domain.MediaType
	Ext  string
}

type extractedMedia struct {
	Kind  mediaKind
	Title string
	Video *extractedVideo
	Items []extractedItem
}

// client fetches Reddit post metadata with Chrome TLS fingerprinting and optional
// per-chat Netscape cookies, and downloads CDN media over plain HTTP.
type client struct {
	apiClient   *http.Client // uTLS-based for reddit.com requests (no auto-redirects)
	cdnClient   *http.Client // plain HTTP for v.redd.it / i.redd.it / preview.redd.it
	userAgent   string
	cookiePath  func(ctx context.Context) string
	apiHosts    []string
	vredditBase string
}

func newClient(userAgent string, cookiePath func(ctx context.Context) string) *client {
	if strings.TrimSpace(userAgent) == "" {
		userAgent = defaultUserAgent
	}

	dialer := &net.Dialer{Timeout: 30 * time.Second}
	transport := &http.Transport{
		DialTLSContext: func(ctx context.Context, network, addr string) (net.Conn, error) {
			conn, err := dialer.DialContext(ctx, network, addr)
			if err != nil {
				return nil, err
			}
			host, _, _ := net.SplitHostPort(addr)

			tlsConn := utls.UClient(conn, &utls.Config{ServerName: host}, utls.HelloChrome_Auto)
			if err := tlsConn.BuildHandshakeState(); err != nil {
				_ = conn.Close()
				return nil, err
			}
			for _, ext := range tlsConn.Extensions {
				if alpn, ok := ext.(*utls.ALPNExtension); ok {
					alpn.AlpnProtocols = []string{"http/1.1"}
					break
				}
			}
			if err := tlsConn.MarshalClientHello(); err != nil {
				_ = conn.Close()
				return nil, err
			}
			if err := tlsConn.HandshakeContext(ctx); err != nil {
				_ = conn.Close()
				return nil, err
			}
			return tlsConn, nil
		},
	}

	return &client{
		apiClient: &http.Client{
			Transport: transport,
			Timeout:   30 * time.Second,
			CheckRedirect: func(*http.Request, []*http.Request) error {
				return http.ErrUseLastResponse
			},
		},
		cdnClient: &http.Client{
			Timeout: 10 * time.Minute,
		},
		userAgent:   userAgent,
		cookiePath:  cookiePath,
		apiHosts:    append([]string(nil), defaultAPIHosts...),
		vredditBase: "https://v.redd.it",
	}
}

func (c *client) extract(ctx context.Context, rawURL string) (*extractedMedia, error) {
	u, err := url.Parse(strings.TrimSpace(rawURL))
	if err != nil || u.Scheme == "" || u.Host == "" {
		return nil, fmt.Errorf("reddit: invalid url %q", rawURL)
	}

	// Direct i.redd.it / preview.redd.it media needs no post API lookup.
	if isDirectMediaHost(u) {
		mediaType, ext := mediaTypeFromURL(u.String())
		return &extractedMedia{
			Kind: mediaKindItems,
			Items: []extractedItem{{
				URL:  u.String(),
				Type: mediaType,
				Ext:  ext,
			}},
		}, nil
	}

	cookieHeader := c.cookieHeader(ctx)

	// Direct v.redd.it/<id> or reddit.com/video/<id>: try resolving to the post for title
	// and full metadata, falling back to the CDN DASH manifest directly.
	if vID := extractVRedditID(u); vID != "" {
		if postID, err := c.resolvePostID(ctx, u.String(), cookieHeader); err == nil && postID != "" {
			if media, err := c.fetchAndParsePost(ctx, postID, cookieHeader); err == nil {
				return media, nil
			}
		}
		return &extractedMedia{
			Kind: mediaKindVideo,
			Video: &extractedVideo{
				DASHURL: fmt.Sprintf("%s/%s/DASHPlaylist.mpd", strings.TrimRight(c.vredditBase, "/"), vID),
				HLSURL:  fmt.Sprintf("%s/%s/HLSPlaylist.m3u8", strings.TrimRight(c.vredditBase, "/"), vID),
			},
		}, nil
	}

	postID := extractPostID(u)
	if postID == "" {
		var resolveErr error
		postID, resolveErr = c.resolvePostID(ctx, u.String(), cookieHeader)
		if resolveErr != nil {
			return nil, fmt.Errorf("reddit: resolve url: %w", resolveErr)
		}
		if postID == "" {
			return nil, fmt.Errorf("reddit: cannot extract post id from %q", rawURL)
		}
	}

	return c.fetchAndParsePost(ctx, postID, cookieHeader)
}

func (c *client) resolvePostID(ctx context.Context, startURL, cookieHeader string) (string, error) {
	current := startURL
	for range maxRedirectHops {
		parsed, err := url.Parse(current)
		if err != nil {
			return "", err
		}
		if id := extractPostID(parsed); id != "" {
			return id, nil
		}
		if dest := unwrapOver18Dest(parsed); dest != "" {
			current = dest
			continue
		}

		req, err := http.NewRequestWithContext(ctx, http.MethodGet, current, nil)
		if err != nil {
			return "", err
		}
		c.setHeaders(req, parsed, cookieHeader, "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")

		resp, err := c.apiClient.Do(req)
		if err != nil {
			return "", err
		}
		_ = resp.Body.Close()

		if resp.StatusCode == http.StatusNotFound {
			return "", fmt.Errorf("%w: status 404", domain.ErrContentUnavailable)
		}
		if resp.StatusCode < 300 || resp.StatusCode >= 400 {
			return "", fmt.Errorf("unexpected status %d", resp.StatusCode)
		}

		loc := resp.Header.Get("Location")
		if loc == "" {
			return "", fmt.Errorf("redirect without location header")
		}
		next, err := parsed.Parse(loc)
		if err != nil {
			return "", err
		}
		current = next.String()
	}

	if parsed, err := url.Parse(current); err == nil {
		if id := extractPostID(parsed); id != "" {
			return id, nil
		}
	}
	return "", fmt.Errorf("exceeded redirect limit")
}

func (c *client) fetchAndParsePost(ctx context.Context, postID, cookieHeader string) (*extractedMedia, error) {
	var lastErr error
	for _, host := range c.apiHosts {
		endpoint := fmt.Sprintf("%s/comments/%s.json?raw_json=1", strings.TrimRight(host, "/"), postID)
		body, err := c.fetchJSON(ctx, endpoint, cookieHeader)
		if err != nil {
			// Definitive content errors do not improve on another host.
			if errors.Is(err, domain.ErrContentUnavailable) {
				return nil, err
			}
			lastErr = err
			continue
		}
		return parsePostJSON(body)
	}
	return nil, lastErr
}

func (c *client) fetchJSON(ctx context.Context, endpoint, cookieHeader string) ([]byte, error) {
	parsed, err := url.Parse(endpoint)
	if err != nil {
		return nil, err
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, endpoint, nil)
	if err != nil {
		return nil, err
	}
	c.setHeaders(req, parsed, cookieHeader, "application/json,text/plain,*/*")

	resp, err := c.apiClient.Do(req)
	if err != nil {
		return nil, err
	}
	defer func() { _ = resp.Body.Close() }()

	body, err := io.ReadAll(io.LimitReader(resp.Body, maxJSONSize))
	if err != nil {
		return nil, err
	}

	switch resp.StatusCode {
	case http.StatusOK:
		return body, nil
	case http.StatusNotFound:
		return nil, fmt.Errorf("%w: reddit returned 404", domain.ErrContentUnavailable)
	case http.StatusForbidden:
		if reason := parseRedditErrorReason(body); isUnavailableReason(reason) {
			return nil, fmt.Errorf("%w: reddit returned 403 (%s)", domain.ErrContentUnavailable, reason)
		}
		return nil, fmt.Errorf("reddit returned status 403")
	default:
		return nil, fmt.Errorf("reddit returned status %d", resp.StatusCode)
	}
}

func (c *client) fetchManifest(ctx context.Context, manifestURL string) ([]byte, error) {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, manifestURL, nil)
	if err != nil {
		return nil, err
	}
	req.Header.Set("User-Agent", c.userAgent)

	resp, err := c.cdnClient.Do(req)
	if err != nil {
		return nil, err
	}
	defer func() { _ = resp.Body.Close() }()

	if resp.StatusCode != http.StatusOK {
		return nil, fmt.Errorf("GET %s: status %d", manifestURL, resp.StatusCode)
	}
	return io.ReadAll(io.LimitReader(resp.Body, maxManifestSize))
}

func (c *client) downloadToPath(ctx context.Context, mediaURL, filePath string) (int64, error) {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, mediaURL, nil)
	if err != nil {
		return 0, err
	}
	req.Header.Set("User-Agent", c.userAgent)

	resp, err := c.cdnClient.Do(req)
	if err != nil {
		return 0, err
	}
	defer func() { _ = resp.Body.Close() }()

	if resp.StatusCode != http.StatusOK {
		return 0, fmt.Errorf("GET %s: status %d", mediaURL, resp.StatusCode)
	}

	f, err := os.Create(filePath)
	if err != nil {
		return 0, err
	}
	n, copyErr := io.Copy(f, io.LimitReader(resp.Body, maxMediaSize+1))
	closeErr := f.Close()
	if copyErr == nil && n > maxMediaSize {
		copyErr = fmt.Errorf("file exceeds %d bytes", maxMediaSize)
	}
	if err := errors.Join(copyErr, closeErr); err != nil {
		_ = os.Remove(filePath)
		return 0, err
	}
	if n == 0 {
		_ = os.Remove(filePath)
		return 0, fmt.Errorf("empty response body")
	}
	return n, nil
}

func (c *client) setHeaders(req *http.Request, target *url.URL, cookieHeader, accept string) {
	req.Header.Set("User-Agent", c.userAgent)
	req.Header.Set("Accept", accept)
	req.Header.Set("Accept-Language", "en-US,en;q=0.9")
	if cookieHeader != "" && c.shouldSendCookies(target) {
		req.Header.Set("Cookie", cookieHeader)
	}
}

func (c *client) shouldSendCookies(target *url.URL) bool {
	if isRedditHost(target.Hostname()) {
		return true
	}
	for _, hostURL := range c.apiHosts {
		if u, err := url.Parse(hostURL); err == nil && strings.EqualFold(u.Host, target.Host) {
			return true
		}
	}
	return false
}

func (c *client) cookieHeader(ctx context.Context) string {
	if c.cookiePath == nil {
		return "over18=1"
	}
	path := c.cookiePath(ctx)
	if path == "" {
		return "over18=1"
	}
	header, err := loadRedditCookies(path, time.Now())
	if err != nil || header == "" {
		return "over18=1"
	}
	return header
}

// loadRedditCookies reads a Netscape cookies.txt file and returns a Cookie header
// containing non-expired reddit.com cookies.
func loadRedditCookies(path string, now time.Time) (string, error) {
	f, err := os.Open(path)
	if err != nil {
		return "", err
	}
	defer func() { _ = f.Close() }()

	var order []string
	values := make(map[string]string)

	scanner := bufio.NewScanner(f)
	for scanner.Scan() {
		line := strings.TrimSpace(scanner.Text())
		line = strings.TrimPrefix(line, "#HttpOnly_")
		if line == "" || strings.HasPrefix(line, "#") {
			continue
		}
		fields := strings.Split(line, "\t")
		if len(fields) < 7 {
			continue
		}
		if !isRedditCookieDomain(fields[0]) {
			continue
		}
		if exp, err := strconv.ParseInt(strings.TrimSpace(fields[4]), 10, 64); err == nil && exp > 0 && exp < now.Unix() {
			continue
		}
		name := strings.TrimSpace(fields[5])
		val := strings.TrimSpace(fields[6])
		if name == "" {
			continue
		}
		if _, seen := values[name]; !seen {
			order = append(order, name)
		}
		values[name] = val
	}
	if err := scanner.Err(); err != nil {
		return "", err
	}
	if len(order) == 0 {
		return "", nil
	}

	if _, ok := values["over18"]; !ok {
		order = append(order, "over18")
		values["over18"] = "1"
	}

	parts := make([]string, 0, len(order))
	for _, name := range order {
		parts = append(parts, name+"="+values[name])
	}
	return strings.Join(parts, "; "), nil
}

func isRedditCookieDomain(domainName string) bool {
	d := strings.TrimPrefix(strings.ToLower(strings.TrimSpace(domainName)), ".")
	return d == "reddit.com" || strings.HasSuffix(d, ".reddit.com")
}

func isRedditHost(host string) bool {
	h := strings.ToLower(strings.TrimSpace(host))
	return h == "reddit.com" || strings.HasSuffix(h, ".reddit.com")
}

// --- URL parsing helpers ---

// extractPostID extracts the base36 post ID from canonical Reddit post, gallery, or redd.it URLs.
func extractPostID(u *url.URL) string {
	host := strings.ToLower(u.Hostname())
	parts := strings.FieldsFunc(u.Path, func(r rune) bool { return r == '/' })
	if len(parts) == 0 {
		return ""
	}

	if host == "redd.it" {
		if postIDRe.MatchString(parts[0]) {
			return parts[0]
		}
		return ""
	}

	if !isRedditHost(host) {
		return ""
	}

	// Unwrap NSFW age-gate redirects like /over18?dest=https://www.reddit.com/r/.../comments/<id>/...
	if dest := unwrapOver18Dest(u); dest != "" {
		if destURL, err := url.Parse(dest); err == nil {
			return extractPostID(destURL)
		}
		return ""
	}

	// /comments/<id>, /r/<sub>/comments/<id>, /u/<user>/comments/<id>, /user/<user>/comments/<id>
	for i := 0; i < len(parts)-1; i++ {
		if strings.EqualFold(parts[i], "comments") || strings.EqualFold(parts[i], "gallery") {
			if postIDRe.MatchString(parts[i+1]) {
				return parts[i+1]
			}
		}
	}
	return ""
}

// extractVRedditID extracts the media ID from v.redd.it/<id> or reddit.com/video/<id>.
func extractVRedditID(u *url.URL) string {
	host := strings.ToLower(u.Hostname())
	parts := strings.FieldsFunc(u.Path, func(r rune) bool { return r == '/' })
	if len(parts) == 0 {
		return ""
	}
	if host == "v.redd.it" && postIDRe.MatchString(parts[0]) {
		return parts[0]
	}
	if isRedditHost(host) && len(parts) >= 2 && strings.EqualFold(parts[0], "video") && postIDRe.MatchString(parts[1]) {
		return parts[1]
	}
	return ""
}

func unwrapOver18Dest(u *url.URL) string {
	if !isRedditHost(u.Hostname()) {
		return ""
	}
	if !strings.HasPrefix(strings.ToLower(u.Path), "/over18") {
		return ""
	}
	return strings.TrimSpace(u.Query().Get("dest"))
}

func isDirectMediaHost(u *url.URL) bool {
	if len(strings.Trim(u.Path, "/")) == 0 {
		return false
	}
	switch strings.ToLower(u.Hostname()) {
	case "i.redd.it", "preview.redd.it", "external-preview.redd.it":
		return true
	default:
		return false
	}
}

// --- Reddit JSON parsing ---

type redditListing struct {
	Data struct {
		Children []struct {
			Data redditPost `json:"data"`
		} `json:"children"`
	} `json:"data"`
}

type redditPost struct {
	Title               string                     `json:"title"`
	Domain              string                     `json:"domain"`
	URL                 string                     `json:"url"`
	URLOverriddenByDest string                     `json:"url_overridden_by_dest"`
	PostHint            string                     `json:"post_hint"`
	IsSelf              bool                       `json:"is_self"`
	IsVideo             bool                       `json:"is_video"`
	IsGallery           bool                       `json:"is_gallery"`
	RemovedByCategory   string                     `json:"removed_by_category"`
	SecureMedia         *redditMediaWrapper        `json:"secure_media"`
	Media               *redditMediaWrapper        `json:"media"`
	Preview             *redditPreview             `json:"preview"`
	GalleryData         *redditGalleryData         `json:"gallery_data"`
	MediaMetadata       map[string]redditMediaMeta `json:"media_metadata"`
	CrosspostParentList []redditPost               `json:"crosspost_parent_list"`
}

type redditMediaWrapper struct {
	RedditVideo *redditVideoData `json:"reddit_video"`
}

type redditVideoData struct {
	FallbackURL string `json:"fallback_url"`
	DASHURL     string `json:"dash_url"`
	HLSURL      string `json:"hls_url"`
	IsGIF       bool   `json:"is_gif"`
}

type redditPreview struct {
	RedditVideoPreview *redditVideoData `json:"reddit_video_preview"`
	Images             []struct {
		Variants struct {
			MP4 struct {
				Source struct {
					URL string `json:"url"`
				} `json:"source"`
			} `json:"mp4"`
		} `json:"variants"`
	} `json:"images"`
}

type redditGalleryData struct {
	Items []struct {
		MediaID string `json:"media_id"`
	} `json:"items"`
}

type redditMediaMeta struct {
	Status string `json:"status"`
	Kind   string `json:"e"` // "Image", "AnimatedImage", "RedditVideo"
	Mime   string `json:"m"`
	S      struct {
		U   string `json:"u"`
		GIF string `json:"gif"`
		MP4 string `json:"mp4"`
	} `json:"s"`
}

func parsePostJSON(body []byte) (*extractedMedia, error) {
	var listings []redditListing
	if err := json.Unmarshal(body, &listings); err != nil {
		return nil, fmt.Errorf("reddit: decode post json: %w", err)
	}
	if len(listings) == 0 || len(listings[0].Data.Children) == 0 {
		return nil, fmt.Errorf("%w: reddit returned empty post listing", domain.ErrContentUnavailable)
	}

	post := listings[0].Data.Children[0].Data
	title := html.UnescapeString(strings.TrimSpace(post.Title))

	if media := mediaFromPost(&post, title); media != nil {
		return media, nil
	}
	for i := range post.CrosspostParentList {
		parent := &post.CrosspostParentList[i]
		parentTitle := title
		if parentTitle == "" {
			parentTitle = html.UnescapeString(strings.TrimSpace(parent.Title))
		}
		if media := mediaFromPost(parent, parentTitle); media != nil {
			return media, nil
		}
	}

	if post.RemovedByCategory != "" {
		return nil, fmt.Errorf("%w: reddit post removed (%s)", domain.ErrContentUnavailable, post.RemovedByCategory)
	}
	if isExternalMediaPost(&post) {
		return nil, fmt.Errorf("reddit: external media host %s", post.Domain)
	}
	return nil, fmt.Errorf("%w: reddit post has no downloadable media", domain.ErrNoMedia)
}

func mediaFromPost(post *redditPost, title string) *extractedMedia {
	if rv := findRedditVideo(post); rv != nil {
		return &extractedMedia{
			Kind:  mediaKindVideo,
			Title: title,
			Video: &extractedVideo{
				DASHURL:     html.UnescapeString(rv.DASHURL),
				HLSURL:      html.UnescapeString(rv.HLSURL),
				FallbackURL: html.UnescapeString(rv.FallbackURL),
				IsGIF:       rv.IsGIF,
			},
		}
	}

	if post.IsGallery && post.GalleryData != nil && len(post.MediaMetadata) > 0 {
		items := extractGalleryItems(post)
		if len(items) > 0 {
			return &extractedMedia{
				Kind:  mediaKindItems,
				Title: title,
				Items: items,
			}
		}
	}

	if item, ok := extractSingleImageOrGIF(post); ok {
		return &extractedMedia{
			Kind:  mediaKindItems,
			Title: title,
			Items: []extractedItem{item},
		}
	}

	return nil
}

func findRedditVideo(post *redditPost) *redditVideoData {
	if post.SecureMedia != nil && post.SecureMedia.RedditVideo != nil {
		rv := post.SecureMedia.RedditVideo
		if rv.DASHURL != "" || rv.HLSURL != "" || rv.FallbackURL != "" {
			return rv
		}
	}
	if post.Media != nil && post.Media.RedditVideo != nil {
		rv := post.Media.RedditVideo
		if rv.DASHURL != "" || rv.HLSURL != "" || rv.FallbackURL != "" {
			return rv
		}
	}
	if post.Preview != nil && post.Preview.RedditVideoPreview != nil {
		rv := post.Preview.RedditVideoPreview
		if rv.DASHURL != "" || rv.HLSURL != "" || rv.FallbackURL != "" {
			return rv
		}
	}
	return nil
}

func extractGalleryItems(post *redditPost) []extractedItem {
	var items []extractedItem
	for _, entry := range post.GalleryData.Items {
		if len(items) >= maxGalleryItems {
			break
		}
		meta, ok := post.MediaMetadata[entry.MediaID]
		if !ok || meta.Status != "valid" {
			continue
		}
		switch meta.Kind {
		case "AnimatedImage":
			if meta.S.MP4 != "" {
				items = append(items, extractedItem{
					URL:  html.UnescapeString(meta.S.MP4),
					Type: domain.MediaAnimation,
					Ext:  ".mp4",
				})
			} else if meta.S.GIF != "" {
				items = append(items, extractedItem{
					URL:  html.UnescapeString(meta.S.GIF),
					Type: domain.MediaAnimation,
					Ext:  ".gif",
				})
			}
		case "Image":
			if meta.S.U != "" {
				rawURL := html.UnescapeString(meta.S.U)
				items = append(items, extractedItem{
					URL:  rawURL,
					Type: domain.MediaPhoto,
					Ext:  extFromMimeOrURL(meta.Mime, rawURL, ".jpg"),
				})
			}
		}
	}
	return items
}

func extractSingleImageOrGIF(post *redditPost) (extractedItem, bool) {
	targetURL := post.URLOverriddenByDest
	if targetURL == "" {
		targetURL = post.URL
	}
	targetURL = html.UnescapeString(strings.TrimSpace(targetURL))
	if targetURL == "" {
		return extractedItem{}, false
	}

	u, err := url.Parse(targetURL)
	if err != nil {
		return extractedItem{}, false
	}

	isDirectImage := strings.EqualFold(u.Hostname(), "i.redd.it") ||
		strings.EqualFold(post.PostHint, "image") ||
		hasImageOrGIFExt(u.Path)
	if !isDirectImage {
		return extractedItem{}, false
	}

	ext := strings.ToLower(filepath.Ext(u.Path))
	if ext == ".gif" {
		// Prefer Reddit's MP4 preview variant when available; it is much smaller than GIF.
		if post.Preview != nil && len(post.Preview.Images) > 0 {
			if mp4 := html.UnescapeString(strings.TrimSpace(post.Preview.Images[0].Variants.MP4.Source.URL)); mp4 != "" {
				return extractedItem{
					URL:  mp4,
					Type: domain.MediaAnimation,
					Ext:  ".mp4",
				}, true
			}
		}
		return extractedItem{
			URL:  targetURL,
			Type: domain.MediaAnimation,
			Ext:  ".gif",
		}, true
	}

	if ext == "" {
		ext = ".jpg"
	}
	return extractedItem{
		URL:  targetURL,
		Type: domain.MediaPhoto,
		Ext:  ext,
	}, true
}

func isExternalMediaPost(post *redditPost) bool {
	if post.IsSelf {
		return false
	}
	if strings.HasPrefix(strings.ToLower(post.Domain), "self.") {
		return false
	}
	if strings.EqualFold(post.PostHint, "rich:video") || strings.EqualFold(post.PostHint, "hosted:video") {
		return true
	}
	d := strings.ToLower(post.Domain)
	if d == "" || isRedditHost(d) || d == "redd.it" || d == "v.redd.it" || d == "i.redd.it" {
		return false
	}
	// External video hosts that yt-dlp can handle as a fallback.
	for _, host := range []string{
		"youtube.com", "youtu.be", "streamable.com", "redgifs.com",
		"imgur.com", "gfycat.com", "vimeo.com", "twitch.tv", "tiktok.com",
		"twitter.com", "x.com", "giphy.com", "tenor.com", "rumble.com", "odysee.com",
	} {
		if d == host || strings.HasSuffix(d, "."+host) {
			return true
		}
	}
	return false
}

func parseRedditErrorReason(body []byte) string {
	var errResp struct {
		Reason  string `json:"reason"`
		Message string `json:"message"`
	}
	if err := json.Unmarshal(body, &errResp); err != nil {
		return ""
	}
	return strings.ToLower(strings.TrimSpace(errResp.Reason))
}

func isUnavailableReason(reason string) bool {
	switch reason {
	case "private", "banned", "quarantined", "gated", "age_gated":
		return true
	default:
		return false
	}
}

func mediaTypeFromURL(rawURL string) (domain.MediaType, string) {
	u, err := url.Parse(rawURL)
	if err != nil {
		return domain.MediaPhoto, ".jpg"
	}
	if strings.EqualFold(u.Query().Get("format"), "mp4") {
		return domain.MediaAnimation, ".mp4"
	}
	ext := strings.ToLower(filepath.Ext(u.Path))
	if ext == ".gif" {
		return domain.MediaAnimation, ".gif"
	}
	if ext == ".mp4" {
		return domain.MediaVideo, ".mp4"
	}
	if ext == "" {
		ext = ".jpg"
	}
	return domain.MediaPhoto, ext
}

func hasImageOrGIFExt(path string) bool {
	switch strings.ToLower(filepath.Ext(path)) {
	case ".jpg", ".jpeg", ".png", ".webp", ".gif":
		return true
	default:
		return false
	}
}

func extFromMimeOrURL(mime, rawURL, fallback string) string {
	switch strings.ToLower(strings.TrimSpace(mime)) {
	case "image/png":
		return ".png"
	case "image/webp":
		return ".webp"
	case "image/gif":
		return ".gif"
	case "image/jpeg", "image/jpg":
		return ".jpg"
	}
	if u, err := url.Parse(rawURL); err == nil {
		if ext := strings.ToLower(filepath.Ext(u.Path)); ext != "" {
			return ext
		}
	}
	return fallback
}
