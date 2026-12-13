// SPDX-License-Identifier: Apache-2.0
package main

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"testing"
)

func TestDaemonStatusReportsStealthDefaults(t *testing.T) {
	dir := t.TempDir()
	srv := newDaemonServer(dir, "/nonexistent/core", 3004, 3003)
	req := httptest.NewRequest(http.MethodGet, "/v1/status", nil)
	rec := httptest.NewRecorder()
	srv.routes().ServeHTTP(rec, req)

	if rec.Code != http.StatusOK {
		t.Fatalf("expected 200, got %d: %s", rec.Code, rec.Body.String())
	}
	var resp statusResponse
	if err := json.Unmarshal(rec.Body.Bytes(), &resp); err != nil {
		t.Fatalf("decode status: %v", err)
	}
	if resp.State != stateStopped {
		t.Fatalf("expected state=stopped, got %s", resp.State)
	}
	if resp.StealthSummary.UsesVpnService || resp.StealthSummary.CreatesTunIf || resp.StealthSummary.SetsHttpProxy {
		t.Fatalf("stealth invariants violated: %+v", resp.StealthSummary)
	}
	if resp.StealthSummary.TProxyFwmark != "0x10000000/0x10000000" {
		t.Fatalf("unexpected fwmark: %s", resp.StealthSummary.TProxyFwmark)
	}
}

func TestDaemonStartRejectsInvalidPolicy(t *testing.T) {
	dir := t.TempDir()
	srv := newDaemonServer(dir, "/nonexistent/core", 3004, 3003)
	body := `{"profile_id":"p1","profile_yaml":"proxies: []","policy":{"version":99,"mode":"bad","rules":[]}}`
	req := httptest.NewRequest(http.MethodPost, "/v1/start", bytes.NewBufferString(body))
	rec := httptest.NewRecorder()
	srv.routes().ServeHTTP(rec, req)

	if rec.Code != http.StatusBadRequest {
		t.Fatalf("expected 400 for invalid policy, got %d: %s", rec.Code, rec.Body.String())
	}
}

func TestEnsureCoreHomeSeedsGeoDatabases(t *testing.T) {
	stateDir := t.TempDir()
	seedDir := t.TempDir()
	for _, name := range []string{"geoip.metadb", "GeoIP.dat", "GeoSite.dat"} {
		if err := os.WriteFile(filepath.Join(seedDir, name), []byte("seed-"+name), 0o644); err != nil {
			t.Fatalf("write seed %s: %v", name, err)
		}
	}

	sup := newCoreSupervisor("/nonexistent/core", stateDir, 3004, 3004)
	sup.geoSeedDir = seedDir

	// Pre-create one existing file to ensure seeding never overwrites user-updated databases.
	if err := os.MkdirAll(sup.coreHomeDir(), 0o770); err != nil {
		t.Fatalf("mkdir core-home: %v", err)
	}
	existingPath := filepath.Join(sup.coreHomeDir(), "GeoSite.dat")
	if err := os.WriteFile(existingPath, []byte("custom-geosite"), 0o660); err != nil {
		t.Fatalf("write existing geosite: %v", err)
	}

	if err := sup.ensureCoreHome(); err != nil {
		t.Fatalf("ensureCoreHome: %v", err)
	}

	gotMMDB, err := os.ReadFile(filepath.Join(sup.coreHomeDir(), "geoip.metadb"))
	if err != nil || string(gotMMDB) != "seed-geoip.metadb" {
		t.Fatalf("expected seeded geoip.metadb, got %q (err=%v)", string(gotMMDB), err)
	}
	gotGeoIP, err := os.ReadFile(filepath.Join(sup.coreHomeDir(), "GeoIP.dat"))
	if err != nil || string(gotGeoIP) != "seed-GeoIP.dat" {
		t.Fatalf("expected seeded GeoIP.dat, got %q (err=%v)", string(gotGeoIP), err)
	}
	gotGeoSite, err := os.ReadFile(existingPath)
	if err != nil || string(gotGeoSite) != "custom-geosite" {
		t.Fatalf("expected existing GeoSite.dat preserved, got %q (err=%v)", string(gotGeoSite), err)
	}
}
