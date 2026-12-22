package main

import (
	"context"
	"crypto/subtle"
	_ "embed"
	"encoding/json"
	"errors"
	"flag"
	"log"
	"net/http"
	"os"
	"os/signal"
	"strings"
	"syscall"
	"time"
)

//go:embed admin.html
var adminHTML []byte

type Server struct {
	store      *Store
	adminToken string
	now        func() time.Time
}

func NewServer(store *Store, adminToken string) *Server {
	return &Server{
		store:      store,
		adminToken: adminToken,
		now:        time.Now,
	}
}

func writeJSON(w http.ResponseWriter, code int, v any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	w.Header().Set("X-Content-Type-Options", "nosniff")
	w.WriteHeader(code)
	_ = json.NewEncoder(w).Encode(v)
}

func writeErr(w http.ResponseWriter, code int, msg string) {
	writeJSON(w, code, map[string]string{"error": msg})
}

func (srv *Server) requireAdmin(r *http.Request) bool {
	if srv.adminToken == "" {
		return false
	}
	tok := strings.TrimSpace(r.Header.Get("X-Admin-Token"))
	if tok == "" {
		auth := r.Header.Get("Authorization")
		if strings.HasPrefix(auth, "Bearer ") {
			tok = strings.TrimSpace(strings.TrimPrefix(auth, "Bearer "))
		}
	}
	return len(tok) == len(srv.adminToken) &&
		subtle.ConstantTimeCompare([]byte(tok), []byte(srv.adminToken)) == 1
}

func (srv *Server) Handler() http.Handler {
	mux := http.NewServeMux()

	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, r *http.Request) {
		writeJSON(w, http.StatusOK, map[string]string{"status": "ok"})
	})

	mux.HandleFunc("GET /admin/", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		_, _ = w.Write(adminHTML)
	})

	mux.HandleFunc("GET /api/v1/qa/today", func(w http.ResponseWriter, r *http.Request) {
		q, ansCount, featCount, cfg := srv.store.GetToday()
		writeJSON(w, http.StatusOK, map[string]any{
			"question":        q,
			"answer_count":    ansCount,
			"featured_count":  featCount,
			"featured_config": cfg,
		})
	})

	mux.HandleFunc("GET /api/v1/qa/featured", func(w http.ResponseWriter, r *http.Request) {
		cfg, items := srv.store.GetFeatured()
		writeJSON(w, http.StatusOK, map[string]any{
			"config": cfg,
			"items":  items,
		})
	})

	mux.HandleFunc("GET /api/v1/qa/mine", func(w http.ResponseWriter, r *http.Request) {
		dh := strings.TrimSpace(r.URL.Query().Get("device_hash"))
		if dh == "" {
			writeErr(w, http.StatusBadRequest, "missing_device_hash")
			return
		}
		qs, as := srv.store.ListMine(dh)
		writeJSON(w, http.StatusOK, map[string]any{
			"questions": qs,
			"answers":   as,
		})
	})

	mux.HandleFunc("POST /api/v1/qa/questions", func(w http.ResponseWriter, r *http.Request) {
		var req struct {
			DeviceHash string `json:"device_hash"`
			AuthorName string `json:"author_name"`
			Content    string `json:"content"`
		}
		if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 16*1024)).Decode(&req); err != nil {
			writeErr(w, http.StatusBadRequest, "invalid_json")
			return
		}
		q, err := srv.store.SubmitQuestion(req.DeviceHash, req.AuthorName, req.Content, srv.now())
		if err != nil {
			switch {
			case errors.Is(err, ErrDailyLimit):
				writeErr(w, http.StatusTooManyRequests, "daily_limit_exceeded")
			case errors.Is(err, ErrDuplicate):
				writeErr(w, http.StatusConflict, "duplicate_question")
			case errors.Is(err, ErrBadInput):
				writeErr(w, http.StatusBadRequest, "bad_input")
			default:
				writeErr(w, http.StatusInternalServerError, "server_error")
			}
			return
		}
		writeJSON(w, http.StatusCreated, q)
	})

	mux.HandleFunc("GET /api/v1/qa/questions/{id}/answers", func(w http.ResponseWriter, r *http.Request) {
		id := r.PathValue("id")
		list, err := srv.store.ListAnswers(id)
		if err != nil {
			if errors.Is(err, ErrNotFound) {
				writeErr(w, http.StatusNotFound, "not_found")
				return
			}
			writeErr(w, http.StatusInternalServerError, "server_error")
			return
		}
		writeJSON(w, http.StatusOK, map[string]any{"answers": list})
	})

	mux.HandleFunc("POST /api/v1/qa/questions/{id}/answers", func(w http.ResponseWriter, r *http.Request) {
		id := r.PathValue("id")
		var req struct {
			DeviceHash string `json:"device_hash"`
			AuthorName string `json:"author_name"`
			Content    string `json:"content"`
		}
		if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 16*1024)).Decode(&req); err != nil {
			writeErr(w, http.StatusBadRequest, "invalid_json")
			return
		}
		a, err := srv.store.SubmitAnswer(id, req.DeviceHash, req.AuthorName, req.Content, srv.now())
		if err != nil {
			switch {
			case errors.Is(err, ErrNotFound):
				writeErr(w, http.StatusNotFound, "not_found")
			case errors.Is(err, ErrBadInput):
				writeErr(w, http.StatusBadRequest, "bad_input")
			default:
				writeErr(w, http.StatusInternalServerError, "server_error")
			}
			return
		}
		writeJSON(w, http.StatusCreated, a)
	})

	// Admin endpoints
	mux.HandleFunc("GET /api/v1/admin/qa/pending", func(w http.ResponseWriter, r *http.Request) {
		if !srv.requireAdmin(r) {
			writeErr(w, http.StatusUnauthorized, "unauthorized")
			return
		}
		qs, as := srv.store.ListPending()
		cfg, _ := srv.store.GetFeatured()
		writeJSON(w, http.StatusOK, map[string]any{
			"questions":       qs,
			"answers":         as,
			"featured_config": cfg,
		})
	})

	mux.HandleFunc("POST /api/v1/admin/qa/questions/{id}/review", func(w http.ResponseWriter, r *http.Request) {
		if !srv.requireAdmin(r) {
			writeErr(w, http.StatusUnauthorized, "unauthorized")
			return
		}
		var req struct {
			Decision string `json:"decision"`
			Reason   string `json:"reason"`
			SetToday bool   `json:"set_today"`
		}
		if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 8*1024)).Decode(&req); err != nil {
			writeErr(w, http.StatusBadRequest, "invalid_json")
			return
		}
		q, err := srv.store.ReviewQuestion(r.PathValue("id"), req.Decision, req.Reason, req.SetToday, srv.now())
		if err != nil {
			if errors.Is(err, ErrNotFound) {
				writeErr(w, http.StatusNotFound, "not_found")
			} else if errors.Is(err, ErrBadDecision) {
				writeErr(w, http.StatusBadRequest, "bad_decision")
			} else {
				writeErr(w, http.StatusInternalServerError, "server_error")
			}
			return
		}
		writeJSON(w, http.StatusOK, q)
	})

	mux.HandleFunc("POST /api/v1/admin/qa/answers/{id}/review", func(w http.ResponseWriter, r *http.Request) {
		if !srv.requireAdmin(r) {
			writeErr(w, http.StatusUnauthorized, "unauthorized")
			return
		}
		var req struct {
			Decision string `json:"decision"`
			Reason   string `json:"reason"`
			Featured bool   `json:"featured"`
			Rank     int    `json:"rank"`
		}
		if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 8*1024)).Decode(&req); err != nil {
			writeErr(w, http.StatusBadRequest, "invalid_json")
			return
		}
		a, err := srv.store.ReviewAnswer(r.PathValue("id"), req.Decision, req.Reason, req.Featured, req.Rank)
		if err != nil {
			if errors.Is(err, ErrNotFound) {
				writeErr(w, http.StatusNotFound, "not_found")
			} else if errors.Is(err, ErrBadDecision) {
				writeErr(w, http.StatusBadRequest, "bad_decision")
			} else {
				writeErr(w, http.StatusInternalServerError, "server_error")
			}
			return
		}
		writeJSON(w, http.StatusOK, a)
	})

	mux.HandleFunc("PUT /api/v1/admin/qa/config/featured", func(w http.ResponseWriter, r *http.Request) {
		if !srv.requireAdmin(r) {
			writeErr(w, http.StatusUnauthorized, "unauthorized")
			return
		}
		var req struct {
			Enabled      bool `json:"enabled"`
			MaxCount     int  `json:"max_count"`
			RatioPercent int  `json:"ratio_percent"`
		}
		if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 4*1024)).Decode(&req); err != nil {
			writeErr(w, http.StatusBadRequest, "invalid_json")
			return
		}
		cfg, err := srv.store.UpdateFeaturedConfig(req.Enabled, req.MaxCount, req.RatioPercent, srv.now())
		if err != nil {
			writeErr(w, http.StatusBadRequest, "bad_input")
			return
		}
		writeJSON(w, http.StatusOK, cfg)
	})

	return mux
}

