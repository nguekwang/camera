// Command b2media-backend is the authenticated API between the B2 Media
// Android app and a private Backblaze B2 bucket. The B2 application key stays
// on this server; the app only receives short-lived download tokens.
package main

import (
	"crypto/sha256"
	"fmt"
	"log"
	"net/http"
	"os"
	"strconv"
	"strings"
	"time"
)

func env(key, def string) string {
	if v := os.Getenv(key); v != "" {
		return v
	}
	return def
}

// parseTokens reads APP_TOKENS: "read:TOKEN,write:TOKEN2".
func parseTokens(spec string) (map[[32]byte]Role, error) {
	out := map[[32]byte]Role{}
	for _, item := range strings.Split(spec, ",") {
		item = strings.TrimSpace(item)
		if item == "" {
			continue
		}
		role, tok, ok := strings.Cut(item, ":")
		if !ok || (role != string(RoleRead) && role != string(RoleWrite)) {
			return nil, fmt.Errorf("APP_TOKENS entry must be read:TOKEN or write:TOKEN")
		}
		if len(tok) < 32 {
			return nil, fmt.Errorf("app tokens must be at least 32 characters")
		}
		out[sha256.Sum256([]byte(tok))] = Role(role)
	}
	if len(out) == 0 {
		return nil, fmt.Errorf("APP_TOKENS is empty")
	}
	return out, nil
}

func main() {
	tokens, err := parseTokens(os.Getenv("APP_TOKENS"))
	if err != nil {
		log.Fatal(err)
	}
	keyID, appKey, bucket := os.Getenv("B2_KEY_ID"), os.Getenv("B2_APP_KEY"), os.Getenv("B2_BUCKET")
	if keyID == "" || appKey == "" || bucket == "" {
		log.Fatal("B2_KEY_ID, B2_APP_KEY and B2_BUCKET are required")
	}
	prefix := os.Getenv("B2_PREFIX")
	if prefix != "" && !strings.HasSuffix(prefix, "/") {
		prefix += "/"
	}
	ttl, err := strconv.Atoi(env("DOWNLOAD_TTL_SECONDS", "3600"))
	if err != nil || ttl < 60 || ttl > 86400 {
		log.Fatal("DOWNLOAD_TTL_SECONDS must be between 60 and 86400")
	}
	srv := &Server{
		B2: &B2Client{
			BaseURL:    env("B2_API_BASE", "https://api.backblazeb2.com"),
			KeyID:      keyID,
			AppKey:     appKey,
			BucketName: bucket,
			HTTP:       &http.Client{Timeout: 0},
		},
		Tokens:      tokens,
		Prefix:      prefix,
		DownloadTTL: time.Duration(ttl) * time.Second,
	}
	addr := env("LISTEN_ADDR", "127.0.0.1:8787")
	hs := &http.Server{
		Addr:              addr,
		Handler:           srv.Handler(),
		ReadHeaderTimeout: 10 * time.Second,
		IdleTimeout:       120 * time.Second,
	}
	cert, key := os.Getenv("TLS_CERT"), os.Getenv("TLS_KEY")
	log.Printf("b2media-backend listening on %s (bucket %s, prefix %q)", addr, bucket, prefix)
	if cert != "" && key != "" {
		log.Fatal(hs.ListenAndServeTLS(cert, key))
	}
	log.Fatal(hs.ListenAndServe())
}
