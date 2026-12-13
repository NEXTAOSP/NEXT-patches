// SPDX-License-Identifier: Apache-2.0
package main

import (
	"crypto/rsa"
	"embed"
	"encoding/json"
	"io"
	"log"
	"mime"
	"net"
	"net/http"
	"strconv"
	"strings"
	"time"
)

//go:embed web/*
var webAssets embed.FS

const (
	sessionCookieName = "aurora_zt_session"
	rpcMaxBody        = maxEnvelopeSize
	requestMaxSkew    = 600 // seconds
)

type rpcRequest struct {
	Op              string          `json:"op"`
	TS              int64           `json:"ts"`
	Nonce           string          `json:"nonce"`
	Session         string          `json:"session,omitempty"`
	Username        string          `json:"username,omitempty"`
	Password        string          `json:"password,omitempty"`
	CurrentPassword string          `json:"current_password,omitempty"`
	NewPassword     string          `json:"new_password,omitempty"`
	IMEI            string          `json:"imei,omitempty"`
	Serial          string          `json:"serial,omitempty"`
	DeviceName      string          `json:"device_name,omitempty"`
	DevicePublicKey string          `json:"device_public_key,omitempty"`
	DeviceID        string          `json:"device_id,omitempty"`
	ZeroTier        *ZeroTierConfig `json:"zerotier,omitempty"`
}

type rpcOutcome struct {
	Result       any
	Error        string
	SessionToken string
	ClearSession bool
}

type Server struct {
	store          *Store
	keys           *ServerKeys
	name           string
	tlsFingerprint string
	limiter        *rateLimiter
	authLimiter    *rateLimiter
	nonces         *nonceCache
	logins         *loginGuard
}

func NewServer(store *Store, keys *ServerKeys, name, tlsFingerprint string) *Server {
	return &Server{
		store:          store,
		keys:           keys,
		name:           name,
		tlsFingerprint: tlsFingerprint,
		limiter:        newRateLimiter(120, 40),
		authLimiter:    newRateLimiter(10, 8),
		nonces:         newNonceCache(),
		logins:         newLoginGuard(),
	}
}

func (s *Server) Handler() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("/", s.handleRoot)
	mux.HandleFunc("/api/v1/health", s.handleHealth)
	mux.HandleFunc("/api/v1/keys", s.handleKeys)
	mux.HandleFunc("/api/v1/rpc", s.handleRPC)
	return s.securityHeaders(s.logRequests(mux))
}

func (s *Server) securityHeaders(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Security-Policy", "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; connect-src 'self'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'")
		w.Header().Set("X-Content-Type-Options", "nosniff")
		w.Header().Set("X-Frame-Options", "DENY")
		w.Header().Set("Referrer-Policy", "no-referrer")
		w.Header().Set("Permissions-Policy", "camera=(), microphone=(), geolocation=()")
		w.Header().Set("Cross-Origin-Opener-Policy", "same-origin")
		w.Header().Set("Cross-Origin-Resource-Policy", "same-origin")
		w.Header().Set("Cache-Control", "no-store")
		next.ServeHTTP(w, r)
	})
}

type statusWriter struct {
	http.ResponseWriter
	status int
}

func (w *statusWriter) WriteHeader(status int) {
	w.status = status
	w.ResponseWriter.WriteHeader(status)
}

func (w *statusWriter) Write(data []byte) (int, error) {
	if w.status == 0 {
		w.status = http.StatusOK
	}
	return w.ResponseWriter.Write(data)
}

func (s *Server) logRequests(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		start := time.Now()
		writer := &statusWriter{ResponseWriter: w}
		next.ServeHTTP(writer, r)
		if writer.status == 0 {
			writer.status = http.StatusOK
		}
		// Deliberately omit query strings, bodies, identifiers and client addresses.
		log.Printf("%s %s %d %s", r.Method, r.URL.Path, writer.status, time.Since(start).Round(time.Millisecond))
	})
}

func (s *Server) handleRoot(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet && r.Method != http.MethodHead {
		w.WriteHeader(http.StatusMethodNotAllowed)
		return
	}
	name := strings.TrimPrefix(r.URL.Path, "/")
	if name == "" {
		name = "index.html"
	}
	if strings.Contains(name, "..") || strings.ContainsAny(name, "/\\") {
		http.NotFound(w, r)
		return
	}
	contentType := ""
	switch name {
	case "index.html":
		contentType = "text/html; charset=utf-8"
	case "app.mjs", "envelope.mjs":
		contentType = "text/javascript; charset=utf-8"
	case "style.css":
		contentType = "text/css; charset=utf-8"
	case "favicon.svg":
		contentType = "image/svg+xml"
	default:
		http.NotFound(w, r)
		return
	}
	data, err := webAssets.ReadFile("web/" + name)
	if err != nil {
		http.NotFound(w, r)
		return
	}
	w.Header().Set("Content-Type", contentType)
	if r.Method == http.MethodHead {
		w.Header().Set("Content-Length", strconv.Itoa(len(data)))
		w.WriteHeader(http.StatusOK)
		return
	}
	_, _ = w.Write(data)
}

func (s *Server) handleHealth(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet {
		w.WriteHeader(http.StatusMethodNotAllowed)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"ok": true, "protocol": protocolVersion})
}

