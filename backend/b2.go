package main

import (
	"bytes"
	"context"
	"crypto/sha1"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"strings"
	"sync"
	"time"
)

// B2Error is an error answer from the B2 native API.
type B2Error struct {
	Status  int    `json:"status"`
	Code    string `json:"code"`
	Message string `json:"message"`
}

func (e *B2Error) Error() string {
	return fmt.Sprintf("b2 %d %s: %s", e.Status, e.Code, e.Message)
}

// B2File is one file version as returned by the B2 native API.
type B2File struct {
	AccountID       string            `json:"accountId,omitempty"`
	Action          string            `json:"action"`
	BucketID        string            `json:"bucketId,omitempty"`
	ContentLength   int64             `json:"contentLength"`
	ContentSha1     string            `json:"contentSha1"`
	ContentType     string            `json:"contentType"`
	FileID          string            `json:"fileId"`
	FileInfo        map[string]string `json:"fileInfo"`
	FileName        string            `json:"fileName"`
	UploadTimestamp int64             `json:"uploadTimestamp"`
}

type b2Auth struct {
	token       string
	apiURL      string
	downloadURL string
	bucketID    string
	obtained    time.Time
}

// B2Client talks to the B2 native API (v3) with one application key.
// The key never leaves this process.
type B2Client struct {
	BaseURL    string // https://api.backblazeb2.com
	KeyID      string
	AppKey     string
	BucketName string
	HTTP       *http.Client

	mu   sync.Mutex
	auth *b2Auth
}

const maxCopySize = 5 * 1000 * 1000 * 1000 // 5 GB, the limit of b2_copy_file and single uploads

func (c *B2Client) authorize(ctx context.Context, force bool) (*b2Auth, error) {
	c.mu.Lock()
	defer c.mu.Unlock()
	// Account tokens are valid for 24 hours; renew well before that.
	if !force && c.auth != nil && time.Since(c.auth.obtained) < 20*time.Hour {
		return c.auth, nil
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, c.BaseURL+"/b2api/v3/b2_authorize_account", nil)
	if err != nil {
		return nil, err
	}
	req.SetBasicAuth(c.KeyID, c.AppKey)
	resp, err := c.HTTP.Do(req)
	if err != nil {
		return nil, fmt.Errorf("b2 authorize: %w", err)
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return nil, readB2Error(resp)
	}
	var body struct {
		AuthorizationToken string `json:"authorizationToken"`
		APIInfo            struct {
			StorageAPI struct {
				APIURL      string `json:"apiUrl"`
				DownloadURL string `json:"downloadUrl"`
				Allowed     struct {
					Buckets []struct {
						ID   string `json:"id"`
						Name string `json:"name"`
					} `json:"buckets"`
				} `json:"allowed"`
			} `json:"storageApi"`
		} `json:"apiInfo"`
		AccountID string `json:"accountId"`
	}
	if err := json.NewDecoder(resp.Body).Decode(&body); err != nil {
		return nil, fmt.Errorf("b2 authorize: decode: %w", err)
	}
	a := &b2Auth{
		token:       body.AuthorizationToken,
		apiURL:      body.APIInfo.StorageAPI.APIURL,
		downloadURL: body.APIInfo.StorageAPI.DownloadURL,
		obtained:    time.Now(),
	}
	for _, b := range body.APIInfo.StorageAPI.Allowed.Buckets {
		if b.Name == c.BucketName {
			a.bucketID = b.ID
		}
	}
	if a.bucketID == "" {
		// Key is not restricted to one bucket: look the bucket up by name.
		var lb struct {
			Buckets []struct {
				BucketID   string `json:"bucketId"`
				BucketName string `json:"bucketName"`
			} `json:"buckets"`
		}
		if err := c.rawCall(ctx, a, "b2_list_buckets", map[string]any{"accountId": body.AccountID, "bucketName": c.BucketName}, &lb); err != nil {
			return nil, err
		}
		for _, b := range lb.Buckets {
			if b.BucketName == c.BucketName {
				a.bucketID = b.BucketID
			}
		}
	}
	if a.bucketID == "" {
		return nil, fmt.Errorf("bucket %q is not visible to this key", c.BucketName)
	}
	c.auth = a
	return a, nil
}

func readB2Error(resp *http.Response) error {
	data, _ := io.ReadAll(io.LimitReader(resp.Body, 64<<10))
	e := &B2Error{Status: resp.StatusCode}
	if json.Unmarshal(data, e) != nil || e.Code == "" {
		e.Code = "http_error"
		e.Message = strings.TrimSpace(string(data))
	}
	e.Status = resp.StatusCode
	return e
}

