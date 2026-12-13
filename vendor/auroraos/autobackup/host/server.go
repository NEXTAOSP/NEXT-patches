// SPDX-License-Identifier: Apache-2.0
package main

import (
	"crypto/subtle"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log"
	"net"
	"net/http"
	"strconv"
	"strings"
	"time"
)

const (
	maxChunkBytes   = 16 << 20
	maxCommitBytes  = 96 << 20
	readHeaderLimit = 15 * time.Second
)

// Server exposes the vault over HTTP(S). A single bearer token is shared with
// the phone; no cookies, redirects or directory listings are served.
type Server struct {
	storage *Storage
	token   string
	logger  *log.Logger
}

func NewServer(storage *Storage, token string, logger *log.Logger) (*Server, error) {
	if token == "" {
		return nil, errors.New("access token must not be empty")
	}
	if logger == nil {
		logger = log.Default()
	}
	storage.logger = func(format string, args ...any) { logger.Printf(format, args...) }
	return &Server{storage: storage, token: token, logger: logger}, nil
}

func (s *Server) Handler() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, _ *http.Request) {
		writeJSON(w, http.StatusOK, map[string]any{"ok": true, "protocol": protocolVersion})
	})
	mux.HandleFunc("GET /v1/info", s.auth(s.handleInfo))
	mux.HandleFunc("PUT /v1/runs/{run}", s.auth(s.handleCreateRun))
	mux.HandleFunc("DELETE /v1/runs/{run}", s.auth(s.handleAbortRun))
	mux.HandleFunc("GET /v1/runs/{run}", s.auth(s.handleRun))
	mux.HandleFunc("GET /v1/runs/{run}/manifest", s.auth(s.handleManifest))
	mux.HandleFunc("GET /v1/runs/{run}/files/{key}", s.auth(s.handleFileStatus))
	mux.HandleFunc("PUT /v1/runs/{run}/files/{key}", s.auth(s.handlePutChunk))
	mux.HandleFunc("DELETE /v1/runs/{run}/files/{key}", s.auth(s.handleDeleteFile))
	mux.HandleFunc("POST /v1/runs/{run}/commit", s.auth(s.handleCommit))
	mux.HandleFunc("GET /v1/sources/{source}/latest", s.auth(s.handleLatest))
	mux.HandleFunc("GET /v1/runs", s.auth(s.handleListRuns))
	return s.recoverMiddleware(s.limitBodyMiddleware(mux))
}

func (s *Server) auth(next http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		header := r.Header.Get("Authorization")
		const prefix = "Bearer "
		if !strings.HasPrefix(header, prefix) ||
			subtle.ConstantTimeCompare([]byte(header[len(prefix):]), []byte(s.token)) != 1 {
			w.Header().Set("WWW-Authenticate", `Bearer realm="aurora-backup"`)
			writeError(w, apiError(http.StatusUnauthorized, "unauthorized", "a valid bearer token is required"))
			return
		}
		next(w, r)
	}
}

func (s *Server) recoverMiddleware(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		defer func() {
			if value := recover(); value != nil {
				s.logger.Printf("panic serving %s %s: %v", r.Method, r.URL.Path, value)
				writeError(w, apiError(http.StatusInternalServerError, "internal", "internal server error"))
			}
		}()
		next.ServeHTTP(w, r)
	})
}

func (s *Server) limitBodyMiddleware(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Body != nil {
			r.Body = http.MaxBytesReader(w, r.Body, maxCommitBytes)
		}
		next.ServeHTTP(w, r)
	})
}

func (s *Server) handleInfo(w http.ResponseWriter, _ *http.Request) {
	writeJSON(w, http.StatusOK, map[string]any{
		"protocol":       protocolVersion,
		"name":           "aurora-backup-host",
		"version":        hostVersion,
		"quota_bytes":    s.storage.QuotaBytes(),
		"used_bytes":     s.storage.UsedBytes(),
		"max_file_bytes": s.storage.MaxFileBytes(),
		"max_files":      maxFilesPerRun,
		"retention_runs": s.storage.keep,
	})
}

type createRunRequest struct {
	Source  string `json:"source"`
	Label   string `json:"label"`
	Device  string `json:"device"`
	Started int64  `json:"started"`
}

func (s *Server) handleCreateRun(w http.ResponseWriter, r *http.Request) {
	var request createRunRequest
	if err := decodeJSON(r, &request); err != nil {
		writeError(w, err)
		return
	}
	if err := s.storage.CreateRun(r.PathValue("run"), request.Source, request.Label, request.Device, request.Started); err != nil {
		writeError(w, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"run_id": r.PathValue("run")})
}

func (s *Server) handleAbortRun(w http.ResponseWriter, r *http.Request) {
	if err := s.storage.AbortRun(r.PathValue("run")); err != nil {
		writeError(w, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"aborted": true})
}

func (s *Server) handleRun(w http.ResponseWriter, r *http.Request) {
	manifest, err := s.storage.Manifest(r.PathValue("run"))
	if err != nil {
		writeError(w, err)
		return
	}
	writeJSON(w, http.StatusOK, manifest)
}

func (s *Server) handleManifest(w http.ResponseWriter, r *http.Request) {
	s.handleRun(w, r)
}

