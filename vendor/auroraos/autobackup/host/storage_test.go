// SPDX-License-Identifier: Apache-2.0
package main

import (
	"errors"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

const (
	testSource = "0011223344556677"
	testRun    = "00112233445566778899aabbccddeeff"
	testRun2   = "00112233445566778899aabbccddee00"
	testRun3   = "00112233445566778899aabbccddee01"
)

func newTestStorage(t *testing.T, quota int64) *Storage {
	t.Helper()
	storage, err := NewStorage(t.TempDir(), quota, 1<<30, 10)
	if err != nil {
		t.Fatalf("NewStorage: %v", err)
	}
	return storage
}

func appendString(t *testing.T, storage *Storage, run, key, value string, offset, total int64) int64 {
	t.Helper()
	received, err := storage.AppendChunk(run, key, offset, total, strings.NewReader(value))
	if err != nil {
		t.Fatalf("AppendChunk: %v", err)
	}
	return received
}

func TestCommitAndRestore(t *testing.T) {
	storage := newTestStorage(t, 1<<20)
	if err := storage.CreateRun(testRun, testSource, "Pictures", "cerro", 1_700_000_000); err != nil {
		t.Fatalf("CreateRun: %v", err)
	}
	key := "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
	if got := appendString(t, storage, testRun, key, "hello ", 0, 11); got != 6 {
		t.Fatalf("first chunk received %d, want 6", got)
	}
	if got := appendString(t, storage, testRun, key, "world", 6, 11); got != 11 {
		t.Fatalf("second chunk received %d, want 11", got)
	}
	manifest, err := storage.Commit(testRun, []CommitEntry{{
		Path: "DCIM/a.txt", Size: 11, Mtime: 1_700_000_000_000, Key: key,
	}})
	if err != nil {
		t.Fatalf("Commit: %v", err)
	}
	if len(manifest.Files) != 1 || manifest.Files[0].SHA256 == "" {
		t.Fatalf("unexpected manifest: %+v", manifest)
	}
	if storage.UsedBytes() != 11 {
		t.Fatalf("used bytes = %d, want 11", storage.UsedBytes())
	}
	if verified, err := storage.Verify(testRun); err != nil || verified != 1 {
		t.Fatalf("Verify = %d, %v", verified, err)
	}
	dest := t.TempDir()
	restored, skipped, err := storage.Restore(testRun, dest, false)
	if err != nil || restored != 1 || skipped != 0 {
		t.Fatalf("Restore = %d, %d, %v", restored, skipped, err)
	}
	data, err := os.ReadFile(filepath.Join(dest, "DCIM", "a.txt"))
	if err != nil || string(data) != "hello world" {
		t.Fatalf("restored file = %q, %v", data, err)
	}

	// A second run reuses the blob by digest and must not duplicate storage.
	if err := storage.CreateRun(testRun2, testSource, "Pictures", "cerro", 1_700_000_100); err != nil {
		t.Fatalf("CreateRun 2: %v", err)
	}
	second, err := storage.Commit(testRun2, []CommitEntry{{
		Path: "DCIM/a.txt", Size: 11, Mtime: 1_700_000_000_000, SHA256: manifest.Files[0].SHA256,
	}})
	if err != nil {
		t.Fatalf("Commit 2: %v", err)
	}
	if second.RunID != testRun2 || storage.UsedBytes() != 11 {
		t.Fatalf("dedupe failed: %+v used=%d", second, storage.UsedBytes())
	}
	summaries, err := storage.Summaries()
	if err != nil || len(summaries) != 2 {
		t.Fatalf("Summaries = %+v, %v", summaries, err)
	}
	if !summaries[0].Latest || summaries[0].RunID != testRun2 {
		t.Fatalf("latest summary = %+v", summaries[0])
	}
}

func TestOffsetMismatchReturnsReceived(t *testing.T) {
	storage := newTestStorage(t, 1<<20)
	if err := storage.CreateRun(testRun, testSource, "Music", "cerro", 1_700_000_000); err != nil {
		t.Fatalf("CreateRun: %v", err)
	}
	key := "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
	appendString(t, storage, testRun, key, "abcde", 0, 10)
	_, err := storage.AppendChunk(testRun, key, 3, 10, strings.NewReader("xyz"))
	var api *APIError
	if !errors.As(err, &api) || api.Code != "offset_mismatch" || !api.HasReceived || api.Received != 5 {
		t.Fatalf("expected offset_mismatch with received=5, got %#v", err)
	}
	if got := appendString(t, storage, testRun, key, "fghij", 5, 10); got != 10 {
		t.Fatalf("resume received %d", got)
	}
}

func TestRejectsTraversalAndDuplicatePaths(t *testing.T) {
	storage := newTestStorage(t, 1<<20)
	if err := storage.CreateRun(testRun, testSource, "Documents", "cerro", 1_700_000_000); err != nil {
		t.Fatalf("CreateRun: %v", err)
	}
	key := "cccccccccccccccccccccccccccccccc"
	appendString(t, storage, testRun, key, "x", 0, 1)
	_, err := storage.Commit(testRun, []CommitEntry{{Path: "../escape", Size: 1, Key: key}})
	var api *APIError
	if !errors.As(err, &api) || api.Code != "bad_path" {
		t.Fatalf("expected bad_path, got %v", err)
	}
	_, err = storage.Commit(testRun, []CommitEntry{
		{Path: "a", Size: 1, Key: key},
		{Path: "a", Size: 1, Key: key},
	})
	if !errors.As(err, &api) || api.Code != "duplicate_path" {
		t.Fatalf("expected duplicate_path, got %v", err)
	}
}

func TestQuotaExceeded(t *testing.T) {
	storage := newTestStorage(t, 10)
	if err := storage.CreateRun(testRun, testSource, "Videos", "cerro", 1_700_000_000); err != nil {
		t.Fatalf("CreateRun: %v", err)
	}
	key := "dddddddddddddddddddddddddddddddd"
	_, err := storage.AppendChunk(testRun, key, 0, 11, strings.NewReader("0123456789A"))
	var api *APIError
	if !errors.As(err, &api) || api.Code != "quota_exceeded" {
		t.Fatalf("expected quota_exceeded, got %v", err)
	}
	if storage.UsedBytes() != 0 {
		t.Fatalf("quota failure must not store bytes, used=%d", storage.UsedBytes())
	}
}

func TestPruneKeepsRetentionAndCollectsBlobs(t *testing.T) {
	storage, err := NewStorage(t.TempDir(), 1<<20, 1<<20, 2)
	if err != nil {
		t.Fatalf("NewStorage: %v", err)
	}
	runs := []struct {
		id   string
		path string
		body string
	}{
		{testRun, "one.txt", "one"},
		{testRun2, "two.txt", "two"},
		{testRun3, "three.txt", "three"},
	}
	for _, item := range runs {
		if err := storage.CreateRun(item.id, testSource, "Notes", "cerro", 1_700_000_000); err != nil {
			t.Fatalf("CreateRun: %v", err)
		}
		key := "eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee"
		appendString(t, storage, item.id, key, item.body, 0, int64(len(item.body)))
		if _, err := storage.Commit(item.id, []CommitEntry{{Path: item.path, Size: int64(len(item.body)), Key: key}}); err != nil {
			t.Fatalf("Commit: %v", err)
		}
		time.Sleep(2 * time.Millisecond)
	}
	summaries, err := storage.Summaries()
	if err != nil {
		t.Fatalf("Summaries: %v", err)
	}
	if len(summaries) != 2 {
		t.Fatalf("retention kept %d runs, want 2", len(summaries))
	}
	if storage.UsedBytes() != int64(len("two")+len("three")) {
		t.Fatalf("used bytes = %d", storage.UsedBytes())
	}
	if _, err := storage.Manifest(testRun); err == nil {
		t.Fatal("oldest run should have been pruned")
	}
	if _, err := storage.Verify(testRun3); err != nil {
		t.Fatalf("newest run verify: %v", err)
	}
}

func TestLatestStateRecoversFromMissingStateFile(t *testing.T) {
	root := t.TempDir()
	storage, err := NewStorage(root, 1<<20, 1<<20, 10)
	if err != nil {
		t.Fatalf("NewStorage: %v", err)
	}
	if err := storage.CreateRun(testRun, testSource, "State", "cerro", 1_700_000_000); err != nil {
		t.Fatalf("CreateRun: %v", err)
	}
	key := "88888888888888888888888888888888"
	appendString(t, storage, testRun, key, "state", 0, 5)
	if _, err := storage.Commit(testRun, []CommitEntry{{Path: "state.txt", Size: 5, Key: key}}); err != nil {
		t.Fatalf("Commit: %v", err)
	}
	if err := os.Remove(filepath.Join(root, "state.json")); err != nil {
		t.Fatalf("remove state: %v", err)
	}
	reopened, err := NewStorage(root, 1<<20, 1<<20, 10)
	if err != nil {
		t.Fatalf("reopen: %v", err)
	}
	manifest, err := reopened.Latest(testSource)
	if err != nil || manifest.RunID != testRun {
		t.Fatalf("recovered latest = %+v, %v", manifest, err)
	}
}

func TestEmptyFileRoundTrip(t *testing.T) {
	storage := newTestStorage(t, 1<<20)
	if err := storage.CreateRun(testRun, testSource, "Empty", "cerro", 1_700_000_000); err != nil {
		t.Fatalf("CreateRun: %v", err)
	}
	key := "99999999999999999999999999999999"
	if got := appendString(t, storage, testRun, key, "", 0, 0); got != 0 {
		t.Fatalf("empty chunk received %d", got)
	}
	manifest, err := storage.Commit(testRun, []CommitEntry{{Path: "empty.bin", Size: 0, Mtime: 0, Key: key}})
	if err != nil {
		t.Fatalf("Commit: %v", err)
	}
	if manifest.Files[0].SHA256 != "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855" {
		t.Fatalf("empty digest = %s", manifest.Files[0].SHA256)
	}
	dest := t.TempDir()
	if _, _, err := storage.Restore(testRun, dest, false); err != nil {
		t.Fatalf("Restore: %v", err)
	}
	info, err := os.Stat(filepath.Join(dest, "empty.bin"))
	if err != nil || info.Size() != 0 {
		t.Fatalf("empty restore = %v, %v", info, err)
	}
}

func TestCommitIsIdempotentAndAbortRejectsCommittedRun(t *testing.T) {
	storage := newTestStorage(t, 1<<20)
	if err := storage.CreateRun(testRun, testSource, "Download", "cerro", 1_700_000_000); err != nil {
		t.Fatalf("CreateRun: %v", err)
	}
	key := "ffffffffffffffffffffffffffffffff"
	appendString(t, storage, testRun, key, "data", 0, 4)
	entries := []CommitEntry{{Path: "f.bin", Size: 4, Key: key}}
	first, err := storage.Commit(testRun, entries)
	if err != nil {
		t.Fatalf("Commit: %v", err)
	}
	second, err := storage.Commit(testRun, entries)
	if err != nil || second.Committed != first.Committed {
		t.Fatalf("idempotent commit = %+v, %v", second, err)
	}
	if err := storage.AbortRun(testRun); err == nil {
		t.Fatal("aborting a committed run must fail")
	}
}