func (c *B2Client) rawCall(ctx context.Context, a *b2Auth, op string, in any, out any) error {
	data, err := json.Marshal(in)
	if err != nil {
		return err
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, a.apiURL+"/b2api/v3/"+op, bytes.NewReader(data))
	if err != nil {
		return err
	}
	req.Header.Set("Authorization", a.token)
	req.Header.Set("Content-Type", "application/json")
	resp, err := c.HTTP.Do(req)
	if err != nil {
		return fmt.Errorf("b2 %s: %w", op, err)
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return readB2Error(resp)
	}
	if out == nil {
		_, _ = io.Copy(io.Discard, resp.Body)
		return nil
	}
	return json.NewDecoder(resp.Body).Decode(out)
}

// call runs one API operation, re-authorizing once on an expired token and
// retrying a few times on 429/503 as B2 asks clients to do.
func (c *B2Client) call(ctx context.Context, op string, in map[string]any, out any) error {
	force := false
	backoff := 500 * time.Millisecond
	for attempt := 0; ; attempt++ {
		a, err := c.authorize(ctx, force)
		if err != nil {
			return err
		}
		if _, ok := in["bucketId"]; ok {
			in["bucketId"] = a.bucketID
		}
		err = c.rawCall(ctx, a, op, in, out)
		var be *B2Error
		if err == nil || !errors.As(err, &be) || attempt >= 4 {
			return err
		}
		switch {
		case be.Status == http.StatusUnauthorized && (be.Code == "expired_auth_token" || be.Code == "bad_auth_token") && !force:
			force = true
		case be.Status == http.StatusTooManyRequests || be.Status == http.StatusServiceUnavailable:
			select {
			case <-time.After(backoff):
			case <-ctx.Done():
				return ctx.Err()
			}
			backoff *= 2
			force = false
		default:
			return err
		}
	}
}

// ListFileNames lists one page of file names (latest versions only).
func (c *B2Client) ListFileNames(ctx context.Context, prefix, delimiter, start string, max int) ([]B2File, string, error) {
	in := map[string]any{"bucketId": "", "maxFileCount": max}
	if prefix != "" {
		in["prefix"] = prefix
	}
	if delimiter != "" {
		in["delimiter"] = delimiter
	}
	if start != "" {
		in["startFileName"] = start
	}
	var out struct {
		Files        []B2File `json:"files"`
		NextFileName *string  `json:"nextFileName"`
	}
	if err := c.call(ctx, "b2_list_file_names", in, &out); err != nil {
		return nil, "", err
	}
	next := ""
	if out.NextFileName != nil {
		next = *out.NextFileName
	}
	return out.Files, next, nil
}

// GetFileInfo returns one file version by id.
func (c *B2Client) GetFileInfo(ctx context.Context, fileID string) (*B2File, error) {
	var f B2File
	if err := c.call(ctx, "b2_get_file_info", map[string]any{"fileId": fileID}, &f); err != nil {
		return nil, err
	}
	return &f, nil
}

// DownloadAuthorization returns a token that allows downloading files whose
// names start with prefix, valid for ttl.
func (c *B2Client) DownloadAuthorization(ctx context.Context, prefix string, ttl time.Duration) (token, downloadURL string, err error) {
	var out struct {
		AuthorizationToken string `json:"authorizationToken"`
	}
	in := map[string]any{"bucketId": "", "fileNamePrefix": prefix, "validDurationInSeconds": int(ttl.Seconds())}
	if err := c.call(ctx, "b2_get_download_authorization", in, &out); err != nil {
		return "", "", err
	}
	a, err := c.authorize(ctx, false)
	if err != nil {
		return "", "", err
	}
	return out.AuthorizationToken, a.downloadURL, nil
}

