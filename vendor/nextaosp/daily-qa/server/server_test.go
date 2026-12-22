package main

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"testing"
	"time"
)

func doReq(t *testing.T, h http.Handler, method, path string, body any, token string) *httptest.ResponseRecorder {
	t.Helper()
	var buf bytes.Buffer
	if body != nil {
		if err := json.NewEncoder(&buf).Encode(body); err != nil {
			t.Fatal(err)
		}
	}
	req := httptest.NewRequest(method, path, &buf)
	req.Header.Set("Content-Type", "application/json")
	if token != "" {
		req.Header.Set("X-Admin-Token", token)
	}
	rec := httptest.NewRecorder()
	h.ServeHTTP(rec, req)
	return rec
}

func TestDailyQaFullFlow(t *testing.T) {
	store, err := NewStore(filepath.Join(t.TempDir(), "data.json"))
	if err != nil {
		t.Fatal(err)
	}
	srv := NewServer(store, "secret-token")
	srv.now = func() time.Time { return time.Date(2026, 12, 22, 12, 0, 0, 0, time.UTC) }
	h := srv.Handler()

	// Submit question -> 201
	rec := doReq(t, h, "POST", "/api/v1/qa/questions", map[string]string{
		"device_hash": "dev1", "author_name": "Alice", "content": "你最喜欢的系统特性是什么？",
	}, "")
	if rec.Code != http.StatusCreated {
		t.Fatalf("submit q1 expected 201, got %d: %s", rec.Code, rec.Body.String())
	}
	var q1 Question
	_ = json.Unmarshal(rec.Body.Bytes(), &q1)

	// Same device same day -> 429
	rec = doReq(t, h, "POST", "/api/v1/qa/questions", map[string]string{
		"device_hash": "dev1", "author_name": "Alice", "content": "另一个问题？",
	}, "")
	if rec.Code != http.StatusTooManyRequests {
		t.Fatalf("daily limit expected 429, got %d", rec.Code)
	}

	// Duplicate text different device -> 409
	rec = doReq(t, h, "POST", "/api/v1/qa/questions", map[string]string{
		"device_hash": "dev2", "author_name": "Bob", "content": "  你最喜欢的系统特性是什么？ ",
	}, "")
	if rec.Code != http.StatusConflict {
		t.Fatalf("duplicate expected 409, got %d", rec.Code)
	}

	// Admin unauthorized -> 401
	if rec = doReq(t, h, "GET", "/api/v1/admin/qa/pending", nil, "wrong"); rec.Code != http.StatusUnauthorized {
		t.Fatalf("expected 401, got %d", rec.Code)
	}

	// Approve q1 and set today
	rec = doReq(t, h, "POST", "/api/v1/admin/qa/questions/"+q1.ID+"/review", map[string]any{
		"decision": "approved", "set_today": true,
	}, "secret-token")
	if rec.Code != http.StatusOK {
		t.Fatalf("review q1 expected 200, got %d", rec.Code)
	}

	// Submit two answers (one featured, one rejected)
	rec = doReq(t, h, "POST", "/api/v1/qa/questions/"+q1.ID+"/answers", map[string]string{
		"device_hash": "dev2", "author_name": "Bob", "content": "早加载 Root 很干净",
	}, "")
	var a1 Answer
	_ = json.Unmarshal(rec.Body.Bytes(), &a1)
	rec = doReq(t, h, "POST", "/api/v1/qa/questions/"+q1.ID+"/answers", map[string]string{
		"device_hash": "dev3", "author_name": "Carol", "content": "垃圾广告",
	}, "")
	var a2 Answer
	_ = json.Unmarshal(rec.Body.Bytes(), &a2)

	// Approve a1 featured, reject a2 with reason
	doReq(t, h, "POST", "/api/v1/admin/qa/answers/"+a1.ID+"/review", map[string]any{
		"decision": "approved", "featured": true, "rank": 1,
	}, "secret-token")
	doReq(t, h, "POST", "/api/v1/admin/qa/answers/"+a2.ID+"/review", map[string]any{
		"decision": "rejected", "reason": "含广告信息",
	}, "secret-token")

	// Update featured config
	rec = doReq(t, h, "PUT", "/api/v1/admin/qa/config/featured", map[string]any{
		"enabled": true, "max_count": 2, "ratio_percent": 40,
	}, "secret-token")
	if rec.Code != http.StatusOK {
		t.Fatalf("config expected 200, got %d", rec.Code)
	}

	// Verify featured endpoint
	rec = doReq(t, h, "GET", "/api/v1/qa/featured", nil, "")
	var featResp struct {
		Config FeaturedConfig `json:"config"`
		Items  []FeaturedItem `json:"items"`
	}
	_ = json.Unmarshal(rec.Body.Bytes(), &featResp)
	if !featResp.Config.Enabled || featResp.Config.MaxCount != 2 || featResp.Config.RatioPercent != 40 {
		t.Fatalf("unexpected featured config: %+v", featResp.Config)
	}
	if len(featResp.Items) != 1 || featResp.Items[0].AuthorName != "Bob" {
		t.Fatalf("unexpected featured items: %+v", featResp.Items)
	}

	// Verify rejected reason returned in /mine
	rec = doReq(t, h, "GET", "/api/v1/qa/mine?device_hash=dev3", nil, "")
	var mineResp struct {
		Answers []Answer `json:"answers"`
	}
	_ = json.Unmarshal(rec.Body.Bytes(), &mineResp)
	if len(mineResp.Answers) != 1 || mineResp.Answers[0].Status != StatusRejected || mineResp.Answers[0].RejectReason != "含广告信息" {
		t.Fatalf("unexpected mine answers: %+v", mineResp.Answers)
	}
}
