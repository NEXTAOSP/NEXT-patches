// SPDX-License-Identifier: Apache-2.0
package main

import (
	"bytes"
	"encoding/json"
	"io"
	"log"
	"net/http"
	"net/http/httptest"
	"testing"
)

const testToken = "0123456789abcdef0123456789abcdef"

func newTestServer(t *testing.T) (*Storage, *httptest.Server) {
	t.Helper()
	storage := newTestStorage(t, 1<<20)
	server, err := NewServer(storage, testToken, log.New(io.Discard, "", 0))
	if err != nil {
		t.Fatalf("NewServer: %v", err)
	}
	httpServer := httptest.NewServer(server.Handler())
	t.Cleanup(httpServer.Close)
	return storage, httpServer
}

func doRequest(t *testing.T, method, target string, body []byte, token string) (*http.Response, []byte) {
	t.Helper()
	request, err := http.NewRequest(method, target, bytes.NewReader(body))
	if err != nil {
		t.Fatalf("NewRequest: %v", err)
	}
	if token != "" {
		request.Header.Set("Authorization", "Bearer "+token)
	}
	if body != nil {
		request.Header.Set("Content-Type", "application/json")
	}
	response, err := http.DefaultClient.Do(request)
	if err != nil {
		t.Fatalf("%s %s: %v", method, target, err)
	}
	defer response.Body.Close()
	payload, err := io.ReadAll(response.Body)
	if err != nil {
		t.Fatalf("read response: %v", err)
	}
	return response, payload
}

func TestHTTPUploadResumeCommitAndList(t *testing.T) {
	_, server := newTestServer(t)
	base := server.URL

	if response, _ := doRequest(t, http.MethodGet, base+"/v1/info", nil, ""); response.StatusCode != http.StatusUnauthorized {
		t.Fatalf("unauthenticated info status = %d", response.StatusCode)
	}
	response, payload := doRequest(t, http.MethodGet, base+"/v1/info", nil, testToken)
	if response.StatusCode != http.StatusOK {
		t.Fatalf("info status = %d: %s", response.StatusCode, payload)
	}
	var info map[string]any
	if err := json.Unmarshal(payload, &info); err != nil || info["protocol"].(float64) != protocolVersion {
		t.Fatalf("info = %s", payload)
	}

	create := map[string]any{"source": testSource, "label": "DCIM", "device": "cerro", "started": 1_700_000_000}
	body, _ := json.Marshal(create)
	response, payload = doRequest(t, http.MethodPut, base+"/v1/runs/"+testRun, body, testToken)
	if response.StatusCode != http.StatusOK {
		t.Fatalf("create run status = %d: %s", response.StatusCode, payload)
	}

	key := "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
	chunkURL := base + "/v1/runs/" + testRun + "/files/" + key
	response, payload = doRequest(t, http.MethodPut,
		chunkURL+"?offset=0&total=11", []byte("hello "), testToken)
	if response.StatusCode != http.StatusOK {
		t.Fatalf("first chunk status = %d: %s", response.StatusCode, payload)
	}
	// A stale offset must return the received byte count so the client resumes.
	response, payload = doRequest(t, http.MethodPut,
		chunkURL+"?offset=3&total=11", []byte("xxx"), testToken)
	if response.StatusCode != http.StatusConflict {
		t.Fatalf("stale offset status = %d: %s", response.StatusCode, payload)
	}
	var conflict map[string]any
	_ = json.Unmarshal(payload, &conflict)
	if conflict["error"] != "offset_mismatch" || conflict["received"].(float64) != 6 {
		t.Fatalf("stale offset body = %s", payload)
	}
	response, payload = doRequest(t, http.MethodGet, chunkURL, nil, testToken)
	if response.StatusCode != http.StatusOK {
		t.Fatalf("status probe = %d: %s", response.StatusCode, payload)
	}
	var probe map[string]any
	_ = json.Unmarshal(payload, &probe)
	if probe["received"].(float64) != 6 {
		t.Fatalf("status probe = %s", payload)
	}
	response, payload = doRequest(t, http.MethodPut,
		chunkURL+"?offset=6&total=11", []byte("world"), testToken)
	if response.StatusCode != http.StatusOK {
		t.Fatalf("resume chunk status = %d: %s", response.StatusCode, payload)
	}

	commit := map[string]any{"files": []map[string]any{{
		"path": "DCIM/a.txt", "size": 11, "mtime": 1_700_000_000_000, "key": key,
	}}}
	body, _ = json.Marshal(commit)
	response, payload = doRequest(t, http.MethodPost, base+"/v1/runs/"+testRun+"/commit", body, testToken)
	if response.StatusCode != http.StatusOK {
		t.Fatalf("commit status = %d: %s", response.StatusCode, payload)
	}
	var manifest Manifest
	if err := json.Unmarshal(payload, &manifest); err != nil || len(manifest.Files) != 1 {
		t.Fatalf("manifest = %s", payload)
	}
	// A chunk write against a published run must be rejected, not crash.
	response, payload = doRequest(t, http.MethodPut,
		chunkURL+"?offset=0&total=11", []byte("again"), testToken)
	if response.StatusCode != http.StatusConflict {
		t.Fatalf("chunk after commit status = %d: %s", response.StatusCode, payload)
	}
	var committed map[string]any
	_ = json.Unmarshal(payload, &committed)
	if committed["error"] != "run_committed" {
		t.Fatalf("chunk after commit body = %s", payload)
	}

	response, payload = doRequest(t, http.MethodGet, base+"/v1/runs/"+testRun+"/manifest", nil, testToken)
	if response.StatusCode != http.StatusOK {
		t.Fatalf("manifest fetch = %d: %s", response.StatusCode, payload)
	}
	response, payload = doRequest(t, http.MethodGet, base+"/v1/sources/"+testSource+"/latest", nil, testToken)
	if response.StatusCode != http.StatusOK {
		t.Fatalf("latest = %d: %s", response.StatusCode, payload)
	}
	response, payload = doRequest(t, http.MethodGet, base+"/v1/runs", nil, testToken)
	if response.StatusCode != http.StatusOK {
		t.Fatalf("list = %d: %s", response.StatusCode, payload)
	}
	var list struct {
		Runs []RunSummary `json:"runs"`
	}
	if err := json.Unmarshal(payload, &list); err != nil || len(list.Runs) != 1 || !list.Runs[0].Latest {
		t.Fatalf("list = %s", payload)
	}
}

