// Package threadsandroid downloads Threads videos through the private API of
// the Threads Android app on i.instagram.com.
//
// The post comes from the Threads REST endpoint /api/v1/text_feed/<id>/replies/
// (the thread around the post), with the Instagram endpoint
// /api/v1/media/<id>/info/ as a fallback. Both return media dicts with
// progressive MP4 URLs in video_versions, but only the Threads endpoint keeps
// videos attached to text posts (media_type 19) — text_post_app_info carries
// them as linked_inline_media or share_info.quoted_attachment_post.
// The media id is decoded from the post shortcode; opaque /share/ tokens are
// resolved with the persisted GraphQL ResolveShareUrlQuery. (The GraphQL
// PermalinkChainingQuery is not usable here: it returns the posts chained
// below the permalink, not the seed post.)
//
// Both endpoints reject logged-out clients, and they answer web cookies with
// a 404 — the session goes in an "Authorization: Bearer IGT:2:<base64 JSON>"
// header built from the ds_user_id and sessionid cookies, as the app does.
// The CDN URLs are signed and short-lived but need no extra headers.
package threadsandroid

import (
	"bufio"
	"context"
	"crypto/rand"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"strings"
	"time"

	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/threadsurl"
	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

const (
	defaultBaseURL = "https://i.instagram.com"
	graphQLPath    = "/api/v1/wwwgraphql/ig/query/"

	// appID identifies the Threads Android client.
	appID        = "3419628305025917"
	capabilities = "3brTv10C"
	userAgent    = "Barcelona 361.0.0.46.88 Android (34/14; 420dpi; 1080x2340; Google; Pixel 7; panther; panther; en_US; 674675155)"

	// resolveShareDocID is the persisted ResolveShareUrlQuery; Meta rotates
	// such ids together with the schema.
	resolveShareDocID = "15959380893065225325831634527"

	mediaTypeVideo    = 2
	mediaTypeCarousel = 8

	maxResponseSize = 16 << 20
)

// errNoSession means no usable Threads session cookies are configured.
var errNoSession = errors.New("threads android: no session cookies, upload them with /add_threads_cookies")

type video struct {
	URL     string
	Caption string
	Author  string
}

type client struct {
	baseURL     string
	apiClient   *http.Client
	videoClient *http.Client
	shareClient *http.Client // follows /share/ redirects
	cookiePath  func() string
	deviceID    string
	androidID   string
}

func newClient(cookiePath func() string) *client {
	return &client{
		baseURL:     defaultBaseURL,
		apiClient:   &http.Client{Timeout: 30 * time.Second},
		videoClient: &http.Client{Timeout: 10 * time.Minute},
		shareClient: &http.Client{Timeout: 30 * time.Second},
		cookiePath:  cookiePath,
		deviceID:    randomUUID(),
		androidID:   "android-" + randomHex(8),
	}
}

// extract returns the videos of the post rawURL points to.
func (c *client) extract(ctx context.Context, rawURL string) ([]video, error) {
	sess, err := c.loadSession()
	if err != nil {
		return nil, err
	}

	mediaID, err := c.resolveMediaID(ctx, sess, rawURL)
	if err != nil {
		return nil, err
	}

	post, err := c.fetchPost(ctx, sess, mediaID)
	if err != nil {
		return nil, err
	}
	return videosFromPost(post)
}

// fetchPost returns the post from its thread, falling back to media info,
// which also classifies deleted and hidden posts.
func (c *client) fetchPost(ctx context.Context, sess *session, mediaID string) (*mediaNode, error) {
	post, err := c.threadPost(ctx, sess, mediaID)
	if err == nil {
		return post, nil
	}
	post, infoErr := c.mediaInfo(ctx, sess, mediaID)
	if infoErr != nil {
		return nil, fmt.Errorf("%w (thread: %v)", infoErr, err)
	}
	return post, nil
}

// threadPost finds the post in the thread returned by text_feed/<id>/replies/.
func (c *client) threadPost(ctx context.Context, sess *session, mediaID string) (*mediaNode, error) {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, c.baseURL+"/api/v1/text_feed/"+mediaID+"/replies/", nil)
	if err != nil {
		return nil, err
	}
	c.setHeaders(req, sess)

	body, err := c.do(req)
	if err != nil {
		return nil, err
	}

	var resp struct {
		ContainingThread struct {
			ThreadItems []struct {
				Post mediaNode `json:"post"`
			} `json:"thread_items"`
		} `json:"containing_thread"`
		Status  string `json:"status"`
		Message string `json:"message"`
	}
	if err := json.Unmarshal(body, &resp); err != nil {
		return nil, fmt.Errorf("decode thread: %w", err)
	}
	if resp.Status != "" && resp.Status != "ok" {
		return nil, errors.New(firstNonEmpty(resp.Message, resp.Status))
	}
	for i := range resp.ContainingThread.ThreadItems {
		post := &resp.ContainingThread.ThreadItems[i].Post
		if post.PK.String() == mediaID {
			return post, nil
		}
	}
	return nil, fmt.Errorf("post %s not in its thread", mediaID)
}

