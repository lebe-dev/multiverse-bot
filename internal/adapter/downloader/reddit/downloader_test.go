package reddit

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

func TestSupports(t *testing.T) {
	d := New("", nil, slog.Default())
	if !d.Supports(domain.PlatformReddit) {
		t.Error("expected PlatformReddit to be supported")
	}
	for _, p := range []domain.Platform{
		domain.PlatformYouTube,
		domain.PlatformInstagram,
		domain.PlatformTwitter,
		domain.PlatformThreads,
		domain.PlatformGiphy,
	} {
		if d.Supports(p) {
			t.Errorf("expected %v not to be supported", p)
		}
	}
}

func TestExtractPostID(t *testing.T) {
	tests := []struct {
		raw  string
		want string
	}{
		{"https://www.reddit.com/r/golang/comments/1abc2de/my_post/", "1abc2de"},
		{"https://old.reddit.com/r/golang/comments/1abc2de", "1abc2de"},
		{"https://www.reddit.com/u/alice/comments/1abc2de/post/", "1abc2de"},
		{"https://www.reddit.com/user/alice/comments/1abc2de/", "1abc2de"},
		{"https://www.reddit.com/comments/1abc2de/", "1abc2de"},
		{"https://www.reddit.com/gallery/1abc2de", "1abc2de"},
		{"https://redd.it/1abc2de", "1abc2de"},
		{"https://www.reddit.com/over18?dest=https%3A%2F%2Fwww.reddit.com%2Fr%2Fnsfw%2Fcomments%2F1abc2de%2Fpost%2F", "1abc2de"},
		{"https://www.reddit.com/r/golang/s/AbCdEf1234", ""},
		{"https://v.redd.it/abcdef123456", ""},
		{"https://example.com/comments/1abc2de", ""},
	}
	for _, tt := range tests {
		u, err := url.Parse(tt.raw)
		if err != nil {
			t.Fatalf("url.Parse(%q): %v", tt.raw, err)
		}
		if got := extractPostID(u); got != tt.want {
			t.Errorf("extractPostID(%q) = %q, want %q", tt.raw, got, tt.want)
		}
	}
}

func TestExtractVRedditID(t *testing.T) {
	tests := []struct {
		raw  string
		want string
	}{
		{"https://v.redd.it/abcdef123456", "abcdef123456"},
		{"https://v.redd.it/abcdef123456/DASH_720.mp4", "abcdef123456"},
		{"https://www.reddit.com/video/abcdef123456", "abcdef123456"},
		{"https://www.reddit.com/r/golang/comments/1abc2de/", ""},
	}
	for _, tt := range tests {
		u, err := url.Parse(tt.raw)
		if err != nil {
			t.Fatalf("url.Parse(%q): %v", tt.raw, err)
		}
		if got := extractVRedditID(u); got != tt.want {
			t.Errorf("extractVRedditID(%q) = %q, want %q", tt.raw, got, tt.want)
		}
	}
}

func TestLoadRedditCookies(t *testing.T) {
	dir := t.TempDir()
	path := filepath.Join(dir, "reddit-cookies.txt")
	now := time.Unix(1_700_000_000, 0)

	content := strings.Join([]string{
		"# Netscape HTTP Cookie File",
		".reddit.com\tTRUE\t/\tTRUE\t1800000000\treddit_session\tvalid_sess",
		"#HttpOnly_.www.reddit.com\tTRUE\t/\tTRUE\t0\ttoken_v2\tjwt_token",
		".reddit.com\tTRUE\t/\tTRUE\t1600000000\texpired_cookie\told",
		".youtube.com\tTRUE\t/\tTRUE\t1800000000\tSID\tnot_reddit",
	}, "\n")
	if err := os.WriteFile(path, []byte(content), 0600); err != nil {
		t.Fatal(err)
	}

	got, err := loadRedditCookies(path, now)
	if err != nil {
		t.Fatalf("loadRedditCookies: %v", err)
	}
	for _, want := range []string{"reddit_session=valid_sess", "token_v2=jwt_token", "over18=1"} {
		if !strings.Contains(got, want) {
			t.Errorf("cookie header %q missing %q", got, want)
		}
	}
	for _, forbidden := range []string{"expired_cookie", "SID="} {
		if strings.Contains(got, forbidden) {
			t.Errorf("cookie header %q must not contain %q", got, forbidden)
		}
	}
}