func TestHTTPMissingBlobsAndTraversal(t *testing.T) {
	_, server := newTestServer(t)
	base := server.URL
	body, _ := json.Marshal(map[string]any{"source": testSource, "label": "x", "device": "cerro", "started": 1_700_000_000})
	if response, payload := doRequest(t, http.MethodPut, base+"/v1/runs/"+testRun, body, testToken); response.StatusCode != http.StatusOK {
		t.Fatalf("create: %s", payload)
	}
	commit := map[string]any{"files": []map[string]any{{
		"path": "a.txt", "size": 1, "mtime": 1, "sha256": "1111111111111111111111111111111111111111111111111111111111111111",
	}}}
	body, _ = json.Marshal(commit)
	response, payload := doRequest(t, http.MethodPost, base+"/v1/runs/"+testRun+"/commit", body, testToken)
	if response.StatusCode != http.StatusConflict {
		t.Fatalf("missing blob status = %d: %s", response.StatusCode, payload)
	}
	var conflict map[string]any
	_ = json.Unmarshal(payload, &conflict)
	if conflict["error"] != "missing_blobs" {
		t.Fatalf("missing blob body = %s", payload)
	}

	key := "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
	if response, payload := doRequest(t, http.MethodPut,
		base+"/v1/runs/"+testRun+"/files/"+key+"?offset=0&total=1", []byte("x"), testToken); response.StatusCode != http.StatusOK {
		t.Fatalf("chunk: %s", payload)
	}
	commit = map[string]any{"files": []map[string]any{{"path": "../escape", "size": 1, "mtime": 1, "key": key}}}
	body, _ = json.Marshal(commit)
	response, payload = doRequest(t, http.MethodPost, base+"/v1/runs/"+testRun+"/commit", body, testToken)
	if response.StatusCode != http.StatusBadRequest {
		t.Fatalf("traversal status = %d: %s", response.StatusCode, payload)
	}
	var bad map[string]any
	_ = json.Unmarshal(payload, &bad)
	if bad["error"] != "bad_path" {
		t.Fatalf("traversal body = %s", payload)
	}
}

func TestHTTPChunkLimits(t *testing.T) {
	_, server := newTestServer(t)
	base := server.URL
	body, _ := json.Marshal(map[string]any{"source": testSource, "label": "x", "device": "cerro", "started": 1_700_000_000})
	if response, payload := doRequest(t, http.MethodPut, base+"/v1/runs/"+testRun, body, testToken); response.StatusCode != http.StatusOK {
		t.Fatalf("create: %s", payload)
	}
	key := "cccccccccccccccccccccccccccccccc"
	chunk := base + "/v1/runs/" + testRun + "/files/" + key
	if response, payload := doRequest(t, http.MethodPut, chunk+"?offset=0&total=4", []byte("toolong"), testToken); response.StatusCode != http.StatusBadRequest {
		t.Fatalf("oversized chunk status = %d: %s", response.StatusCode, payload)
	}
	if response, payload := doRequest(t, http.MethodPut, chunk+"?offset=0", []byte("x"), testToken); response.StatusCode != http.StatusBadRequest {
		t.Fatalf("missing total status = %d: %s", response.StatusCode, payload)
	}
}
