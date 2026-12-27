package main

import (
	"crypto/sha1"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"sort"
	"strings"
	"sync"
	"testing"
	"time"
)

// fakeB2 is a small in-memory stand-in for the B2 native API.
type fakeB2 struct {
	t        *testing.T
	mu       sync.Mutex
	files    map[string]B2File // by name
	data     map[string][]byte // by file id
	nextID   int
	tokenGen int
	expireAt int // when >0, the token from this generation is reported expired once
	srv      *httptest.Server
	calls    map[string]int
}

func newFakeB2(t *testing.T) *fakeB2 {
	f := &fakeB2{t: t, files: map[string]B2File{}, data: map[string][]byte{}, calls: map[string]int{}}
	f.srv = httptest.NewServer(http.HandlerFunc(f.serve))
	t.Cleanup(f.srv.Close)
	return f
}

func (f *fakeB2) add(name string, body string) B2File {
	f.nextID++
	id := fmt.Sprintf("id%04d", f.nextID)
	sum := sha1.Sum([]byte(body))
	file := B2File{Action: "upload", ContentLength: int64(len(body)), ContentSha1: hex.EncodeToString(sum[:]), ContentType: "application/octet-stream", FileID: id, FileName: name, UploadTimestamp: 1700000000000 + int64(f.nextID)}
	f.files[name] = file
	f.data[id] = []byte(body)
	return file
}

func (f *fakeB2) token() string { return fmt.Sprintf("acct-token-%d", f.tokenGen) }

func (f *fakeB2) fail(w http.ResponseWriter, status int, code string) {
	w.WriteHeader(status)
	json.NewEncoder(w).Encode(B2Error{Status: status, Code: code, Message: code})
}

func (f *fakeB2) serve(w http.ResponseWriter, r *http.Request) {
	f.mu.Lock()
	defer f.mu.Unlock()
	op := r.URL.Path[strings.LastIndex(r.URL.Path, "/")+1:]
	f.calls[op]++
	if op == "b2_authorize_account" {
		u, p, _ := r.BasicAuth()
		if u != "kid" || p != "secret" {
			f.fail(w, 401, "unauthorized")
			return
		}
		f.tokenGen++
		json.NewEncoder(w).Encode(map[string]any{
			"accountId":          "acct",
			"authorizationToken": f.token(),
			"apiInfo": map[string]any{"storageApi": map[string]any{
				"apiUrl": f.srv.URL, "downloadUrl": f.srv.URL,
				"allowed": map[string]any{"buckets": []map[string]any{{"id": "bkt1", "name": "media"}}},
			}},
		})
		return
	}
	if op == "upload" {
		f.handleUpload(w, r)
		return
	}
	if r.Header.Get("Authorization") != f.token() {
		f.fail(w, 401, "bad_auth_token")
		return
	}
	if f.expireAt == f.tokenGen {
		f.expireAt = 0
		f.fail(w, 401, "expired_auth_token")
		return
	}
	var in map[string]any
	json.NewDecoder(r.Body).Decode(&in)
	switch op {
	case "b2_list_file_names":
		var names []string
		prefix, _ := in["prefix"].(string)
		start, _ := in["startFileName"].(string)
		delim, _ := in["delimiter"].(string)
		max := int(in["maxFileCount"].(float64))
		for n := range f.files {
			names = append(names, n)
		}
		sort.Strings(names)
		var out []B2File
		seen := map[string]bool{}
		next := ""
		for _, n := range names {
			if !strings.HasPrefix(n, prefix) || n < start {
				continue
			}
			item := f.files[n]
			if delim != "" {
				rest := strings.TrimPrefix(n, prefix)
				if i := strings.Index(rest, delim); i >= 0 {
					folder := prefix + rest[:i+1]
					if seen[folder] {
						continue
					}
					seen[folder] = true
					item = B2File{Action: "folder", FileName: folder}
				}
			}
			if len(out) == max {
				next = item.FileName
				break
			}
			out = append(out, item)
		}
		resp := map[string]any{"files": out, "nextFileName": nil}
		if next != "" {
			resp["nextFileName"] = next
		}
		json.NewEncoder(w).Encode(resp)
	case "b2_get_file_info":
		for _, fl := range f.files {
			if fl.FileID == in["fileId"] {
				json.NewEncoder(w).Encode(fl)
				return
			}
		}
		f.fail(w, 404, "file_not_present")
	case "b2_get_download_authorization":
		if in["bucketId"] != "bkt1" {
			f.fail(w, 400, "bad_bucket_id")
			return
		}
		json.NewEncoder(w).Encode(map[string]any{"authorizationToken": "dl-" + in["fileNamePrefix"].(string), "bucketId": "bkt1"})
	case "b2_copy_file":
		for _, fl := range f.files {
			if fl.FileID == in["sourceFileId"] {
				nf := f.add(in["fileName"].(string), string(f.data[fl.FileID]))
				json.NewEncoder(w).Encode(nf)
				return
			}
		}
		f.fail(w, 404, "file_not_present")
	case "b2_delete_file_version":
		fl, ok := f.files[in["fileName"].(string)]
		if !ok || fl.FileID != in["fileId"] {
			f.fail(w, 400, "file_not_present")
			return
		}
		delete(f.files, fl.FileName)
		json.NewEncoder(w).Encode(map[string]any{"fileId": fl.FileID, "fileName": fl.FileName})
	case "b2_get_upload_url":
		json.NewEncoder(w).Encode(map[string]any{"uploadUrl": f.srv.URL + "/upload", "authorizationToken": "up-token"})
	default:
		f.fail(w, 400, "bad_request")
	}
}