func TestParseDASHManifest(t *testing.T) {
	t.Run("landscape picks 720p H264 and best audio", func(t *testing.T) {
		mpd := `<?xml version="1.0" encoding="UTF-8"?>
<MPD>
  <Period>
    <AdaptationSet contentType="video" mimeType="video/mp4">
      <Representation id="1" codecs="avc1.4d401e" width="640" height="360" bandwidth="500000">
        <BaseURL>CMAF_360.mp4</BaseURL>
      </Representation>
      <Representation id="2" codecs="avc1.4d401f" width="1280" height="720" bandwidth="2000000">
        <BaseURL>CMAF_720.mp4</BaseURL>
      </Representation>
      <Representation id="3" codecs="avc1.640028" width="1920" height="1080" bandwidth="4500000">
        <BaseURL>CMAF_1080.mp4</BaseURL>
      </Representation>
    </AdaptationSet>
    <AdaptationSet contentType="audio" mimeType="audio/mp4">
      <Representation id="4" codecs="mp4a.40.2" bandwidth="64000">
        <BaseURL>CMAF_AUDIO_64.mp4</BaseURL>
      </Representation>
      <Representation id="5" codecs="mp4a.40.2" bandwidth="128000">
        <BaseURL>CMAF_AUDIO_128.mp4</BaseURL>
      </Representation>
    </AdaptationSet>
  </Period>
</MPD>`
		v, a, err := parseDASHManifest([]byte(mpd), "https://v.redd.it/abc123/DASHPlaylist.mpd", 720)
		if err != nil {
			t.Fatalf("parseDASHManifest: %v", err)
		}
		if v != "https://v.redd.it/abc123/CMAF_720.mp4" {
			t.Errorf("videoURL = %q, want CMAF_720.mp4", v)
		}
		if a != "https://v.redd.it/abc123/CMAF_AUDIO_128.mp4" {
			t.Errorf("audioURL = %q, want CMAF_AUDIO_128.mp4", a)
		}
	})

	t.Run("vertical 720x1280 matches 720 cap", func(t *testing.T) {
		mpd := `<?xml version="1.0" encoding="UTF-8"?>
<MPD>
  <Period>
    <AdaptationSet contentType="video" mimeType="video/mp4">
      <Representation id="1" codecs="avc1.4d401f" width="720" height="1280" bandwidth="2000000">
        <BaseURL>DASH_720.mp4</BaseURL>
      </Representation>
      <Representation id="2" codecs="avc1.640028" width="1080" height="1920" bandwidth="4500000">
        <BaseURL>DASH_1080.mp4</BaseURL>
      </Representation>
    </AdaptationSet>
  </Period>
</MPD>`
		v, a, err := parseDASHManifest([]byte(mpd), "https://v.redd.it/vert/DASHPlaylist.mpd", 720)
		if err != nil {
			t.Fatalf("parseDASHManifest: %v", err)
		}
		if v != "https://v.redd.it/vert/DASH_720.mp4" {
			t.Errorf("videoURL = %q, want DASH_720.mp4", v)
		}
		if a != "" {
			t.Errorf("audioURL = %q, want empty for silent video", a)
		}
	})

	t.Run("all tracks above cap picks smallest", func(t *testing.T) {
		mpd := `<?xml version="1.0" encoding="UTF-8"?>
<MPD>
  <Period>
    <AdaptationSet contentType="video" mimeType="video/mp4">
      <Representation id="1" codecs="avc1.640028" width="1920" height="1080" bandwidth="4000000">
        <BaseURL>DASH_1080.mp4</BaseURL>
      </Representation>
      <Representation id="2" codecs="avc1.640033" width="3840" height="2160" bandwidth="8000000">
        <BaseURL>DASH_2160.mp4</BaseURL>
      </Representation>
    </AdaptationSet>
  </Period>
</MPD>`
		v, _, err := parseDASHManifest([]byte(mpd), "https://v.redd.it/4k/DASHPlaylist.mpd", 720)
		if err != nil {
			t.Fatalf("parseDASHManifest: %v", err)
		}
		if v != "https://v.redd.it/4k/DASH_1080.mp4" {
			t.Errorf("videoURL = %q, want DASH_1080.mp4", v)
		}
	})
}

