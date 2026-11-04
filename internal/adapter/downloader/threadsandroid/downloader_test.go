package threadsandroid

import (
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"testing"

	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

const testCookies = "# Netscape HTTP Cookie File\n" +
	"#HttpOnly_.threads.com\tTRUE\t/\tTRUE\t0\tsessionid\t123%3Aabc%3A1\n" +
	".threads.com\tTRUE\t/\tTRUE\t0\tds_user_id\t123\n" +
	".threads.com\tTRUE\t/\tTRUE\t0\tcsrftoken\tcsrf-token\n" +
	".threads.com\tTRUE\t/\tTRUE\t0\tmid\tmid-value\n" +
	".example.com\tTRUE\t/\tTRUE\t0\tsessionid\tforeign\n"

const testMediaID = "3954841119435301839"

// capturedRequest is what the fake API saw of one call.
type capturedRequest struct {
	method    string
	path      string
	docID     string
	variables string
	header    http.Header
}

// fakeAPI imitates i.instagram.com and the CDN. answers maps a request key
// (the REST path or the GraphQL client_doc_id) to a JSON response template in
// which {{CDN}} is replaced with the server URL.
type fakeAPI struct {
	t        *testing.T
	srv      *httptest.Server
	mu       sync.Mutex
	requests []capturedRequest
	answers  map[string]string
}

func newFakeAPI(t *testing.T, answers map[string]string) *fakeAPI {
	t.Helper()
	f := &fakeAPI{t: t, answers: answers}
	f.srv = httptest.NewServer(http.HandlerFunc(f.serve))
	t.Cleanup(f.srv.Close)
	return f
}

func (f *fakeAPI) serve(w http.ResponseWriter, r *http.Request) {
	if strings.HasSuffix(r.URL.Path, ".mp4") {
		_, _ = fmt.Fprintf(w, "video:%s", r.URL.Path)
		return
	}

	if err := r.ParseForm(); err != nil {
		f.t.Errorf("parse form: %v", err)
	}
	req := capturedRequest{
		method:    r.Method,
		path:      r.URL.Path,
		docID:     r.PostForm.Get("client_doc_id"),
		variables: r.PostForm.Get("variables"),
		header:    r.Header.Clone(),
	}
	f.mu.Lock()
	f.requests = append(f.requests, req)
	f.mu.Unlock()

	key := req.path
	if req.docID != "" {
		key = req.docID
	}
	answer, ok := f.answers[key]
	if !ok {
		http.Error(w, `{"message":"We're sorry, but something went wrong.","status":"fail"}`, http.StatusNotFound)
		return
	}
	_, _ = io.WriteString(w, strings.ReplaceAll(answer, "{{CDN}}", f.srv.URL))
}

func writeCookies(t *testing.T, content string) func() string {
	t.Helper()
	dir, err := os.MkdirTemp("", "threadsandroid-test-*")
	if err != nil {
		t.Fatalf("mkdir temp: %v", err)
	}
	t.Cleanup(func() { _ = os.RemoveAll(dir) })
	path := filepath.Join(dir, "threads-cookies.txt")
	if err := os.WriteFile(path, []byte(content), 0600); err != nil {
		t.Fatalf("write cookies: %v", err)
	}
	return func() string { return path }
}

func newTestDownloader(t *testing.T, api *fakeAPI, cookiePath func() string) *Downloader {
	t.Helper()
	d := New(cookiePath, slog.New(slog.NewTextHandler(io.Discard, nil)))
	d.client.baseURL = api.srv.URL
	// Share redirects never resolve in tests, so the GraphQL resolver is used.
	d.client.shareClient = &http.Client{Transport: roundTripFunc(func(*http.Request) (*http.Response, error) {
		return nil, errors.New("network disabled in tests")
	})}
	return d
}

type roundTripFunc func(*http.Request) (*http.Response, error)

func (f roundTripFunc) RoundTrip(r *http.Request) (*http.Response, error) { return f(r) }

const (
	feedPath = "/api/v1/text_feed/" + testMediaID + "/replies/"
	infoPath = "/api/v1/media/" + testMediaID + "/info/"
)

// threadAnswer mirrors a real text_feed/<id>/replies/ response: the seed post
// is a reply, so it sits after its parent in containing_thread.thread_items.
const threadAnswer = `{"containing_thread":{"thread_items":[
  {"post":{"pk":"42","code":"parent","media_type":2,"video_versions":[{"width":1080,"height":1920,"url":"{{CDN}}/parent.mp4"}]}},
  {"post":{"pk":"3954841119435301839","code":"DbiawtjDKPP","media_type":2,
    "caption":{"text":"hello world"},"user":{"username":"bob"},
    "video_versions":[
     {"width":480,"height":854,"url":"{{CDN}}/low.mp4"},
     {"width":720,"height":1280,"url":"{{CDN}}/high.mp4"}]}}]},
 "reply_threads":[{"thread_items":[{"post":{"pk":"7","media_type":2,"video_versions":[{"url":"{{CDN}}/reply.mp4"}]}}]}],
 "status":"ok"}`

// videoPostAnswer mirrors a real media/<id>/info/ response: the post sits in items[0].
const videoPostAnswer = `{"items":[{"pk":"3954841119435301839","id":"3954841119435301839_123","code":"DbiawtjDKPP","media_type":2,
  "caption":{"text":"hello world"},"user":{"username":"bob"},
  "text_post_app_info":{"linked_inline_media":{"pk":"1","code":"other","media_type":2,
    "video_versions":[{"width":1080,"height":1920,"type":101,"url":"{{CDN}}/linked.mp4"}]}},
  "video_versions":[
   {"width":480,"height":854,"type":102,"url":"{{CDN}}/low.mp4"},
   {"width":720,"height":1280,"type":101,"url":"{{CDN}}/high.mp4"},
   {"width":640,"height":1136,"type":103,"url":"{{CDN}}/mid.mp4"}]}],
 "num_results":1,"status":"ok"}`

func TestDownloadPicksHighestQualityVideoOfThePost(t *testing.T) {
	api := newFakeAPI(t, map[string]string{feedPath: threadAnswer})
	d := newTestDownloader(t, api, writeCookies(t, testCookies))

	video, err := d.Download(t.Context(), "https://www.threads.com/@bob/post/DbiawtjDKPP?xmt=abc")
	if err != nil {
		t.Fatalf("Download() error = %v", err)
	}
	defer func() { _ = os.RemoveAll(filepath.Dir(video.FilePath)) }()

	data, err := os.ReadFile(video.FilePath)
	if err != nil {
		t.Fatalf("read video: %v", err)
	}
	if string(data) != "video:/high.mp4" {
		t.Errorf("downloaded %q, want the post's own 720x1280 rendition", data)
	}
	if video.Title != "hello world" || video.Channel != "bob" {
		t.Errorf("Title/Channel = %q/%q, want hello world/bob", video.Title, video.Channel)
	}

	if len(api.requests) != 1 {
		t.Fatalf("got %d API requests, want 1", len(api.requests))
	}
	req := api.requests[0]
	if req.method != http.MethodGet || req.path != feedPath {
		t.Errorf("request = %s %s, want GET %s", req.method, req.path, feedPath)
	}
	if got := req.header.Get("X-IG-App-ID"); got != appID {
		t.Errorf("X-IG-App-ID = %q, want %q", got, appID)
	}
	if got := req.header.Get("IG-U-DS-USER-ID"); got != "123" {
		t.Errorf("IG-U-DS-USER-ID = %q, want 123", got)
	}
	if !strings.Contains(req.header.Get("User-Agent"), "Android") {
		t.Errorf("User-Agent %q is not an Android client", req.header.Get("User-Agent"))
	}
	// Web cookies make the mobile API answer 404 — only the bearer token goes out.
	if got := req.header.Get("Cookie"); got != "" {
		t.Errorf("Cookie header = %q, want none", got)
	}
	assertBearer(t, req.header.Get("Authorization"), "123", "123:abc:1")
}

func assertBearer(t *testing.T, header, wantUserID, wantSession string) {
	t.Helper()
	token, ok := strings.CutPrefix(header, "Bearer IGT:2:")
	if !ok {
		t.Fatalf("Authorization = %q, want a Bearer IGT:2 token", header)
	}
	raw, err := base64.StdEncoding.DecodeString(token)
	if err != nil {
		t.Fatalf("token is not base64: %v", err)
	}
	var payload struct {
		UserID    string `json:"ds_user_id"`
		SessionID string `json:"sessionid"`
	}
	if err := json.Unmarshal(raw, &payload); err != nil {
		t.Fatalf("token is not JSON: %v", err)
	}
	if payload.UserID != wantUserID || payload.SessionID != wantSession {
		t.Errorf("token = %+v, want ds_user_id %q and URL-decoded sessionid %q", payload, wantUserID, wantSession)
	}
}

func TestDownloadFallsBackToMediaInfo(t *testing.T) {
	api := newFakeAPI(t, map[string]string{infoPath: videoPostAnswer})
	d := newTestDownloader(t, api, writeCookies(t, testCookies))

	video, err := d.Download(t.Context(), "https://www.threads.com/t/DbiawtjDKPP")
	if err != nil {
		t.Fatalf("Download() error = %v", err)
	}
	defer func() { _ = os.RemoveAll(filepath.Dir(video.FilePath)) }()

	data, _ := os.ReadFile(video.FilePath)
	if string(data) != "video:/high.mp4" {
		t.Errorf("downloaded %q, want the post's own video, not the linked one", data)
	}
	if len(api.requests) != 2 || api.requests[0].path != feedPath || api.requests[1].path != infoPath {
		t.Errorf("requests = %+v, want the thread first and media info second", api.requests)
	}
}

func TestDownloadTextPostTakesAttachedVideo(t *testing.T) {
	tests := map[string]string{
		// A video shared into a text post, as Threads renders it inline.
		"quoted attachment": `"text_post_app_info":{"share_info":{"quoted_attachment_post":
			{"pk":"5","media_type":2,"video_versions":[{"width":544,"height":462,"url":"{{CDN}}/attached.mp4"}]}}}`,
		"linked inline media": `"text_post_app_info":{"linked_inline_media":
			{"pk":"5","media_type":2,"video_versions":[{"width":720,"height":1280,"url":"{{CDN}}/attached.mp4"}]}}`,
		"reposted post": `"text_post_app_info":{"share_info":{"reposted_post":
			{"pk":"5","media_type":8,"carousel_media":[{"media_type":2,"video_versions":[{"url":"{{CDN}}/attached.mp4"}]}]}}}`,
		"quoted post": `"text_post_app_info":{"share_info":{"quoted_post":
			{"pk":"5","media_type":2,"video_versions":[{"url":"{{CDN}}/attached.mp4"}]}}}`,
	}
	for name, attachment := range tests {
		t.Run(name, func(t *testing.T) {
			api := newFakeAPI(t, map[string]string{feedPath: `{"containing_thread":{"thread_items":[{"post":{
				"pk":"3954841119435301839","media_type":19,"caption":{"text":"look"},"user":{"username":"mickie"},` +
				attachment + `}}]},"status":"ok"}`})
			d := newTestDownloader(t, api, writeCookies(t, testCookies))

			video, err := d.Download(t.Context(), "https://www.threads.com/t/DbiawtjDKPP")
			if err != nil {
				t.Fatalf("Download() error = %v", err)
			}
			defer func() { _ = os.RemoveAll(filepath.Dir(video.FilePath)) }()

			data, _ := os.ReadFile(video.FilePath)
			if string(data) != "video:/attached.mp4" {
				t.Errorf("downloaded %q, want the attached video", data)
			}
			if video.Title != "look" || video.Channel != "mickie" {
				t.Errorf("Title/Channel = %q/%q, want the outer post's look/mickie", video.Title, video.Channel)
			}
		})
	}
}

func TestDownloadOwnVideoWinsOverAttachment(t *testing.T) {
	api := newFakeAPI(t, map[string]string{feedPath: `{"containing_thread":{"thread_items":[{"post":{
		"pk":"3954841119435301839","media_type":2,"video_versions":[{"url":"{{CDN}}/own.mp4"}],
		"text_post_app_info":{"share_info":{"quoted_post":{"pk":"5","media_type":2,"video_versions":[{"url":"{{CDN}}/quoted.mp4"}]}}}}}]},"status":"ok"}`})
	d := newTestDownloader(t, api, writeCookies(t, testCookies))

	video, err := d.Download(t.Context(), "https://www.threads.com/t/DbiawtjDKPP")
	if err != nil {
		t.Fatalf("Download() error = %v", err)
	}
	defer func() { _ = os.RemoveAll(filepath.Dir(video.FilePath)) }()

	data, _ := os.ReadFile(video.FilePath)
	if string(data) != "video:/own.mp4" {
		t.Errorf("downloaded %q, want the post's own video", data)
	}
}

func TestDownloadCarouselTakesFirstVideo(t *testing.T) {
	api := newFakeAPI(t, map[string]string{infoPath: `{"items":[{
		"pk":"3954841119435301839","media_type":8,"carousel_media":[
			{"media_type":1,"image_versions2":{"candidates":[{"url":"{{CDN}}/a.jpg"}]}},
			{"media_type":2,"video_versions":[{"width":720,"height":1280,"url":"{{CDN}}/carousel.mp4"}]}]}],"status":"ok"}`})
	d := newTestDownloader(t, api, writeCookies(t, testCookies))

	video, err := d.Download(t.Context(), "https://www.threads.com/t/DbiawtjDKPP")
	if err != nil {
		t.Fatalf("Download() error = %v", err)
	}
	defer func() { _ = os.RemoveAll(filepath.Dir(video.FilePath)) }()

	data, _ := os.ReadFile(video.FilePath)
	if string(data) != "video:/carousel.mp4" {
		t.Errorf("downloaded %q, want the carousel video", data)
	}
}

func TestDownloadPhotoPostReportsNoMedia(t *testing.T) {
	api := newFakeAPI(t, map[string]string{infoPath: `{"items":[{
		"pk":"3954841119435301839","media_type":1,"image_versions2":{"candidates":[{"url":"{{CDN}}/a.jpg"}]}}],"status":"ok"}`})
	d := newTestDownloader(t, api, writeCookies(t, testCookies))

	_, err := d.Download(t.Context(), "https://www.threads.com/t/DbiawtjDKPP")
	if !errors.Is(err, domain.ErrNoMedia) {
		t.Errorf("Download() error = %v, want ErrNoMedia", err)
	}
}

func TestDownloadMissingPostReportsUnavailable(t *testing.T) {
	api := newFakeAPI(t, map[string]string{infoPath: `{"items":[],"num_results":0,"status":"ok"}`})
	d := newTestDownloader(t, api, writeCookies(t, testCookies))

	_, err := d.Download(t.Context(), "https://www.threads.com/t/DbiawtjDKPP")
	if !errors.Is(err, domain.ErrContentUnavailable) {
		t.Errorf("Download() error = %v, want ErrContentUnavailable", err)
	}
}

func TestDownloadHTTPErrorIsFailure(t *testing.T) {
	api := newFakeAPI(t, map[string]string{})
	api.answers = nil // every request gets Meta's 404 "something went wrong"
	d := newTestDownloader(t, api, writeCookies(t, testCookies))

	_, err := d.Download(t.Context(), "https://www.threads.com/t/DbiawtjDKPP")
	if !errors.Is(err, domain.ErrDownloadFailed) {
		t.Errorf("Download() error = %v, want ErrDownloadFailed", err)
	}
	if err == nil || !strings.Contains(err.Error(), "status 404") {
		t.Errorf("Download() error = %v, want the HTTP status in the message", err)
	}
}

func TestDownloadUnavailableMediaReportsUnavailable(t *testing.T) {
	api := newFakeAPI(t, nil)
	api.srv.Config.Handler = http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		http.Error(w, `{"message":"Media not found or unavailable","status":"fail"}`, http.StatusBadRequest)
	})
	d := newTestDownloader(t, api, writeCookies(t, testCookies))

	_, err := d.Download(t.Context(), "https://www.threads.com/t/DbiawtjDKPP")
	if !errors.Is(err, domain.ErrContentUnavailable) {
		t.Errorf("Download() error = %v, want ErrContentUnavailable", err)
	}
	if err == nil || !strings.Contains(err.Error(), "Media not found or unavailable") {
		t.Errorf("Download() error = %v, want the API message", err)
	}
}