func (s *Server) handleLatest(w http.ResponseWriter, r *http.Request) {
	manifest, err := s.storage.Latest(r.PathValue("source"))
	if err != nil {
		writeError(w, err)
		return
	}
	writeJSON(w, http.StatusOK, manifest)
}

func (s *Server) handleFileStatus(w http.ResponseWriter, r *http.Request) {
	received, ok, err := s.storage.StagedSize(r.PathValue("run"), r.PathValue("key"))
	if err != nil {
		writeError(w, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"received": received, "staged": ok})
}

func (s *Server) handlePutChunk(w http.ResponseWriter, r *http.Request) {
	offset, apiErr := queryInt(r, "offset")
	if apiErr != nil {
		writeError(w, apiErr)
		return
	}
	total, apiErr := queryInt(r, "total")
	if apiErr != nil {
		writeError(w, apiErr)
		return
	}
	if r.ContentLength < 0 {
		writeError(w, apiError(http.StatusLengthRequired, "length_required", "Content-Length is required for chunk uploads"))
		return
	}
	if r.ContentLength > maxChunkBytes {
		writeError(w, apiError(http.StatusRequestEntityTooLarge, "chunk_too_large", "chunk exceeds the 16 MiB limit"))
		return
	}
	if offset+r.ContentLength > total {
		writeError(w, apiError(http.StatusBadRequest, "bad_request", "chunk extends beyond the declared file size"))
		return
	}
	received, err := s.storage.AppendChunk(r.PathValue("run"), r.PathValue("key"), offset, total, r.Body)
	if err != nil {
		writeError(w, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"received": received})
}

func (s *Server) handleDeleteFile(w http.ResponseWriter, r *http.Request) {
	if err := s.storage.DeleteStaged(r.PathValue("run"), r.PathValue("key")); err != nil {
		writeError(w, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"deleted": true})
}

type commitRequest struct {
	Files []CommitEntry `json:"files"`
}

func (s *Server) handleCommit(w http.ResponseWriter, r *http.Request) {
	var request commitRequest
	if err := decodeJSON(r, &request); err != nil {
		writeError(w, err)
		return
	}
	manifest, err := s.storage.Commit(r.PathValue("run"), request.Files)
	if err != nil {
		writeError(w, err)
		return
	}
	writeJSON(w, http.StatusOK, manifest)
}

func (s *Server) handleListRuns(w http.ResponseWriter, _ *http.Request) {
	runs, err := s.storage.Summaries()
	if err != nil {
		writeError(w, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"runs": runs})
}

func queryInt(r *http.Request, name string) (int64, *APIError) {
	values := r.URL.Query()[name]
	if len(values) != 1 {
		return 0, apiError(http.StatusBadRequest, "bad_request", "query parameter "+name+" is required exactly once")
	}
	value, err := strconv.ParseInt(values[0], 10, 64)
	if err != nil || value < 0 {
		return 0, apiError(http.StatusBadRequest, "bad_request", "query parameter "+name+" must be a non-negative integer")
	}
	return value, nil
}

func decodeJSON(r *http.Request, target any) error {
	if r.ContentLength == 0 {
		return apiError(http.StatusBadRequest, "bad_request", "request body is required")
	}
	decoder := json.NewDecoder(r.Body)
	decoder.UseNumber()
	if err := decoder.Decode(target); err != nil {
		if strings.Contains(err.Error(), "request body too large") {
			return apiError(http.StatusRequestEntityTooLarge, "too_large", "request body is too large")
		}
		return apiError(http.StatusBadRequest, "bad_json", "request body is not valid JSON")
	}
	var extra any
	if err := decoder.Decode(&extra); err != io.EOF {
		return apiError(http.StatusBadRequest, "bad_json", "request body contains trailing data")
	}
	return nil
}

func writeJSON(w http.ResponseWriter, status int, value any) {
	body, err := json.Marshal(value)
	if err != nil {
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}
	w.Header().Set("Content-Type", "application/json")
	w.Header().Set("Cache-Control", "no-store")
	w.Header().Set("X-Content-Type-Options", "nosniff")
	w.WriteHeader(status)
	_, _ = w.Write(append(body, '\n'))
}

func writeError(w http.ResponseWriter, err error) {
	var api *APIError
	if !errors.As(err, &api) {
		api = apiError(http.StatusInternalServerError, "internal", "internal server error")
	}
	payload := map[string]any{"error": api.Code, "message": api.Message}
	if len(api.Paths) != 0 {
		payload["paths"] = api.Paths
	}
	if api.HasReceived {
		payload["received"] = api.Received
	}
	writeJSON(w, api.Status, payload)
}

// Serve runs the HTTP server until the listener is closed.
func (s *Server) Serve(listener net.Listener, handler http.Handler) error {
	server := &http.Server{
		Handler:           handler,
		ReadHeaderTimeout: readHeaderLimit,
		IdleTimeout:       5 * time.Minute,
		MaxHeaderBytes:    64 << 10,
	}
	return server.Serve(listener)
}

func formatHost(addr string) string {
	host, port, err := net.SplitHostPort(addr)
	if err != nil {
		return addr
	}
	if strings.Contains(host, ":") {
		return fmt.Sprintf("[%s]:%s", host, port)
	}
	return addr
}
