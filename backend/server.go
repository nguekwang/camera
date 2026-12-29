package main

import (
	"crypto/sha256"
	"crypto/subtle"
	"encoding/json"
	"errors"
	"log"
	"net"
	"net/http"
	"path"
	"strconv"
	"strings"
	"sync"
	"time"
)

// Role is what an app token may do.
type Role string

const (
	RoleRead  Role = "read"  // list, info, download tokens
	RoleWrite Role = "write" // read + upload, rename, delete, make folder
)

// Server is the authenticated API between the app and B2.
type Server struct {
	B2          *B2Client
	Tokens      map[[32]byte]Role // sha256(token) -> role
	Prefix      string            // the app can only see names under this prefix ("" = whole bucket)
	DownloadTTL time.Duration

	failMu sync.Mutex
	fails  map[string]*failState
}

type failState struct {
	count int
	until time.Time
}

// FileDTO is one file as the app sees it. Names are relative to Server.Prefix.
type FileDTO struct {
	ID          string `json:"id"`
	Name        string `json:"name"`
	Size        int64  `json:"size"`
	ContentType string `json:"contentType"`
	Uploaded    int64  `json:"uploaded"`
	Sha1        string `json:"sha1,omitempty"`
	IsFolder    bool   `json:"isFolder,omitempty"`
}

type apiError struct {
	Code    string `json:"code"`
	Message string `json:"message"`
}

func (s *Server) Handler() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, r *http.Request) { w.Write([]byte("ok")) })
	mux.HandleFunc("GET /api/v1/info", s.auth(RoleRead, s.handleInfo))
	mux.HandleFunc("GET /api/v1/files", s.auth(RoleRead, s.handleList))
	mux.HandleFunc("GET /api/v1/file", s.auth(RoleRead, s.handleFile))
	mux.HandleFunc("POST /api/v1/download-token", s.auth(RoleRead, s.handleDownloadToken))
	mux.HandleFunc("POST /api/v1/rename", s.auth(RoleWrite, s.handleRename))
	mux.HandleFunc("POST /api/v1/delete", s.auth(RoleWrite, s.handleDelete))
	mux.HandleFunc("POST /api/v1/folder", s.auth(RoleWrite, s.handleFolder))
	mux.HandleFunc("PUT /api/v1/upload", s.auth(RoleWrite, s.handleUpload))
	return securityHeaders(mux)
}

func securityHeaders(h http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Cache-Control", "no-store")
		w.Header().Set("X-Content-Type-Options", "nosniff")
		h.ServeHTTP(w, r)
	})
}

func clientIP(r *http.Request) string {
	host, _, err := net.SplitHostPort(r.RemoteAddr)
	if err != nil {
		return r.RemoteAddr
	}
	return host
}

// auth checks the bearer token and the role. Repeated failures from one
// address are slowed down.
func (s *Server) auth(need Role, next func(http.ResponseWriter, *http.Request, Role)) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		ip := clientIP(r)
		s.failMu.Lock()
		if f := s.fails[ip]; f != nil && time.Now().Before(f.until) {
			s.failMu.Unlock()
			writeErr(w, http.StatusTooManyRequests, "too_many_failures", "Too many failed sign-ins. Wait a while and retry")
			return
		}
		s.failMu.Unlock()

		h := r.Header.Get("Authorization")
		tok, ok := strings.CutPrefix(h, "Bearer ")
		role, found := Role(""), false
		if ok && tok != "" {
			sum := sha256.Sum256([]byte(tok))
			for k, v := range s.Tokens {
				if subtle.ConstantTimeCompare(k[:], sum[:]) == 1 {
					role, found = v, true
				}
			}
		}
		if !found {
			s.failMu.Lock()
			if s.fails == nil {
				s.fails = map[string]*failState{}
			}
			f := s.fails[ip]
			if f == nil {
				f = &failState{}
				s.fails[ip] = f
			}
			f.count++
			if f.count >= 5 {
				f.until = time.Now().Add(time.Duration(f.count) * 10 * time.Second)
			}
			s.failMu.Unlock()
			writeErr(w, http.StatusUnauthorized, "unauthorized", "The app token is not valid")
			return
		}
		s.failMu.Lock()
		delete(s.fails, ip)
		s.failMu.Unlock()
		if need == RoleWrite && role != RoleWrite {
			writeErr(w, http.StatusForbidden, "forbidden", "This token has no write permission")
			return
		}
		next(w, r, role)
	}
}