func TestDownloadWithoutCookiesFailsBeforeNetwork(t *testing.T) {
	api := newFakeAPI(t, map[string]string{})
	d := newTestDownloader(t, api, func() string { return "" })

	_, err := d.Download(t.Context(), "https://www.threads.com/t/DbiawtjDKPP")
	if !errors.Is(err, domain.ErrDownloadFailed) {
		t.Errorf("Download() error = %v, want ErrDownloadFailed", err)
	}
	if !errors.Is(err, errNoSession) {
		t.Errorf("Download() error = %v, want errNoSession", err)
	}
	if len(api.requests) != 0 {
		t.Errorf("made %d requests without a session", len(api.requests))
	}
}

func TestDownloadCookiesWithoutSessionIDFail(t *testing.T) {
	api := newFakeAPI(t, map[string]string{})
	d := newTestDownloader(t, api, writeCookies(t, ".threads.com\tTRUE\t/\tTRUE\t0\tcsrftoken\tx\n"))

	_, err := d.Download(t.Context(), "https://www.threads.com/t/DbiawtjDKPP")
	if !errors.Is(err, errNoSession) {
		t.Errorf("Download() error = %v, want errNoSession", err)
	}
}

func TestDownloadSessionUserIDFallsBackToSessionID(t *testing.T) {
	api := newFakeAPI(t, map[string]string{infoPath: videoPostAnswer})
	d := newTestDownloader(t, api, writeCookies(t, ".threads.com\tTRUE\t/\tTRUE\t0\tsessionid\t777%3Axyz\n"))

	video, err := d.Download(t.Context(), "https://www.threads.com/t/DbiawtjDKPP")
	if err != nil {
		t.Fatalf("Download() error = %v", err)
	}
	defer func() { _ = os.RemoveAll(filepath.Dir(video.FilePath)) }()

	assertBearer(t, api.requests[0].header.Get("Authorization"), "777", "777:xyz")
}