// Copy copies a file to a new name in the same bucket. Files over 5 GB are
// copied in parts with the large-file API.
func (c *B2Client) Copy(ctx context.Context, src *B2File, newName string) (*B2File, error) {
	if src.ContentLength <= maxCopySize {
		var f B2File
		err := c.call(ctx, "b2_copy_file", map[string]any{"sourceFileId": src.FileID, "fileName": newName, "metadataDirective": "COPY"}, &f)
		if err != nil {
			return nil, err
		}
		return &f, nil
	}
	var started B2File
	ct := src.ContentType
	if ct == "" {
		ct = "b2/x-auto"
	}
	if err := c.call(ctx, "b2_start_large_file", map[string]any{"bucketId": "", "fileName": newName, "contentType": ct, "fileInfo": src.FileInfo}, &started); err != nil {
		return nil, err
	}
	const part = int64(1000 * 1000 * 1000)
	var sha1s []string
	for i, off := 1, int64(0); off < src.ContentLength; i, off = i+1, off+part {
		end := off + part - 1
		if end >= src.ContentLength {
			end = src.ContentLength - 1
		}
		var p struct {
			ContentSha1 string `json:"contentSha1"`
		}
		err := c.call(ctx, "b2_copy_part", map[string]any{"sourceFileId": src.FileID, "largeFileId": started.FileID, "partNumber": i, "range": fmt.Sprintf("bytes=%d-%d", off, end)}, &p)
		if err != nil {
			_ = c.call(ctx, "b2_cancel_large_file", map[string]any{"fileId": started.FileID}, nil)
			return nil, err
		}
		sha1s = append(sha1s, p.ContentSha1)
	}
	var f B2File
	if err := c.call(ctx, "b2_finish_large_file", map[string]any{"fileId": started.FileID, "partSha1Array": sha1s}, &f); err != nil {
		return nil, err
	}
	return &f, nil
}

// Delete deletes one file version.
func (c *B2Client) Delete(ctx context.Context, fileName, fileID string) error {
	return c.call(ctx, "b2_delete_file_version", map[string]any{"fileName": fileName, "fileId": fileID}, nil)
}

// Upload streams body (exactly size bytes) to B2 under name. The SHA-1 is
// computed while streaming and sent after the body ("hex_digits_at_end"),
// so the server never buffers the whole file.
func (c *B2Client) Upload(ctx context.Context, name, contentType string, size int64, body io.Reader) (*B2File, error) {
	if size > maxCopySize {
		return nil, &B2Error{Status: http.StatusRequestEntityTooLarge, Code: "too_large", Message: "uploads over 5 GB are not supported"}
	}
	var up struct {
		UploadURL          string `json:"uploadUrl"`
		AuthorizationToken string `json:"authorizationToken"`
	}
	if err := c.call(ctx, "b2_get_upload_url", map[string]any{"bucketId": ""}, &up); err != nil {
		return nil, err
	}
	if contentType == "" {
		contentType = "b2/x-auto"
	}
	h := sha1.New()
	counted := &countingReader{r: io.TeeReader(io.LimitReader(body, size), h)}
	full := io.MultiReader(counted, readerFunc(func(p []byte) (int, error) {
		// Runs once the body is exhausted: append the hex digest.
		if counted.n != size {
			return 0, fmt.Errorf("upload body was %d bytes, expected %d", counted.n, size)
		}
		return 0, io.EOF
	}), &lazyDigest{h: h})
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, up.UploadURL, full)
	if err != nil {
		return nil, err
	}
	req.ContentLength = size + 40
	req.Header.Set("Authorization", up.AuthorizationToken)
	req.Header.Set("X-Bz-File-Name", encodeB2Name(name))
	req.Header.Set("Content-Type", contentType)
	req.Header.Set("X-Bz-Content-Sha1", "hex_digits_at_end")
	resp, err := c.HTTP.Do(req)
	if err != nil {
		return nil, fmt.Errorf("b2 upload: %w", err)
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return nil, readB2Error(resp)
	}
	var f B2File
	if err := json.NewDecoder(resp.Body).Decode(&f); err != nil {
		return nil, err
	}
	return &f, nil
}

// encodeB2Name percent-encodes a file name for the X-Bz-File-Name header,
// keeping "/" as B2 expects.
func encodeB2Name(name string) string {
	parts := strings.Split(name, "/")
	for i, p := range parts {
		parts[i] = url.PathEscape(p)
	}
	return strings.Join(parts, "/")
}

type countingReader struct {
	r io.Reader
	n int64
}

func (c *countingReader) Read(p []byte) (int, error) {
	n, err := c.r.Read(p)
	c.n += int64(n)
	return n, err
}

type readerFunc func(p []byte) (int, error)

func (f readerFunc) Read(p []byte) (int, error) { return f(p) }

type lazyDigest struct {
	h    interface{ Sum([]byte) []byte }
	data []byte
	done bool
}

func (l *lazyDigest) Read(p []byte) (int, error) {
	if !l.done {
		l.data = []byte(hex.EncodeToString(l.h.Sum(nil)))
		l.done = true
	}
	if len(l.data) == 0 {
		return 0, io.EOF
	}
	n := copy(p, l.data)
	l.data = l.data[n:]
	return n, nil
}