// resolveMediaID returns the media id of the post rawURL points to.
func (c *client) resolveMediaID(ctx context.Context, sess *session, rawURL string) (string, error) {
	if code, ok := threadsurl.Shortcode(rawURL); ok {
		return mediaIDFromCode(code)
	}

	shareCode, ok := threadsurl.ShareCode(rawURL)
	if !ok {
		return "", fmt.Errorf("threads android: unsupported URL %q", rawURL)
	}

	// Redirect resolution costs no API call; the GraphQL query is the fallback.
	canonical, err := threadsurl.Resolve(ctx, c.shareClient, "", rawURL)
	if err == nil {
		if code, ok := threadsurl.Shortcode(canonical); ok {
			return mediaIDFromCode(code)
		}
	}
	if errors.Is(err, domain.ErrContentUnavailable) {
		return "", err
	}

	vars, _ := json.Marshal(map[string]any{"input": map[string]string{"short_code": shareCode}})
	body, err := c.graphQL(ctx, sess, resolveShareDocID, string(vars))
	if err != nil {
		return "", fmt.Errorf("threads android: resolve share link: %w", err)
	}
	if id := findMediaID(body); id != "" {
		return id, nil
	}
	return "", fmt.Errorf("%w: threads android: share link %s did not resolve to a post", domain.ErrContentUnavailable, shareCode)
}

func mediaIDFromCode(code string) (string, error) {
	id, ok := threadsurl.MediaIDFromShortcode(code)
	if !ok {
		return "", fmt.Errorf("threads android: invalid shortcode %q", code)
	}
	return id, nil
}

// mediaInfo fetches the media dict of the post.
func (c *client) mediaInfo(ctx context.Context, sess *session, mediaID string) (*mediaNode, error) {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, c.baseURL+"/api/v1/media/"+mediaID+"/info/", nil)
	if err != nil {
		return nil, err
	}
	c.setHeaders(req, sess)

	body, err := c.do(req)
	if err != nil {
		// Deleted, private and otherwise hidden posts come back as 400.
		var apiErr *apiError
		if errors.As(err, &apiErr) && apiErr.status == http.StatusBadRequest &&
			strings.Contains(apiErr.body, "not found or unavailable") {
			return nil, fmt.Errorf("%w: threads android: media info: %w", domain.ErrContentUnavailable, err)
		}
		return nil, fmt.Errorf("threads android: media info: %w", err)
	}

	var resp struct {
		Items   []json.RawMessage `json:"items"`
		Status  string            `json:"status"`
		Message string            `json:"message"`
	}
	if err := json.Unmarshal(body, &resp); err != nil {
		return nil, fmt.Errorf("threads android: decode media info: %w", err)
	}
	if resp.Status != "" && resp.Status != "ok" {
		return nil, fmt.Errorf("threads android: media info: %s", firstNonEmpty(resp.Message, resp.Status))
	}

	for _, raw := range resp.Items {
		var post mediaNode
		if err := json.Unmarshal(raw, &post); err != nil {
			return nil, fmt.Errorf("threads android: parse post: %w", err)
		}
		if post.PK.String() == mediaID || len(resp.Items) == 1 {
			return &post, nil
		}
	}
	return nil, fmt.Errorf("%w: threads android: post %s not found", domain.ErrContentUnavailable, mediaID)
}

// graphQL runs a persisted GraphQL query and returns the raw response body.
func (c *client) graphQL(ctx context.Context, sess *session, docID, variables string) ([]byte, error) {
	form := url.Values{
		"client_doc_id": {docID},
		"variables":     {variables},
		"locale":        {"en_US"},
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, c.baseURL+graphQLPath, strings.NewReader(form.Encode()))
	if err != nil {
		return nil, err
	}
	c.setHeaders(req, sess)
	req.Header.Set("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")

	body, err := c.do(req)
	if err != nil {
		return nil, err
	}

	var resp struct {
		Errors []struct {
			Message string `json:"message"`
			Code    any    `json:"code"`
		} `json:"errors"`
	}
	if err := json.Unmarshal(body, &resp); err != nil {
		return nil, fmt.Errorf("decode response: %w", err)
	}
	if len(resp.Errors) > 0 {
		e := resp.Errors[0]
		return nil, fmt.Errorf("%s (code %v)", firstNonEmpty(e.Message, "unknown GraphQL error"), e.Code)
	}
	return body, nil
}