func TestDownloadSurfacesAPIFailureMessage(t *testing.T) {
	api := newFakeAPI(t, map[string]string{infoPath: `{"message":"login_required","status":"fail"}`})
	d := newTestDownloader(t, api, writeCookies(t, testCookies))

	_, err := d.Download(t.Context(), "https://www.threads.com/t/DbiawtjDKPP")
	if !errors.Is(err, domain.ErrDownloadFailed) {
		t.Errorf("Download() error = %v, want ErrDownloadFailed", err)
	}
	if err == nil || !strings.Contains(err.Error(), "login_required") {
		t.Errorf("Download() error = %v, want the API message", err)
	}
}

func TestDownloadShareLinkUsesResolveQuery(t *testing.T) {
	api := newFakeAPI(t, map[string]string{
		resolveShareDocID: `{"data":{"__typename":"Query","xth_resolve_share_url":{"error_message":null,
			"original_content_url":"https://www.threads.com/@bob/post/DbiawtjDKPP?xmt=abc&slof=1"}},"extensions":{"is_final":true}}`,
		feedPath: threadAnswer,
	})
	d := newTestDownloader(t, api, writeCookies(t, testCookies))

	video, err := d.Download(t.Context(), "https://www.threads.com/share/ShArE123")
	if err != nil {
		t.Fatalf("Download() error = %v", err)
	}
	defer func() { _ = os.RemoveAll(filepath.Dir(video.FilePath)) }()

	if len(api.requests) != 2 {
		t.Fatalf("got %d requests, want resolve + thread", len(api.requests))
	}
	resolve := api.requests[0]
	if resolve.method != http.MethodPost || resolve.path != graphQLPath {
		t.Errorf("resolve request = %s %s, want POST %s", resolve.method, resolve.path, graphQLPath)
	}
	var vars struct {
		Input struct {
			ShortCode string `json:"short_code"`
		} `json:"input"`
	}
	if err := json.Unmarshal([]byte(resolve.variables), &vars); err != nil {
		t.Fatalf("variables are not JSON: %v", err)
	}
	if vars.Input.ShortCode != "ShArE123" {
		t.Errorf("short_code = %q, want ShArE123", vars.Input.ShortCode)
	}
	assertBearer(t, resolve.header.Get("Authorization"), "123", "123:abc:1")
}

func TestDownloadShareLinkResolveError(t *testing.T) {
	api := newFakeAPI(t, map[string]string{
		resolveShareDocID: `{"errors":[{"message":"Unauthorized logged out query.","severity":"CRITICAL","code":1675002}]}`,
	})
	d := newTestDownloader(t, api, writeCookies(t, testCookies))

	_, err := d.Download(t.Context(), "https://www.threads.com/share/ShArE123")
	if err == nil || !strings.Contains(err.Error(), "Unauthorized logged out query") {
		t.Errorf("Download() error = %v, want the GraphQL message", err)
	}
}

func TestSupports(t *testing.T) {
	d := New(func() string { return "" }, slog.Default())
	if !d.Supports(domain.PlatformThreads) {
		t.Error("should support PlatformThreads")
	}
	if d.Supports(domain.PlatformInstagram) {
		t.Error("should not support PlatformInstagram")
	}
}