func TestParsePostJSON(t *testing.T) {
	t.Run("native video post", func(t *testing.T) {
		body := `[{"data":{"children":[{"data":{
			"title":"Cool &amp; Fast",
			"secure_media":{"reddit_video":{
				"dash_url":"https://v.redd.it/xyz/DASHPlaylist.mpd?a=1&amp;b=2",
				"fallback_url":"https://v.redd.it/xyz/DASH_720.mp4",
				"is_gif":false
			}}
		}}]}}]`
		m, err := parsePostJSON([]byte(body))
		if err != nil {
			t.Fatalf("parsePostJSON: %v", err)
		}
		if m.Kind != mediaKindVideo || m.Title != "Cool & Fast" {
			t.Fatalf("unexpected media: %+v", m)
		}
		if m.Video.DASHURL != "https://v.redd.it/xyz/DASHPlaylist.mpd?a=1&b=2" {
			t.Errorf("DASHURL = %q", m.Video.DASHURL)
		}
		if m.Video.IsGIF {
			t.Error("expected IsGIF=false")
		}
	})

	t.Run("crosspost inherits parent video", func(t *testing.T) {
		body := `[{"data":{"children":[{"data":{
			"title":"Crosspost Title",
			"crosspost_parent_list":[{
				"title":"Parent Title",
				"secure_media":{"reddit_video":{
					"dash_url":"https://v.redd.it/parent/DASHPlaylist.mpd",
					"is_gif":true
				}}
			}]
		}}]}}]`
		m, err := parsePostJSON([]byte(body))
		if err != nil {
			t.Fatalf("parsePostJSON: %v", err)
		}
		if m.Title != "Crosspost Title" || !m.Video.IsGIF || m.Video.DASHURL != "https://v.redd.it/parent/DASHPlaylist.mpd" {
			t.Errorf("unexpected crosspost media: %+v / %+v", m, m.Video)
		}
	})

	t.Run("gallery preserves order", func(t *testing.T) {
		body := `[{"data":{"children":[{"data":{
			"title":"Album",
			"is_gallery":true,
			"gallery_data":{"items":[{"media_id":"second"},{"media_id":"first"}]},
			"media_metadata":{
				"first":{"status":"valid","e":"Image","m":"image/png","s":{"u":"https://i.redd.it/1.png"}},
				"second":{"status":"valid","e":"AnimatedImage","m":"image/gif","s":{"mp4":"https://preview.redd.it/2.mp4"}}
			}
		}}]}}]`
		m, err := parsePostJSON([]byte(body))
		if err != nil {
			t.Fatalf("parsePostJSON: %v", err)
		}
		if m.Kind != mediaKindItems || len(m.Items) != 2 {
			t.Fatalf("unexpected gallery: %+v", m)
		}
		if m.Items[0].Type != domain.MediaAnimation || m.Items[0].Ext != ".mp4" {
			t.Errorf("item[0] = %+v, want animation .mp4", m.Items[0])
		}
		if m.Items[1].Type != domain.MediaPhoto || m.Items[1].Ext != ".png" {
			t.Errorf("item[1] = %+v, want photo .png", m.Items[1])
		}
	})

	t.Run("gif prefers mp4 preview variant", func(t *testing.T) {
		body := `[{"data":{"children":[{"data":{
			"title":"Funny GIF",
			"url_overridden_by_dest":"https://i.redd.it/anim.gif",
			"post_hint":"image",
			"preview":{"images":[{"variants":{"mp4":{"source":{"url":"https://preview.redd.it/anim.mp4?format=mp4"}}}}]}
		}}]}}]`
		m, err := parsePostJSON([]byte(body))
		if err != nil {
			t.Fatalf("parsePostJSON: %v", err)
		}
		if len(m.Items) != 1 || m.Items[0].Type != domain.MediaAnimation || m.Items[0].Ext != ".mp4" {
			t.Errorf("unexpected gif media: %+v", m)
		}
	})

	t.Run("removed post returns ErrContentUnavailable", func(t *testing.T) {
		body := `[{"data":{"children":[{"data":{
			"title":"Deleted",
			"removed_by_category":"moderator"
		}}]}}]`
		_, err := parsePostJSON([]byte(body))
		if !errors.Is(err, domain.ErrContentUnavailable) {
			t.Errorf("err = %v, want ErrContentUnavailable", err)
		}
	})

	t.Run("text post returns ErrNoMedia", func(t *testing.T) {
		body := `[{"data":{"children":[{"data":{
			"title":"Discussion",
			"is_self":true,
			"domain":"self.golang"
		}}]}}]`
		_, err := parsePostJSON([]byte(body))
		if !errors.Is(err, domain.ErrNoMedia) {
			t.Errorf("err = %v, want ErrNoMedia", err)
		}
	})

	t.Run("external video host defers to fallback", func(t *testing.T) {
		body := `[{"data":{"children":[{"data":{
			"title":"External Clip",
			"domain":"streamable.com",
			"post_hint":"rich:video",
			"url":"https://streamable.com/abc123"
		}}]}}]`
		_, err := parsePostJSON([]byte(body))
		if err == nil {
			t.Fatal("expected error for external host")
		}
		if errors.Is(err, domain.ErrNoMedia) || errors.Is(err, domain.ErrContentUnavailable) {
			t.Errorf("external host must not return definitive error, got %v", err)
		}
	})
}