// do sends an API request and returns the body of a 200 response.
func (c *client) do(req *http.Request) ([]byte, error) {
	resp, err := c.apiClient.Do(req)
	if err != nil {
		return nil, err
	}
	defer func() { _ = resp.Body.Close() }()

	body, err := io.ReadAll(io.LimitReader(resp.Body, maxResponseSize))
	if err != nil {
		return nil, err
	}
	if resp.StatusCode != http.StatusOK {
		return nil, &apiError{status: resp.StatusCode, body: truncate(string(body), 200)}
	}
	return body, nil
}

// apiError is a non-200 answer of the API.
type apiError struct {
	status int
	body   string
}

func (e *apiError) Error() string {
	return fmt.Sprintf("unexpected status %d: %s", e.status, e.body)
}

func (c *client) setHeaders(req *http.Request, sess *session) {
	req.Header.Set("User-Agent", userAgent)
	req.Header.Set("X-IG-App-ID", appID)
	req.Header.Set("X-IG-Capabilities", capabilities)
	req.Header.Set("X-IG-Device-ID", c.deviceID)
	req.Header.Set("X-IG-Family-Device-ID", c.deviceID)
	req.Header.Set("X-IG-Android-ID", c.androidID)
	req.Header.Set("IG-U-DS-USER-ID", sess.userID)
	if sess.mid != "" {
		req.Header.Set("X-MID", sess.mid)
	}
	req.Header.Set("Authorization", sess.authorization)
}

// downloadVideo streams the video from the signed CDN URL to w.
func (c *client) downloadVideo(ctx context.Context, videoURL string, w io.Writer) error {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, videoURL, nil)
	if err != nil {
		return err
	}
	req.Header.Set("User-Agent", userAgent)

	resp, err := c.videoClient.Do(req)
	if err != nil {
		return err
	}
	defer func() { _ = resp.Body.Close() }()

	if resp.StatusCode != http.StatusOK {
		return fmt.Errorf("video download failed with status %d", resp.StatusCode)
	}
	_, err = io.Copy(w, resp.Body)
	return err
}

// --- session ---

type session struct {
	userID        string
	mid           string
	authorization string
}

// loadSession reads the Threads session from the Netscape cookie file.
// The file is re-read on every call so that freshly uploaded cookies apply
// without a restart.
func (c *client) loadSession() (*session, error) {
	path := ""
	if c.cookiePath != nil {
		path = c.cookiePath()
	}
	if path == "" {
		return nil, errNoSession
	}

	f, err := os.Open(path)
	if err != nil {
		return nil, fmt.Errorf("%w: %v", errNoSession, err)
	}
	defer func() { _ = f.Close() }()

	values := map[string]string{}
	scanner := bufio.NewScanner(f)
	for scanner.Scan() {
		line := strings.TrimSpace(scanner.Text())
		// #HttpOnly_ prefixes mark HttpOnly cookies, not comments.
		line = strings.TrimPrefix(line, "#HttpOnly_")
		if line == "" || strings.HasPrefix(line, "#") {
			continue
		}
		fields := strings.Split(line, "\t")
		if len(fields) < 7 || !isSessionDomain(fields[0]) {
			continue
		}
		values[fields[5]] = fields[6]
	}
	if err := scanner.Err(); err != nil {
		return nil, fmt.Errorf("read threads cookies: %w", err)
	}

	sessionID, err := url.QueryUnescape(values["sessionid"])
	if err != nil || sessionID == "" {
		return nil, fmt.Errorf("%w: sessionid cookie is missing", errNoSession)
	}

	userID := values["ds_user_id"]
	if userID == "" {
		// sessionid starts with the user id: "<id>:<token>...".
		userID, _, _ = strings.Cut(sessionID, ":")
	}

	token, _ := json.Marshal(map[string]string{"ds_user_id": userID, "sessionid": sessionID})
	return &session{
		userID:        userID,
		mid:           values["mid"],
		authorization: "Bearer IGT:2:" + base64.StdEncoding.EncodeToString(token),
	}, nil
}

func isSessionDomain(domain string) bool {
	domain = strings.TrimPrefix(strings.ToLower(domain), ".")
	for _, d := range []string{"threads.com", "threads.net", "instagram.com"} {
		if domain == d || strings.HasSuffix(domain, "."+d) {
			return true
		}
	}
	return false
}

// --- response parsing ---

type mediaNode struct {
	PK              json.Number      `json:"pk"`
	MediaType       int              `json:"media_type"`
	VideoVersions   []videoVersion   `json:"video_versions"`
	CarouselMedia   []mediaNode      `json:"carousel_media"`
	TextPostAppInfo *textPostAppInfo `json:"text_post_app_info"`
	Caption       *struct {
		Text string `json:"text"`
	} `json:"caption"`
	User *struct {
		Username string `json:"username"`
	} `json:"user"`
}