func writeJSON(w http.ResponseWriter, status int, v any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(v)
}

func writeErr(w http.ResponseWriter, status int, code, msg string) {
	writeJSON(w, status, apiError{Code: code, Message: msg})
}

// writeB2Err maps a B2 failure to an answer the app can explain.
func writeB2Err(w http.ResponseWriter, err error) {
	var be *B2Error
	if errors.As(err, &be) {
		switch {
		case be.Status == http.StatusNotFound || be.Code == "file_not_present" || be.Code == "no_such_file":
			writeErr(w, http.StatusNotFound, "not_found", "File not found (it may have been deleted)")
		case be.Status == http.StatusUnauthorized || be.Status == http.StatusForbidden:
			log.Printf("b2 auth error: %v", err)
			writeErr(w, http.StatusBadGateway, "b2_auth", "The server's B2 key is invalid or lacks permissions")
		case be.Code == "too_large":
			writeErr(w, http.StatusRequestEntityTooLarge, "too_large", "Files over 5 GB cannot be uploaded")
		case be.Code == "cap_exceeded" || be.Code == "storage_cap_exceeded":
			writeErr(w, http.StatusInsufficientStorage, "cap_exceeded", "The B2 storage cap has been reached")
		default:
			log.Printf("b2 error: %v", err)
			writeErr(w, http.StatusBadGateway, "b2_error", "B2 request failed: "+be.Code)
		}
		return
	}
	log.Printf("upstream error: %v", err)
	writeErr(w, http.StatusBadGateway, "b2_unreachable", "Cannot connect to B2")
}

// cleanName validates a name from the app (relative to Prefix) and returns
// the full B2 name. It rejects empty segments, "." and "..".
func (s *Server) cleanName(name string, allowEmpty bool) (string, bool) {
	if name == "" {
		return s.Prefix, allowEmpty
	}
	if strings.HasPrefix(name, "/") || strings.Contains(name, "\\") || strings.ContainsRune(name, 0) || len(name) > 1000 {
		return "", false
	}
	trimmed := strings.TrimSuffix(name, "/")
	for _, seg := range strings.Split(trimmed, "/") {
		if seg == "" || seg == "." || seg == ".." {
			return "", false
		}
	}
	return s.Prefix + name, true
}

func (s *Server) toDTO(f B2File) FileDTO {
	d := FileDTO{
		ID:          f.FileID,
		Name:        strings.TrimPrefix(f.FileName, s.Prefix),
		Size:        f.ContentLength,
		ContentType: f.ContentType,
		Uploaded:    f.UploadTimestamp,
		IsFolder:    f.Action == "folder",
	}
	if f.ContentSha1 != "" && f.ContentSha1 != "none" {
		d.Sha1 = strings.TrimPrefix(f.ContentSha1, "unverified:")
	}
	if v := f.FileInfo["src_last_modified_millis"]; v != "" {
		if ms, err := strconv.ParseInt(v, 10, 64); err == nil {
			d.Uploaded = ms
		}
	}
	return d
}

func (s *Server) handleInfo(w http.ResponseWriter, r *http.Request, role Role) {
	_, dl, err := s.B2.DownloadAuthorization(r.Context(), s.Prefix, time.Minute)
	if err != nil {
		writeB2Err(w, err)
		return
	}
	u := dl
	if i := strings.Index(u, "://"); i >= 0 {
		u = u[i+3:]
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"bucket":       s.B2.BucketName,
		"prefix":       s.Prefix,
		"role":         role,
		"downloadHost": u,
	})
}