func (f *fakeB2) handleUpload(w http.ResponseWriter, r *http.Request) {
	if r.Header.Get("Authorization") != "up-token" || r.Header.Get("X-Bz-Content-Sha1") != "hex_digits_at_end" {
		f.fail(w, 401, "bad_auth_token")
		return
	}
	body, _ := io.ReadAll(r.Body)
	if int64(len(body)) != r.ContentLength || len(body) < 40 {
		f.fail(w, 400, "bad_request")
		return
	}
	data, digest := body[:len(body)-40], string(body[len(body)-40:])
	sum := sha1.Sum(data)
	if hex.EncodeToString(sum[:]) != digest {
		f.fail(w, 400, "bad_sha1")
		return
	}
	name := r.Header.Get("X-Bz-File-Name")
	name = strings.ReplaceAll(name, "%20", " ")
	nf := f.add(name, string(data))
	json.NewEncoder(w).Encode(nf)
}

func newTestServer(t *testing.T, prefix string) (*fakeB2, *httptest.Server) {
	fb := newFakeB2(t)
	tokens, err := parseTokens("read:" + strings.Repeat("r", 32) + ",write:" + strings.Repeat("w", 32))
	if err != nil {
		t.Fatal(err)
	}
	s := &Server{
		B2:          &B2Client{BaseURL: fb.srv.URL, KeyID: "kid", AppKey: "secret", BucketName: "media", HTTP: http.DefaultClient},
		Tokens:      tokens,
		Prefix:      prefix,
		DownloadTTL: time.Hour,
	}
	api := httptest.NewServer(s.Handler())
	t.Cleanup(api.Close)
	return fb, api
}

var readTok, writeTok = strings.Repeat("r", 32), strings.Repeat("w", 32)

func do(t *testing.T, method, url, tok string, body io.Reader, out any) int {
	t.Helper()
	req, _ := http.NewRequest(method, url, body)
	if tok != "" {
		req.Header.Set("Authorization", "Bearer "+tok)
	}
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer resp.Body.Close()
	if out != nil {
		json.NewDecoder(resp.Body).Decode(out)
	}
	return resp.StatusCode
}