func (s *Server) handleKeys(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet {
		w.WriteHeader(http.StatusMethodNotAllowed)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"protocol":        protocolVersion,
		"server":          s.name,
		"envelope_key":    s.keys.EnvelopePublic,
		"signing_key":     s.keys.SigningPublic,
		"key_id":          s.keys.KeyID,
		"tls_fingerprint": s.tlsFingerprint,
		"max_devices":     maxAccountDevices,
	})
}

func (s *Server) handleRPC(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		w.WriteHeader(http.StatusMethodNotAllowed)
		return
	}
	if !s.sameOrigin(r) {
		writeJSON(w, http.StatusForbidden, map[string]any{"error": "origin_rejected"})
		return
	}
	mediaType, _, err := mime.ParseMediaType(r.Header.Get("Content-Type"))
	if err != nil || mediaType != "application/json" {
		writeJSON(w, http.StatusUnsupportedMediaType, map[string]any{"error": "json_required"})
		return
	}
	ip := remoteIP(r)
	if !s.limiter.allow(ip) {
		writeJSON(w, http.StatusTooManyRequests, map[string]any{"error": "rate_limited"})
		return
	}
	if r.ContentLength > rpcMaxBody {
		writeJSON(w, http.StatusRequestEntityTooLarge, map[string]any{"error": "too_large"})
		return
	}
	r.Body = http.MaxBytesReader(w, r.Body, rpcMaxBody)
	body, err := io.ReadAll(r.Body)
	if err != nil {
		writeJSON(w, http.StatusRequestEntityTooLarge, map[string]any{"error": "too_large"})
		return
	}
	var envelope Envelope
	if err := json.Unmarshal(body, &envelope); err != nil {
		writeJSON(w, http.StatusBadRequest, map[string]any{"error": "bad_envelope"})
		return
	}
	plaintext, clientPublic, err := s.keys.OpenRequest(&envelope)
	if err != nil {
		writeJSON(w, http.StatusBadRequest, map[string]any{"error": "bad_envelope"})
		return
	}
	var request rpcRequest
	if err := json.Unmarshal(plaintext, &request); err != nil {
		s.replyEncrypted(w, r, clientPublic, rpcOutcome{Error: "invalid_request"}, envelope.Alg)
		return
	}
	now := time.Now().Unix()
	if request.TS < now-requestMaxSkew || request.TS > now+requestMaxSkew {
		s.replyEncrypted(w, r, clientPublic, rpcOutcome{Error: "stale_request"}, envelope.Alg)
		return
	}
	if !s.nonces.accept(request.Nonce, now) {
		s.replyEncrypted(w, r, clientPublic, rpcOutcome{Error: "duplicate_request"}, envelope.Alg)
		return
	}
	outcome := s.dispatch(r, &request)
	s.replyEncrypted(w, r, clientPublic, outcome, envelope.Alg)
}

func (s *Server) replyEncrypted(w http.ResponseWriter, r *http.Request, clientPublic *rsa.PublicKey, outcome rpcOutcome, alg string) {
	if outcome.SessionToken != "" {
		s.setSessionCookie(w, r, outcome.SessionToken)
	}
	if outcome.ClearSession {
		s.clearSessionCookie(w, r)
	}
	response := map[string]any{"ok": outcome.Error == ""}
	if outcome.Error != "" {
		response["error"] = outcome.Error
	} else {
		response["result"] = outcome.Result
	}
	payload, err := json.Marshal(response)
	if err != nil {
		writeJSON(w, http.StatusInternalServerError, map[string]any{"error": "internal"})
		return
	}
	sealed, err := s.keys.SealResponse(clientPublic, payload, alg)
	if err != nil {
		writeJSON(w, http.StatusInternalServerError, map[string]any{"error": "internal"})
		return
	}
	writeJSON(w, http.StatusOK, sealed)
}

func (s *Server) setSessionCookie(w http.ResponseWriter, r *http.Request, token string) {
	http.SetCookie(w, &http.Cookie{
		Name:     sessionCookieName,
		Value:    token,
		Path:     "/",
		MaxAge:   int(sessionTTL / time.Second),
		HttpOnly: true,
		Secure:   r.TLS != nil,
		SameSite: http.SameSiteStrictMode,
	})
}

func (s *Server) clearSessionCookie(w http.ResponseWriter, r *http.Request) {
	http.SetCookie(w, &http.Cookie{
		Name:     sessionCookieName,
		Value:    "",
		Path:     "/",
		MaxAge:   -1,
		HttpOnly: true,
		Secure:   r.TLS != nil,
		SameSite: http.SameSiteStrictMode,
	})
}

func (s *Server) sameOrigin(r *http.Request) bool {
	origin := r.Header.Get("Origin")
	if origin == "" {
		return true
	}
	scheme := "https"
	if r.TLS == nil {
		scheme = "http"
	}
	if forwarded := strings.ToLower(r.Header.Get("X-Forwarded-Proto")); forwarded == "https" || forwarded == "http" {
		scheme = forwarded
	}
	return origin == scheme+"://"+r.Host
}

func remoteIP(r *http.Request) string {
	host, _, err := net.SplitHostPort(r.RemoteAddr)
	if err != nil {
		return r.RemoteAddr
	}
	return host
}

func writeJSON(w http.ResponseWriter, status int, value any) {
	data, err := json.Marshal(value)
	if err != nil {
		http.Error(w, "internal", http.StatusInternalServerError)
		return
	}
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.Header().Set("Content-Length", strconv.Itoa(len(data)))
	w.WriteHeader(status)
	_, _ = w.Write(data)
}