func main() {
	bind := flag.String("bind", "127.0.0.1:18444", "listen address")
	dataFile := flag.String("data", "/var/lib/nextaosp-dailyqa/data.json", "json store path")
	adminToken := flag.String("admin-token", "", "admin bearer token")
	adminTokenFile := flag.String("admin-token-file", "", "path to file containing admin token")
	flag.Parse()

	tok := strings.TrimSpace(*adminToken)
	if tok == "" && *adminTokenFile != "" {
		b, err := os.ReadFile(*adminTokenFile)
		if err != nil {
			log.Fatalf("read admin token file: %v", err)
		}
		tok = strings.TrimSpace(string(b))
	}
	if tok == "" {
		tok = strings.TrimSpace(os.Getenv("DAILYQA_ADMIN_TOKEN"))
	}

	store, err := NewStore(*dataFile)
	if err != nil {
		log.Fatalf("init store: %v", err)
	}
	srv := NewServer(store, tok)
	httpSrv := &http.Server{
		Addr:              *bind,
		Handler:           srv.Handler(),
		ReadHeaderTimeout: 10 * time.Second,
		ReadTimeout:       15 * time.Second,
		WriteTimeout:      15 * time.Second,
		IdleTimeout:       60 * time.Second,
	}

	stop := make(chan os.Signal, 1)
	signal.Notify(stop, syscall.SIGINT, syscall.SIGTERM)
	go func() {
		<-stop
		ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		defer cancel()
		_ = httpSrv.Shutdown(ctx)
	}()

	log.Printf("NEXTAOSP daily-qa listening on %s (data=%s, admin_auth=%v)", *bind, *dataFile, tok != "")
	if err := httpSrv.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
		log.Fatalf("listen: %v", err)
	}
}