func TestAuthRequired(t *testing.T) {
	_, api := newTestServer(t, "")
	if c := do(t, "GET", api.URL+"/api/v1/files", "", nil, nil); c != 401 {
		t.Fatalf("no token: got %d", c)
	}
	if c := do(t, "GET", api.URL+"/api/v1/files", "wrong-token-wrong-token-wrong-token", nil, nil); c != 401 {
		t.Fatalf("bad token: got %d", c)
	}
	if c := do(t, "POST", api.URL+"/api/v1/delete", readTok, strings.NewReader(`{"id":"x"}`), nil); c != 403 {
		t.Fatalf("read token on delete: got %d", c)
	}
}

func TestBruteForceIsSlowedDown(t *testing.T) {
	_, api := newTestServer(t, "")
	for i := 0; i < 5; i++ {
		do(t, "GET", api.URL+"/api/v1/files", "bad", nil, nil)
	}
	if c := do(t, "GET", api.URL+"/api/v1/files", readTok, nil, nil); c != 429 {
		t.Fatalf("after 5 failures even a good token should wait: got %d", c)
	}
}

func TestListPagingAndPrefix(t *testing.T) {
	fb, api := newTestServer(t, "lib/")
	for i := 0; i < 25; i++ {
		fb.add(fmt.Sprintf("lib/music/a%02d.mp3", i), "x")
	}
	fb.add("secret/other.txt", "x")
	var all []FileDTO
	next := ""
	pages := 0
	for {
		var resp struct {
			Files []FileDTO `json:"files"`
			Next  string    `json:"next"`
		}
		u := api.URL + "/api/v1/files?limit=10"
		if next != "" {
			u += "&start=" + next
		}
		if c := do(t, "GET", u, readTok, nil, &resp); c != 200 {
			t.Fatalf("list: %d", c)
		}
		pages++
		all = append(all, resp.Files...)
		if resp.Next == "" {
			break
		}
		next = resp.Next
	}
	if len(all) != 25 || pages != 3 {
		t.Fatalf("got %d files in %d pages", len(all), pages)
	}
	for _, f := range all {
		if strings.HasPrefix(f.Name, "lib/") || strings.Contains(f.Name, "secret") {
			t.Fatalf("name not relative or outside prefix: %q", f.Name)
		}
	}
}

func TestListFoldersWithDelimiter(t *testing.T) {
	fb, api := newTestServer(t, "")
	fb.add("music/a.mp3", "x")
	fb.add("music/b.mp3", "x")
	fb.add("photos/c.jpg", "x")
	fb.add("top.mp4", "x")
	var resp struct {
		Files []FileDTO `json:"files"`
	}
	do(t, "GET", api.URL+"/api/v1/files?delimiter=/", readTok, nil, &resp)
	var got []string
	for _, f := range resp.Files {
		got = append(got, fmt.Sprintf("%s:%v", f.Name, f.IsFolder))
	}
	want := "music/:true,photos/:true,top.mp4:false"
	if strings.Join(got, ",") != want {
		t.Fatalf("got %v", got)
	}
}

func TestPathTraversalRejected(t *testing.T) {
	_, api := newTestServer(t, "lib/")
	for _, p := range []string{"../secret", "a/../../b", "/abs", "a//b"} {
		if c := do(t, "GET", api.URL+"/api/v1/files?prefix="+p, readTok, nil, nil); c != 400 {
			t.Fatalf("prefix %q: got %d", p, c)
		}
	}
	if c := do(t, "PUT", api.URL+"/api/v1/upload?name=../x", writeTok, strings.NewReader("x"), nil); c != 400 {
		t.Fatalf("upload traversal: got %d", c)
	}
}