// handleList returns one page. Without delimiter it lists recursively, which
// the app uses for its full sync.
func (s *Server) handleList(w http.ResponseWriter, r *http.Request, _ Role) {
	q := r.URL.Query()
	prefix, ok := s.cleanName(q.Get("prefix"), true)
	if !ok {
		writeErr(w, http.StatusBadRequest, "bad_prefix", "Invalid folder")
		return
	}
	start := ""
	if st := q.Get("start"); st != "" {
		full, ok := s.cleanName(st, false)
		if !ok {
			writeErr(w, http.StatusBadRequest, "bad_start", "Invalid start position")
			return
		}
		start = full
	}
	limit := 1000
	if l, err := strconv.Atoi(q.Get("limit")); err == nil && l > 0 {
		limit = min(l, 10000)
	}
	delim := ""
	if q.Get("delimiter") == "/" {
		delim = "/"
	}
	files, next, err := s.B2.ListFileNames(r.Context(), prefix, delim, start, limit)
	if err != nil {
		writeB2Err(w, err)
		return
	}
	out := make([]FileDTO, 0, len(files))
	for _, f := range files {
		if !strings.HasPrefix(f.FileName, s.Prefix) {
			continue
		}
		out = append(out, s.toDTO(f))
	}
	resp := map[string]any{"files": out}
	if next != "" && strings.HasPrefix(next, s.Prefix) {
		resp["next"] = strings.TrimPrefix(next, s.Prefix)
	}
	writeJSON(w, http.StatusOK, resp)
}

func (s *Server) fileByID(w http.ResponseWriter, r *http.Request, id string) (*B2File, bool) {
	if id == "" {
		writeErr(w, http.StatusBadRequest, "bad_id", "File ID is missing")
		return nil, false
	}
	f, err := s.B2.GetFileInfo(r.Context(), id)
	if err != nil {
		writeB2Err(w, err)
		return nil, false
	}
	if !strings.HasPrefix(f.FileName, s.Prefix) || f.Action == "hide" {
		writeErr(w, http.StatusNotFound, "not_found", "File not found")
		return nil, false
	}
	return f, true
}

func (s *Server) handleFile(w http.ResponseWriter, r *http.Request, _ Role) {
	f, ok := s.fileByID(w, r, r.URL.Query().Get("id"))
	if !ok {
		return
	}
	writeJSON(w, http.StatusOK, s.toDTO(*f))
}

// handleDownloadToken issues a short-lived B2 download authorization limited
// to the configured prefix. The app sends it as the Authorization header of
// its (Range) requests straight to B2.
func (s *Server) handleDownloadToken(w http.ResponseWriter, r *http.Request, _ Role) {
	tok, dl, err := s.B2.DownloadAuthorization(r.Context(), s.Prefix, s.DownloadTTL)
	if err != nil {
		writeB2Err(w, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"token":     tok,
		"baseUrl":   strings.TrimSuffix(dl, "/") + "/file/" + s.B2.BucketName + "/" + encodeB2Name(s.Prefix),
		"expiresAt": time.Now().Add(s.DownloadTTL).UnixMilli(),
	})
}

type renameReq struct {
	ID      string `json:"id"`
	NewName string `json:"newName"`
}