type textPostAppInfo struct {
	LinkedInlineMedia *mediaNode `json:"linked_inline_media"`
	ShareInfo         *struct {
		QuotedAttachmentPost *mediaNode `json:"quoted_attachment_post"`
		RepostedPost         *mediaNode `json:"reposted_post"`
		QuotedPost           *mediaNode `json:"quoted_post"`
	} `json:"share_info"`
}

// attachments lists the media a text post shows in place of its own,
// most direct first.
func (n *mediaNode) attachments() []*mediaNode {
	info := n.TextPostAppInfo
	if info == nil {
		return nil
	}
	nodes := []*mediaNode{info.LinkedInlineMedia}
	if info.ShareInfo != nil {
		nodes = append(nodes, info.ShareInfo.QuotedAttachmentPost, info.ShareInfo.RepostedPost, info.ShareInfo.QuotedPost)
	}
	var out []*mediaNode
	for _, node := range nodes {
		if node != nil {
			out = append(out, node)
		}
	}
	return out
}

type videoVersion struct {
	URL    string `json:"url"`
	Width  int    `json:"width"`
	Height int    `json:"height"`
}

// findMediaID looks for the post in a ResolveShareUrlQuery response: any
// post URL carrying a shortcode (original_content_url), or a media id field.
func findMediaID(body []byte) string {
	var doc any
	if err := json.Unmarshal(body, &doc); err != nil {
		return ""
	}

	var id string
	walk(doc, func(obj map[string]any) bool {
		for _, key := range []string{"media_id", "pk", "post_id"} {
			s, _, _ := strings.Cut(fmt.Sprint(obj[key]), "_")
			if threadsurl.IsMediaID(s) {
				id = s
				return true
			}
		}
		for _, v := range obj {
			s, ok := v.(string)
			if !ok {
				continue
			}
			code, ok := threadsurl.Shortcode(s)
			if !ok {
				continue
			}
			if decoded, ok := threadsurl.MediaIDFromShortcode(code); ok {
				id = decoded
				return true
			}
		}
		return false
	})
	return id
}

// walk visits every JSON object depth-first until visit returns true.
func walk(v any, visit func(map[string]any) bool) bool {
	switch t := v.(type) {
	case map[string]any:
		if visit(t) {
			return true
		}
		for _, child := range t {
			if walk(child, visit) {
				return true
			}
		}
	case []any:
		for _, child := range t {
			if walk(child, visit) {
				return true
			}
		}
	}
	return false
}

func videosFromPost(post *mediaNode) ([]video, error) {
	caption, author := "", ""
	if post.Caption != nil {
		caption = post.Caption.Text
	}
	if post.User != nil {
		author = post.User.Username
	}

	urls := videoURLs(post)
	for _, attached := range post.attachments() {
		if len(urls) > 0 {
			break
		}
		urls = videoURLs(attached)
	}

	if len(urls) == 0 {
		return nil, fmt.Errorf("%w: threads post media_type %d has no video", domain.ErrNoMedia, post.MediaType)
	}
	videos := make([]video, 0, len(urls))
	for _, u := range urls {
		videos = append(videos, video{URL: u, Caption: caption, Author: author})
	}
	return videos, nil
}

// videoURLs returns the best rendition of every video of the node itself.
func videoURLs(node *mediaNode) []string {
	if node.MediaType != mediaTypeCarousel {
		if u := bestVideoURL(node.VideoVersions); u != "" {
			return []string{u}
		}
		return nil
	}
	var urls []string
	for _, item := range node.CarouselMedia {
		if item.MediaType != mediaTypeVideo {
			continue
		}
		if u := bestVideoURL(item.VideoVersions); u != "" {
			urls = append(urls, u)
		}
	}
	return urls
}

// bestVideoURL picks the rendition with the most pixels; the first one wins
// a tie or when sizes are missing.
func bestVideoURL(versions []videoVersion) string {
	best, bestPixels := "", -1
	for _, v := range versions {
		if v.URL == "" {
			continue
		}
		if pixels := v.Width * v.Height; pixels > bestPixels {
			best, bestPixels = v.URL, pixels
		}
	}
	return best
}

func firstNonEmpty(values ...string) string {
	for _, v := range values {
		if v != "" {
			return v
		}
	}
	return ""
}

func truncate(s string, n int) string {
	if len(s) <= n {
		return s
	}
	return s[:n] + "…"
}

func randomHex(n int) string {
	b := make([]byte, n)
	_, _ = rand.Read(b)
	return hex.EncodeToString(b)
}

func randomUUID() string {
	h := randomHex(16)
	return h[0:8] + "-" + h[8:12] + "-" + h[12:16] + "-" + h[16:20] + "-" + h[20:32]
}