func TestDownloadTokenScopedToPrefix(t *testing.T) {
	_, api := newTestServer(t, "lib/")
	var resp struct {
		Token     string `json:"token"`
		BaseURL   string `json:"baseUrl"`
		ExpiresAt int64  `json:"expiresAt"`
	}
	if c := do(t, "POST", api.URL+"/api/v1/download-token", readTok, nil, &resp); c != 200 {
		t.Fatalf("download-token: %d", c)
	}
	if resp.Token != "dl-lib/" || !strings.HasSuffix(resp.BaseURL, "/file/media/lib/") || resp.ExpiresAt <= time.Now().UnixMilli() {
		t.Fatalf("unexpected %+v", resp)
	}
}

func TestExpiredAccountTokenIsRenewed(t *testing.T) {
	fb, api := newTestServer(t, "")
	fb.add("a.mp3", "x")
	do(t, "GET", api.URL+"/api/v1/files", readTok, nil, nil)
	fb.mu.Lock()
	fb.expireAt = fb.tokenGen
	fb.mu.Unlock()
	var resp struct {
		Files []FileDTO `json:"files"`
	}
	if c := do(t, "GET", api.URL+"/api/v1/files", readTok, nil, &resp); c != 200 || len(resp.Files) != 1 {
		t.Fatalf("after expiry: %d %v", c, resp.Files)
	}
	if fb.calls["b2_authorize_account"] != 2 {
		t.Fatalf("expected a second authorize, got %d", fb.calls["b2_authorize_account"])
	}
}

func TestUploadRenameDelete(t *testing.T) {
	fb, api := newTestServer(t, "")
	var up FileDTO
	if c := do(t, "PUT", api.URL+"/api/v1/upload?name=docs/hello%20world.txt", writeTok, strings.NewReader("hello"), &up); c != 200 {
		t.Fatalf("upload: %d", c)
	}
	if up.Name != "docs/hello world.txt" || up.Size != 5 {
		t.Fatalf("upload result %+v", up)
	}
	if c := do(t, "PUT", api.URL+"/api/v1/upload?name=docs/hello%20world.txt", writeTok, strings.NewReader("again"), nil); c != 409 {
		t.Fatalf("duplicate upload: %d", c)
	}
	var ren FileDTO
	if c := do(t, "POST", api.URL+"/api/v1/rename", writeTok, strings.NewReader(`{"id":"`+up.ID+`","newName":"docs/renamed.txt"}`), &ren); c != 200 {
		t.Fatalf("rename: %d", c)
	}
	fb.mu.Lock()
	_, oldThere := fb.files["docs/hello world.txt"]
	_, newThere := fb.files["docs/renamed.txt"]
	fb.mu.Unlock()
	if oldThere || !newThere {
		t.Fatalf("rename did not move: old=%v new=%v", oldThere, newThere)
	}
	if c := do(t, "POST", api.URL+"/api/v1/delete", writeTok, strings.NewReader(`{"id":"`+ren.ID+`"}`), nil); c != 204 {
		t.Fatalf("delete: %d", c)
	}
	if c := do(t, "GET", api.URL+"/api/v1/file?id="+ren.ID, readTok, nil, nil); c != 404 {
		t.Fatalf("deleted file info: %d", c)
	}
}

func TestMakeFolder(t *testing.T) {
	fb, api := newTestServer(t, "")
	if c := do(t, "POST", api.URL+"/api/v1/folder", writeTok, strings.NewReader(`{"path":"new/sub"}`), nil); c != 200 {
		t.Fatalf("folder: %d", c)
	}
	fb.mu.Lock()
	defer fb.mu.Unlock()
	if _, ok := fb.files["new/sub/.bzEmpty"]; !ok {
		t.Fatal("placeholder not created")
	}
}

func TestShortTokensRejected(t *testing.T) {
	if _, err := parseTokens("read:short"); err == nil {
		t.Fatal("short token accepted")
	}
	if _, err := parseTokens("admin:" + strings.Repeat("a", 40)); err == nil {
		t.Fatal("unknown role accepted")
	}
}
