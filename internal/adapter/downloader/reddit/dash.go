package reddit

import (
	"encoding/xml"
	"fmt"
	"html"
	"net/url"
	"strings"
)

const defaultMaxVideoRes = 720

type mpdDocument struct {
	Periods []mpdPeriod `xml:"Period"`
}

type mpdPeriod struct {
	AdaptationSets []mpdAdaptationSet `xml:"AdaptationSet"`
}

type mpdAdaptationSet struct {
	ContentType     string              `xml:"contentType,attr"`
	MimeType        string              `xml:"mimeType,attr"`
	BaseURL         string              `xml:"BaseURL"`
	Representations []mpdRepresentation `xml:"Representation"`
}

type mpdRepresentation struct {
	ID        string `xml:"id,attr"`
	MimeType  string `xml:"mimeType,attr"`
	Codecs    string `xml:"codecs,attr"`
	Width     int    `xml:"width,attr"`
	Height    int    `xml:"height,attr"`
	Bandwidth int    `xml:"bandwidth,attr"`
	BaseURL   string `xml:"BaseURL"`
}

// parseDASHManifest parses a v.redd.it DASHPlaylist.mpd document and returns
// the best video stream URL (capped at maxRes on the short edge) and the best
// audio stream URL (empty if the video has no audio track).
func parseDASHManifest(data []byte, manifestURL string, maxRes int) (videoURL, audioURL string, err error) {
	if maxRes <= 0 {
		maxRes = defaultMaxVideoRes
	}
	base, err := url.Parse(manifestURL)
	if err != nil {
		return "", "", fmt.Errorf("parse manifest url: %w", err)
	}

	var doc mpdDocument
	if err := xml.Unmarshal(data, &doc); err != nil {
		return "", "", fmt.Errorf("decode DASH manifest: %w", err)
	}

	var videos []dashTrack
	var audios []dashTrack

	for _, period := range doc.Periods {
		for _, set := range period.AdaptationSets {
			setKind := classifyAdaptationSet(set.ContentType, set.MimeType)
			for _, rep := range set.Representations {
				rawRef := strings.TrimSpace(rep.BaseURL)
				if rawRef == "" {
					rawRef = strings.TrimSpace(set.BaseURL)
				}
				if rawRef == "" {
					continue
				}
				resolved, err := resolveManifestRef(base, rawRef)
				if err != nil {
					continue
				}

				kind := setKind
				if kind == "" {
					kind = classifyAdaptationSet("", rep.MimeType)
				}
				if kind == "" {
					kind = classifyByFilename(rawRef)
				}

				t := dashTrack{
					url:       resolved,
					codecs:    strings.ToLower(rep.Codecs),
					width:     rep.Width,
					height:    rep.Height,
					bandwidth: rep.Bandwidth,
				}
				switch kind {
				case "video":
					videos = append(videos, t)
				case "audio":
					audios = append(audios, t)
				}
			}
		}
	}

	if len(videos) == 0 {
		return "", "", fmt.Errorf("DASH manifest contains no video tracks")
	}

	bestVideo := pickBestVideo(videos, maxRes)
	videoURL = bestVideo.url

	if len(audios) > 0 {
		bestAudio := audios[0]
		for _, a := range audios[1:] {
			bestIsAAC := strings.HasPrefix(bestAudio.codecs, "mp4a")
			candIsAAC := strings.HasPrefix(a.codecs, "mp4a")
			if candIsAAC != bestIsAAC {
				if candIsAAC {
					bestAudio = a
				}
				continue
			}
			if a.bandwidth > bestAudio.bandwidth {
				bestAudio = a
			}
		}
		audioURL = bestAudio.url
	}

	return videoURL, audioURL, nil
}

type dashTrack struct {
	url       string
	codecs    string
	width     int
	height    int
	bandwidth int
}

func pickBestVideo(items []dashTrack, maxRes int) dashTrack {
	bestIdx := -1
	bestScore := func(t dashTrack) (withinCap bool, isAVC bool, shortEdge int, bw int) {
		short := shortDimension(t.width, t.height)
		withinCap = short == 0 || short <= maxRes
		isAVC = t.codecs == "" || strings.HasPrefix(t.codecs, "avc1")
		return withinCap, isAVC, short, t.bandwidth
	}

	for i, cand := range items {
		if bestIdx == -1 {
			bestIdx = i
			continue
		}
		best := items[bestIdx]
		cCap, cAVC, cShort, cBW := bestScore(cand)
		bCap, bAVC, bShort, bBW := bestScore(best)

		// Prefer tracks within the resolution cap.
		if cCap != bCap {
			if cCap {
				bestIdx = i
			}
			continue
		}

		// When all tracks exceed the cap, pick the smallest resolution to stay under Telegram limits.
		if !cCap {
			if cShort != bShort {
				if cShort < bShort {
					bestIdx = i
				}
				continue
			}
			if cAVC != bAVC {
				if cAVC {
					bestIdx = i
				}
				continue
			}
			if cBW < bBW {
				bestIdx = i
			}
			continue
		}

		// Both within cap: prefer H.264, then highest short-edge resolution, then bandwidth.
		if cAVC != bAVC {
			if cAVC {
				bestIdx = i
			}
			continue
		}
		if cShort != bShort {
			if cShort > bShort {
				bestIdx = i
			}
			continue
		}
		if cBW > bBW {
			bestIdx = i
		}
	}

	return items[bestIdx]
}

func shortDimension(w, h int) int {
	switch {
	case w > 0 && h > 0:
		if w < h {
			return w
		}
		return h
	case h > 0:
		return h
	default:
		return w
	}
}

func classifyAdaptationSet(contentType, mimeType string) string {
	ct := strings.ToLower(strings.TrimSpace(contentType))
	if ct == "video" || ct == "audio" {
		return ct
	}
	mt := strings.ToLower(strings.TrimSpace(mimeType))
	switch {
	case strings.HasPrefix(mt, "video/"):
		return "video"
	case strings.HasPrefix(mt, "audio/"):
		return "audio"
	default:
		return ""
	}
}

func classifyByFilename(ref string) string {
	lower := strings.ToLower(ref)
	if strings.Contains(lower, "audio") {
		return "audio"
	}
	if strings.HasSuffix(lower, ".mp4") || strings.Contains(lower, ".mp4?") {
		return "video"
	}
	return ""
}

func resolveManifestRef(base *url.URL, rawRef string) (string, error) {
	ref, err := url.Parse(html.UnescapeString(rawRef))
	if err != nil {
		return "", err
	}
	return base.ResolveReference(ref).String(), nil
}