func TestDownloadMedia_EndToEnd(t *testing.T) {
	t.Run("video with audio mux and per-chat cookies", func(t *testing.T) {
		var gotCookie string
		var srvURL string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			switch r.URL.Path {
			case "/comments/1abc2de.json":
				gotCookie = r.Header.Get("Cookie")
				_, _ = fmt.Fprintf(w, `[{"data":{"children":[{"data":{
					"title":"Demo Video",
					"secure_media":{"reddit_video":{
						"dash_url":"%s/v/DASHPlaylist.mpd",
						"is_gif":false
					}}
				}}]}}]`, srvURL)
			case "/v/DASHPlaylist.mpd":
				_, _ = w.Write([]byte(`<?xml version="1.0"?>
<MPD><Period>
  <AdaptationSet contentType="video" mimeType="video/mp4">
    <Representation codecs="avc1.4d401f" width="1280" height="720" bandwidth="1500000">
      <BaseURL>CMAF_720.mp4</BaseURL>
    </Representation>
  </AdaptationSet>
  <AdaptationSet contentType="audio" mimeType="audio/mp4">
    <Representation codecs="mp4a.40.2" bandwidth="128000">
      <BaseURL>CMAF_AUDIO_128.mp4</BaseURL>
    </Representation>
  </AdaptationSet>
</Period></MPD>`))
			case "/v/CMAF_720.mp4":
				_, _ = w.Write([]byte("VIDEO-BYTES"))
			case "/v/CMAF_AUDIO_128.mp4":
				_, _ = w.Write([]byte("AUDIO-BYTES"))
			default:
				http.NotFound(w, r)
			}
		}))
		defer srv.Close()
		srvURL = srv.URL

		cookieDir := t.TempDir()
		chat1Cookie := filepath.Join(cookieDir, "chat1.txt")
		chat2Cookie := filepath.Join(cookieDir, "chat2.txt")
		_ = os.WriteFile(chat1Cookie, []byte(".reddit.com\tTRUE\t/\tTRUE\t0\treddit_session\tchat1_token\n"), 0600)
		_ = os.WriteFile(chat2Cookie, []byte(".reddit.com\tTRUE\t/\tTRUE\t0\treddit_session\tchat2_token\n"), 0600)

		cookieFn := func(ctx context.Context) string {
			if id, ok := domain.ChatIDFromContext(ctx); ok && id == 42 {
				return chat1Cookie
			}
			if id, ok := domain.ChatIDFromContext(ctx); ok && id == 99 {
				return chat2Cookie
			}
			return ""
		}

		d := New("test-ua", cookieFn, slog.Default())
		d.client.apiClient = srv.Client()
		d.client.cdnClient = srv.Client()
		d.client.apiHosts = []string{srv.URL}
		var muxedVideo, muxedAudio bool
		d.mux = func(_ context.Context, videoPath, audioPath, outPath string) error {
			vBytes, err := os.ReadFile(videoPath)
			if err != nil {
				return err
			}
			aBytes, err := os.ReadFile(audioPath)
			if err != nil {
				return err
			}
			muxedVideo = string(vBytes) == "VIDEO-BYTES"
			muxedAudio = string(aBytes) == "AUDIO-BYTES"
			return os.WriteFile(outPath, append(vBytes, aBytes...), 0600)
		}

		ctx := domain.WithChatID(context.Background(), 42)
		res, err := d.DownloadMedia(ctx, "https://www.reddit.com/r/test/comments/1abc2de/demo/")
		if err != nil {
			t.Fatalf("DownloadMedia: %v", err)
		}
		defer func() { _ = os.RemoveAll(filepath.Dir(res.Items[0].FilePath)) }()

		if !strings.Contains(gotCookie, "reddit_session=chat1_token") {
			t.Errorf("expected chat 42 cookie, got %q", gotCookie)
		}
		if strings.Contains(gotCookie, "chat2_token") {
			t.Errorf("must not leak chat 99 cookie, got %q", gotCookie)
		}
		if !muxedVideo || !muxedAudio {
			t.Errorf("expected both video and audio to be muxed (video=%v audio=%v)", muxedVideo, muxedAudio)
		}
		if len(res.Items) != 1 || res.Items[0].Type != domain.MediaVideo {
			t.Fatalf("unexpected items: %+v", res.Items)
		}
		if res.Title != "Demo Video" {
			t.Errorf("Title = %q, want Demo Video", res.Title)
		}
	})

	t.Run("private subreddit 403 maps to ErrContentUnavailable", func(t *testing.T) {
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
			w.WriteHeader(http.StatusForbidden)
			_, _ = w.Write([]byte(`{"reason":"private","message":"Forbidden","error":403}`))
		}))
		defer srv.Close()

		d := New("test-ua", nil, slog.Default())
		d.client.apiClient = srv.Client()
		d.client.apiHosts = []string{srv.URL}

		_, err := d.DownloadMedia(context.Background(), "https://www.reddit.com/r/secret/comments/1abc2de/")
		if !errors.Is(err, domain.ErrContentUnavailable) {
			t.Errorf("err = %v, want ErrContentUnavailable", err)
		}
	})

	t.Run("fallback to second api host when first returns 403 block", func(t *testing.T) {
		blocked := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
			w.WriteHeader(http.StatusForbidden)
			_, _ = w.Write([]byte(`<html>Whoa there, pardner!</html>`))
		}))
		defer blocked.Close()

		var okURL string
		okSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			switch r.URL.Path {
			case "/comments/1abc2de.json":
				_, _ = fmt.Fprintf(w, `[{"data":{"children":[{"data":{
					"title":"Photo",
					"post_hint":"image",
					"url_overridden_by_dest":"%s/img.jpg"
				}}]}}]`, okURL)
			case "/img.jpg":
				_, _ = w.Write([]byte("JPEGDATA"))
			default:
				http.NotFound(w, r)
			}
		}))
		defer okSrv.Close()
		okURL = okSrv.URL

		d := New("test-ua", nil, slog.Default())
		d.client.apiClient = okSrv.Client()
		d.client.cdnClient = okSrv.Client()
		d.client.apiHosts = []string{blocked.URL, okSrv.URL}

		res, err := d.DownloadMedia(context.Background(), "https://www.reddit.com/r/pics/comments/1abc2de/")
		if err != nil {
			t.Fatalf("DownloadMedia: %v", err)
		}
		defer func() { _ = os.RemoveAll(filepath.Dir(res.Items[0].FilePath)) }()

		if len(res.Items) != 1 || res.Items[0].Type != domain.MediaPhoto {
			t.Fatalf("unexpected items: %+v", res.Items)
		}
	})

	t.Run("direct v.redd.it falls back to CDN manifest when redirect fails", func(t *testing.T) {
		var srvURL string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			switch r.URL.Path {
			case "/xyz987/DASHPlaylist.mpd":
				_, _ = w.Write([]byte(`<?xml version="1.0"?>
<MPD><Period>
  <AdaptationSet contentType="video" mimeType="video/mp4">
    <Representation codecs="avc1.4d401f" width="1280" height="720" bandwidth="1500000">
      <BaseURL>DASH_720.mp4</BaseURL>
    </Representation>
  </AdaptationSet>
</Period></MPD>`))
			case "/xyz987/DASH_720.mp4":
				_, _ = w.Write([]byte("DIRECT-VIDEO"))
			default:
				http.Error(w, "blocked", http.StatusForbidden)
			}
		}))
		defer srv.Close()
		srvURL = srv.URL

		d := New("test-ua", nil, slog.Default())
		d.client.apiClient = srv.Client()
		d.client.cdnClient = srv.Client()
		d.client.vredditBase = srvURL
		d.mux = func(_ context.Context, videoPath, _ string, outPath string) error {
			data, err := os.ReadFile(videoPath)
			if err != nil {
				return err
			}
			return os.WriteFile(outPath, data, 0600)
		}

		res, err := d.DownloadMedia(context.Background(), "https://v.redd.it/xyz987")
		if err != nil {
			t.Fatalf("DownloadMedia: %v", err)
		}
		defer func() { _ = os.RemoveAll(filepath.Dir(res.Items[0].FilePath)) }()

		if len(res.Items) != 1 || res.Items[0].Size != int64(len("DIRECT-VIDEO")) {
			t.Fatalf("unexpected items: %+v", res.Items)
		}
	})

	t.Run("share link redirecting through over18 extracts post id", func(t *testing.T) {
		var srvURL string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			switch r.URL.Path {
			case "/r/nsfw/s/ShareToken":
				http.Redirect(w, r, "https://www.reddit.com/over18?dest="+url.QueryEscape("https://www.reddit.com/r/nsfw/comments/1nsfw99/clip/"), http.StatusFound)
			case "/comments/1nsfw99.json":
				_, _ = fmt.Fprintf(w, `[{"data":{"children":[{"data":{
					"title":"NSFW GIF",
					"post_hint":"image",
					"url_overridden_by_dest":"%s/clip.gif"
				}}]}}]`, srvURL)
			case "/clip.gif":
				_, _ = w.Write([]byte("GIF89a"))
			default:
				http.NotFound(w, r)
			}
		}))
		defer srv.Close()
		srvURL = srv.URL

		d := New("test-ua", nil, slog.Default())
		d.client.apiClient = &http.Client{
			Transport: srv.Client().Transport,
			CheckRedirect: func(*http.Request, []*http.Request) error {
				return http.ErrUseLastResponse
			},
		}
		d.client.cdnClient = srv.Client()
		d.client.apiHosts = []string{srv.URL}

		res, err := d.DownloadMedia(context.Background(), srv.URL+"/r/nsfw/s/ShareToken")
		if err != nil {
			t.Fatalf("DownloadMedia: %v", err)
		}
		defer func() { _ = os.RemoveAll(filepath.Dir(res.Items[0].FilePath)) }()

		if len(res.Items) != 1 || res.Items[0].Type != domain.MediaAnimation {
			t.Fatalf("unexpected items: %+v", res.Items)
		}
		if res.Title != "NSFW GIF" {
			t.Errorf("Title = %q, want NSFW GIF", res.Title)
		}
	})

	t.Run("preview.redd.it format=mp4 detected as animation", func(t *testing.T) {
		mt, ext := mediaTypeFromURL("https://preview.redd.it/abc123.gif?format=mp4&s=deadbeef")
		if mt != domain.MediaAnimation || ext != ".mp4" {
			t.Errorf("mediaTypeFromURL = (%v, %q), want (MediaAnimation, .mp4)", mt, ext)
		}
	})
}
