package telegram

import (
	"bytes"
	"regexp"
	"strconv"
	"strings"
	"time"
	"unicode"
	"unicode/utf8"
)

const netscapeCookieHeader = "# Netscape HTTP Cookie File"

var (
	cookieExpiryPattern = regexp.MustCompile(`^[0-9]+(?:\.[0-9]+)?$`)
	cookieHostPattern   = regexp.MustCompile(`^[a-z0-9-]+(?:\.[a-z0-9-]+)*$`)
	cookieNamePattern   = regexp.MustCompile(`^[!#$%&'*+.^_\x60|~0-9A-Za-z-]*$`)
)

func prepareCookieUpload(data []byte, site string, now time.Time) ([]byte, string) {
	const invalidFormat = "Не удалось прочитать cookies в формате Netscape."
	if !utf8.Valid(data) || bytes.IndexByte(data, 0) >= 0 {
		return nil, invalidFormat
	}

	data = bytes.TrimLeft(bytes.TrimPrefix(data, []byte("\uFEFF")), "\r\n")
	hasRows, hasUsableCookies := false, false
	for line := range strings.SplitSeq(string(data), "\n") {
		line = strings.TrimSuffix(line, "\r")
		if strings.TrimSpace(line) == "" || (strings.HasPrefix(line, "#") && !strings.HasPrefix(line, "#HttpOnly_")) {
			continue
		}

		fields := strings.Split(strings.TrimPrefix(line, "#HttpOnly_"), "\t")
		if len(fields) != 7 || !strings.HasPrefix(fields[2], "/") ||
			strings.IndexFunc(line, func(r rune) bool { return r != '\t' && unicode.IsControl(r) }) >= 0 {
			return nil, invalidFormat
		}
		host := strings.TrimPrefix(strings.ToLower(fields[0]), ".")
		if !cookieHostPattern.MatchString(host) || !cookieNamePattern.MatchString(fields[5]) {
			return nil, invalidFormat
		}
		subdomains := "FALSE"
		if strings.HasPrefix(fields[0], ".") {
			subdomains = "TRUE"
		}
		if fields[1] != subdomains || (fields[3] != "TRUE" && fields[3] != "FALSE") {
			return nil, invalidFormat
		}
		var expires float64
		if fields[4] != "" {
			var err error
			expires, err = strconv.ParseFloat(fields[4], 64)
			if err != nil || !cookieExpiryPattern.MatchString(fields[4]) {
				return nil, invalidFormat
			}
		}

		hasRows = true
		if cookieHostMatches(host, site) && fields[5] != "" &&
			strings.TrimSpace(fields[6]) != "" && (expires == 0 || expires > float64(now.Unix())) {
			hasUsableCookies = true
		}
	}
	if !hasRows {
		return nil, "В файле нет cookies."
	}
	if !hasUsableCookies {
		return nil, "В файле нет непустых cookies для этого сервиса с действующим сроком."
	}
	if !bytes.HasPrefix(data, []byte(netscapeCookieHeader)) && !bytes.HasPrefix(data, []byte("# HTTP Cookie File")) {
		data = append([]byte(netscapeCookieHeader+"\n"), data...)
	}
	return data, ""
}

func cookieHostMatches(host, site string) bool {
	if host == site || strings.HasSuffix(host, "."+site) {
		return true
	}
	return site == "threads.com" && (host == "threads.net" || strings.HasSuffix(host, ".threads.net") ||
		host == "instagram.com" || strings.HasSuffix(host, ".instagram.com"))
}