func (s *Server) handleRename(w http.ResponseWriter, r *http.Request, _ Role) {
	var req renameReq
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 64<<10)).Decode(&req); err != nil {
		writeErr(w, http.StatusBadRequest, "bad_json", "Malformed request")
		return
	}
	full, ok := s.cleanName(req.NewName, false)
	if !ok || strings.HasSuffix(req.NewName, "/") {
		writeErr(w, http.StatusBadRequest, "bad_name", "Invalid new name")
		return
	}
	src, ok := s.fileByID(w, r, req.ID)
	if !ok {
		return
	}
	if src.FileName == full {
		writeJSON(w, http.StatusOK, s.toDTO(*src))
		return
	}
	// Refuse to overwrite: B2 would keep both as versions and hide the old one.
	existing, _, err := s.B2.ListFileNames(r.Context(), full, "", full, 1)
	if err != nil {
		writeB2Err(w, err)
		return
	}
	if len(existing) > 0 && existing[0].FileName == full {
		writeErr(w, http.StatusConflict, "exists", "A file with the same name already exists")
		return
	}
	nf, err := s.B2.Copy(r.Context(), src, full)
	if err != nil {
		writeB2Err(w, err)
		return
	}
	if err := s.B2.Delete(r.Context(), src.FileName, src.FileID); err != nil {
		log.Printf("rename: copied %q but could not delete the source: %v", src.FileName, err)
		writeErr(w, http.StatusBadGateway, "partial", "Copied, but could not delete the original file")
		return
	}
	writeJSON(w, http.StatusOK, s.toDTO(*nf))
}

func (s *Server) handleDelete(w http.ResponseWriter, r *http.Request, _ Role) {
	var req struct {
		ID string `json:"id"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 64<<10)).Decode(&req); err != nil {
		writeErr(w, http.StatusBadRequest, "bad_json", "Malformed request")
		return
	}
	f, ok := s.fileByID(w, r, req.ID)
	if !ok {
		return
	}
	if err := s.B2.Delete(r.Context(), f.FileName, f.FileID); err != nil {
		writeB2Err(w, err)
		return
	}
	w.WriteHeader(http.StatusNoContent)
}

// handleFolder makes an empty folder the way the B2 web UI does: an empty
// ".bzEmpty" file inside it.
func (s *Server) handleFolder(w http.ResponseWriter, r *http.Request, _ Role) {
	var req struct {
		Path string `json:"path"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 64<<10)).Decode(&req); err != nil {
		writeErr(w, http.StatusBadRequest, "bad_json", "Malformed request")
		return
	}
	p := strings.TrimSuffix(req.Path, "/")
	full, ok := s.cleanName(p+"/.bzEmpty", false)
	if !ok || p == "" {
		writeErr(w, http.StatusBadRequest, "bad_name", "Invalid folder name")
		return
	}
	f, err := s.B2.Upload(r.Context(), full, "application/octet-stream", 0, strings.NewReader(""))
	if err != nil {
		writeB2Err(w, err)
		return
	}
	writeJSON(w, http.StatusOK, s.toDTO(*f))
}

// handleUpload streams the request body to B2. The name is in the query
// string, the size in Content-Length.
func (s *Server) handleUpload(w http.ResponseWriter, r *http.Request, _ Role) {
	name := r.URL.Query().Get("name")
	full, ok := s.cleanName(name, false)
	if !ok || strings.HasSuffix(name, "/") || path.Base(name) == ".bzEmpty" {
		writeErr(w, http.StatusBadRequest, "bad_name", "Invalid file name")
		return
	}
	if r.ContentLength < 0 {
		writeErr(w, http.StatusLengthRequired, "length_required", "File size is unknown")
		return
	}
	existing, _, err := s.B2.ListFileNames(r.Context(), full, "", full, 1)
	if err != nil {
		writeB2Err(w, err)
		return
	}
	if len(existing) > 0 && existing[0].FileName == full {
		writeErr(w, http.StatusConflict, "exists", "A file with the same name already exists")
		return
	}
	f, err := s.B2.Upload(r.Context(), full, r.Header.Get("Content-Type"), r.ContentLength, r.Body)
	if err != nil {
		writeB2Err(w, err)
		return
	}
	writeJSON(w, http.StatusOK, s.toDTO(*f))
}
