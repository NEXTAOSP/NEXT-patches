// SPDX-License-Identifier: Apache-2.0
package main

import (
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"os"
	"path"
	"path/filepath"
	"regexp"
	"sort"
	"strings"
	"sync"
	"time"
)

const (
	protocolVersion = 1
	maxPathBytes    = 4096
	maxFilesPerRun  = 200_000
)

var (
	runIDPattern  = regexp.MustCompile(`^[0-9a-f]{32}$`)
	fileKeyPatt   = regexp.MustCompile(`^[0-9a-f]{32}$`)
	sourcePattern = regexp.MustCompile(`^[0-9a-f]{16,64}$`)
	sha256Pattern = regexp.MustCompile(`^[0-9a-f]{64}$`)
)

// APIError is a protocol error that the HTTP layer renders as JSON.
type APIError struct {
	Status      int
	Code        string
	Message     string
	Paths       []string
	Received    int64
	HasReceived bool
}

func (e *APIError) Error() string { return e.Code + ": " + e.Message }

func apiError(status int, code, message string) *APIError {
	return &APIError{Status: status, Code: code, Message: message}
}

// FileEntry is one file in a committed snapshot.
type FileEntry struct {
	Path   string `json:"path"`
	Size   int64  `json:"size"`
	Mtime  int64  `json:"mtime"`
	SHA256 string `json:"sha256"`
}

// Manifest describes one committed run.
type Manifest struct {
	Version   int         `json:"version"`
	RunID     string      `json:"run_id"`
	Source    string      `json:"source"`
	Label     string      `json:"label"`
	Device    string      `json:"device"`
	Started   int64       `json:"started"`
	Committed int64       `json:"committed"`
	Files     []FileEntry `json:"files"`
}

// CommitEntry is one file supplied by the client at commit time. A file is
// either staged under Key in this run, or already present in the vault and
// referenced by SHA256.
type CommitEntry struct {
	Path   string `json:"path"`
	Size   int64  `json:"size"`
	Mtime  int64  `json:"mtime"`
	Key    string `json:"key,omitempty"`
	SHA256 string `json:"sha256,omitempty"`
}

type runMeta struct {
	RunID   string `json:"run_id"`
	Source  string `json:"source"`
	Label   string `json:"label"`
	Device  string `json:"device"`
	Started int64  `json:"started"`
}

type sourceState struct {
	Latest string `json:"latest"`
	Label  string `json:"label,omitempty"`
}

type vaultState struct {
	Version int                    `json:"version"`
	Sources map[string]sourceState `json:"sources"`
}

// Storage owns the on-disk vault. All payloads are opaque file bytes; the
// Android client is responsible for deciding what should be snapshotted.
type Storage struct {
	root      string
	blobs     string
	snapshots string
	runs      string

	maxFile int64
	quota   int64
	keep    int

	mu     sync.Mutex
	used   int64
	state  vaultState
	locks  sync.Map // run ID -> *sync.Mutex
	logger func(string, ...any)
}

func NewStorage(root string, quota, maxFile int64, keep int) (*Storage, error) {
	if quota <= 0 || maxFile <= 0 {
		return nil, errors.New("quota and maximum file size must be positive")
	}
	if keep < 1 {
		return nil, errors.New("keep-runs must be at least 1")
	}
	abs, err := filepath.Abs(root)
	if err != nil {
		return nil, err
	}
	s := &Storage{
		root:      abs,
		blobs:     filepath.Join(abs, "blobs"),
		snapshots: filepath.Join(abs, "snapshots"),
		runs:      filepath.Join(abs, "runs"),
		maxFile:   maxFile,
		quota:     quota,
		keep:      keep,
		state:     vaultState{Version: 1, Sources: map[string]sourceState{}},
		logger:    func(string, ...any) {},
	}
	for _, dir := range []string{s.blobs, s.snapshots, s.runs} {
		if err := os.MkdirAll(dir, 0o700); err != nil {
			return nil, err
		}
	}
	if data, err := os.ReadFile(filepath.Join(abs, "state.json")); err == nil {
		if err := json.Unmarshal(data, &s.state); err != nil {
			// A partial state file must not hide published snapshots; the
			// rebuild below derives the latest run from the manifests.
			s.state = vaultState{Version: 1, Sources: map[string]sourceState{}}
		}
		if s.state.Sources == nil {
			s.state.Sources = map[string]sourceState{}
		}
	} else if !os.IsNotExist(err) {
		return nil, err
	}
	used, err := s.scanUsed()
	if err != nil {
		return nil, err
	}
	s.used = used
	if err := s.rebuildMissingState(); err != nil {
		return nil, err
	}
	return s, nil
}

func (s *Storage) Root() string { return s.root }

func (s *Storage) UsedBytes() int64 {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.used
}

func (s *Storage) MaxFileBytes() int64 { return s.maxFile }

func (s *Storage) QuotaBytes() int64 { return s.quota }

func (s *Storage) scanUsed() (int64, error) {
	entries, err := os.ReadDir(s.blobs)
	if err != nil {
		return 0, err
	}
	var total int64
	for _, entry := range entries {
		if entry.IsDir() || !sha256Pattern.MatchString(entry.Name()) {
			continue
		}
		info, err := entry.Info()
		if err != nil {
			return 0, err
		}
		total += info.Size()
	}
	return total, nil
}

func (s *Storage) runLock(run string) *sync.Mutex {
	value, _ := s.locks.LoadOrStore(run, &sync.Mutex{})
	return value.(*sync.Mutex)
}

func (s *Storage) runDir(run string) string    { return filepath.Join(s.runs, run) }
func (s *Storage) stagedDir(run string) string { return filepath.Join(s.runs, run, "files") }
func (s *Storage) stagedPath(run, key string) string {
	return filepath.Join(s.stagedDir(run), key)
}
func (s *Storage) blobPath(digest string) string {
	return filepath.Join(s.blobs, digest)
}
func (s *Storage) manifestPath(run string) string {
	return filepath.Join(s.snapshots, run, "manifest.json")
}

func (s *Storage) CreateRun(run, source, label, device string, started int64) error {
	if !runIDPattern.MatchString(run) {
		return apiError(400, "bad_request", "run id must be 32 lowercase hex characters")
	}
	if !sourcePattern.MatchString(source) {
		return apiError(400, "bad_request", "source must be 16-64 lowercase hex characters")
	}
	label, err := cleanLabel("label", label)
	if err != nil {
		return err
	}
	device, err = cleanLabel("device", device)
	if err != nil {
		return err
	}
	if started <= 0 || started > 4_102_444_800 { // 2100-01-01
		return apiError(400, "bad_request", "started timestamp is invalid")
	}

	meta := runMeta{RunID: run, Source: source, Label: label, Device: device, Started: started}
	if _, err := os.Stat(s.manifestPath(run)); err == nil {
		return apiError(409, "run_committed", "this run has already been published; start a new run")
	} else if !os.IsNotExist(err) {
		return err
	}
	metaPath := filepath.Join(s.runDir(run), "meta.json")
	if data, err := os.ReadFile(metaPath); err == nil {
		var existing runMeta
		if json.Unmarshal(data, &existing) != nil || existing.Source != source {
			return apiError(409, "run_conflict", "run id is already in use for another source")
		}
		return nil
	} else if !os.IsNotExist(err) {
		return err
	}
	if err := os.MkdirAll(s.stagedDir(run), 0o700); err != nil {
		return err
	}
	data, err := json.MarshalIndent(meta, "", "  ")
	if err != nil {
		return err
	}
	return writeFileAtomic(metaPath, data, 0o600)
}

func (s *Storage) StagedSize(run, key string) (int64, bool, error) {
	if !runIDPattern.MatchString(run) || !fileKeyPatt.MatchString(key) {
		return 0, false, apiError(400, "bad_request", "run id or file key is malformed")
	}
	if err := s.activeRunError(run); err != nil {
		return 0, false, err
	}
	info, err := os.Stat(s.stagedPath(run, key))
	if os.IsNotExist(err) {
		return 0, false, nil
	}
	if err != nil {
		return 0, false, err
	}
	return info.Size(), true, nil
}

// AppendChunk appends a body to a staged file. offset must equal the number
// of bytes already staged unless this is a retry of an already accepted
// chunk, in which case the client receives the current size and resumes.
func (s *Storage) AppendChunk(run, key string, offset, total int64, body io.Reader) (int64, error) {
	if !runIDPattern.MatchString(run) || !fileKeyPatt.MatchString(key) {
		return 0, apiError(400, "bad_request", "run id or file key is malformed")
	}
	if offset < 0 || total < 0 || total > s.maxFile || offset > total {
		return 0, apiError(400, "bad_request", "invalid chunk offset or total size")
	}
	lock := s.runLock(run)
	lock.Lock()
	defer lock.Unlock()
	if err := s.activeRunError(run); err != nil {
		return 0, err
	}
	s.mu.Lock()
	used := s.used
	s.mu.Unlock()
	if used+total > s.quota {
		return 0, &APIError{
			Status:  507,
			Code:    "quota_exceeded",
			Message: fmt.Sprintf("vault quota exceeded: %d bytes used, the file needs up to %d more bytes, %d byte quota", used, total, s.quota),
		}
	}

	file, err := os.OpenFile(s.stagedPath(run, key), os.O_CREATE|os.O_WRONLY, 0o600)
	if err != nil {
		return 0, err
	}
	info, err := file.Stat()
	if err != nil {
		file.Close()
		return 0, err
	}
	if info.Size() != offset {
		file.Close()
		return info.Size(), &APIError{
			Status:      409,
			Code:        "offset_mismatch",
			Message:     "staged file size differs from the requested offset; resume from received",
			Received:    info.Size(),
			HasReceived: true,
		}
	}
	if offset == total {
		if err := file.Close(); err != nil {
			return 0, err
		}
		return offset, nil
	}
	if _, err := file.Seek(offset, io.SeekStart); err != nil {
		file.Close()
		return 0, err
	}
	written, copyErr := io.Copy(file, io.LimitReader(body, total-offset))
	if copyErr != nil {
		file.Close()
		return offset + written, copyErr
	}
	if written == 0 {
		file.Close()
		return offset, apiError(400, "bad_request", "empty chunk before the declared file size")
	}
	if err := file.Close(); err != nil {
		return offset + written, err
	}
	return offset + written, nil
}

func (s *Storage) activeRunError(run string) error {
	if _, err := os.Stat(s.manifestPath(run)); err == nil {
		return apiError(409, "run_committed", "this run has already been published")
	} else if !os.IsNotExist(err) {
		return err
	}
	if _, err := os.Stat(filepath.Join(s.runDir(run), "meta.json")); os.IsNotExist(err) {
		return apiError(404, "not_found", "run was not created")
	} else if err != nil {
		return err
	}
	return nil
}

func (s *Storage) DeleteStaged(run, key string) error {
	if !runIDPattern.MatchString(run) || !fileKeyPatt.MatchString(key) {
		return apiError(400, "bad_request", "run id or file key is malformed")
	}
	lock := s.runLock(run)
	lock.Lock()
	defer lock.Unlock()
	if err := s.activeRunError(run); err != nil {
		return err
	}
	err := os.Remove(s.stagedPath(run, key))
	if err != nil && !os.IsNotExist(err) {
		return err
	}
	return nil
}

// AbortRun removes an uncommitted run and its staged files.
func (s *Storage) AbortRun(run string) error {
	if !runIDPattern.MatchString(run) {
		return apiError(400, "bad_request", "run id is malformed")
	}
	lock := s.runLock(run)
	lock.Lock()
	defer lock.Unlock()
	if _, err := os.Stat(s.manifestPath(run)); err == nil {
		return apiError(409, "run_committed", "committed runs cannot be aborted")
	}
	if err := os.RemoveAll(s.runDir(run)); err != nil {
		return err
	}
	s.locks.Delete(run)
	return nil
}

// Commit verifies every staged file, stores it in the content-addressed blob
// store and atomically publishes the snapshot. A repeated commit returns the
// already published manifest, which makes lost responses safe to retry.
func (s *Storage) Commit(run string, entries []CommitEntry) (*Manifest, error) {
	if !runIDPattern.MatchString(run) {
		return nil, apiError(400, "bad_request", "run id is malformed")
	}
	lock := s.runLock(run)
	lock.Lock()
	defer lock.Unlock()

	s.mu.Lock()
	defer s.mu.Unlock()

	if manifest, err := readManifest(s.manifestPath(run)); err == nil {
		if err := s.ensureStateLocked(manifest); err != nil {
			return nil, err
		}
		return manifest, nil
	} else if !os.IsNotExist(err) {
		return nil, err
	}
	data, err := os.ReadFile(filepath.Join(s.runDir(run), "meta.json"))
	if os.IsNotExist(err) {
		return nil, apiError(404, "not_found", "run was not created")
	}
	if err != nil {
		return nil, err
	}
	var meta runMeta
	if err := json.Unmarshal(data, &meta); err != nil {
		return nil, err
	}
	if len(entries) > maxFilesPerRun {
		return nil, apiError(400, "too_many_files", fmt.Sprintf("a snapshot may contain at most %d files", maxFilesPerRun))
	}

	manifest := &Manifest{
		Version:   protocolVersion,
		RunID:     run,
		Source:    meta.Source,
		Label:     meta.Label,
		Device:    meta.Device,
		Started:   meta.Started,
		Committed: time.Now().UnixMilli(),
		Files:     make([]FileEntry, 0, len(entries)),
	}
	seenPaths := make(map[string]struct{}, len(entries))
	seenKeys := make(map[string]struct{}, len(entries))
	missingBlobs := make([]string, 0)
	plannedBlobs := make(map[string]int64)
	type stagedFile struct {
		key      string
		digest   string
		size     int64
		reusable bool
	}
	staged := make([]stagedFile, 0, len(entries))
	var newBytes int64

	for _, raw := range entries {
		rel, err := normalizePath(raw.Path)
		if err != nil {
			return nil, err
		}
		if _, exists := seenPaths[rel]; exists {
			return nil, apiError(400, "duplicate_path", "the same path appears more than once: "+rel)
		}
		seenPaths[rel] = struct{}{}
		if raw.Size < 0 || raw.Size > s.maxFile {
			return nil, apiError(400, "file_too_large", "file size is outside the allowed range: "+rel)
		}
		if raw.Mtime < 0 || raw.Mtime > 4_102_444_800_000 {
			return nil, apiError(400, "bad_request", "file modification time is invalid: "+rel)
		}
		entry := FileEntry{Path: rel, Size: raw.Size, Mtime: raw.Mtime}

		switch {
		case raw.SHA256 != "":
			digest := strings.ToLower(raw.SHA256)
			if !sha256Pattern.MatchString(digest) {
				return nil, apiError(400, "bad_request", "sha256 is malformed: "+rel)
			}
			info, err := os.Stat(s.blobPath(digest))
			if os.IsNotExist(err) {
				missingBlobs = append(missingBlobs, rel)
				continue
			}
			if err != nil {
				return nil, err
			}
			if info.Size() != raw.Size {
				return nil, &APIError{Status: 409, Code: "size_mismatch", Message: "vault object size does not match the manifest: " + rel, Paths: []string{rel}}
			}
			entry.SHA256 = digest
			manifest.Files = append(manifest.Files, entry)
		case raw.Key != "":
			key := strings.ToLower(raw.Key)
			if !fileKeyPatt.MatchString(key) {
				return nil, apiError(400, "bad_request", "file key is malformed: "+rel)
			}
			if _, exists := seenKeys[key]; exists {
				return nil, apiError(400, "duplicate_key", "the same file key appears more than once: "+rel)
			}
			seenKeys[key] = struct{}{}
			stagedPath := s.stagedPath(run, key)
			info, err := os.Stat(stagedPath)
			if os.IsNotExist(err) {
				return nil, apiError(409, "missing_staged", "staged file is missing: "+rel)
			}
			if err != nil {
				return nil, err
			}
			if info.Size() != raw.Size {
				return nil, &APIError{Status: 409, Code: "size_mismatch", Message: "staged file size does not match the manifest: " + rel, Paths: []string{rel}}
			}
			digest, err := hashFile(stagedPath)
			if err != nil {
				return nil, err
			}
			entry.SHA256 = digest
			manifest.Files = append(manifest.Files, entry)
			reusable := false
			if blobInfo, err := os.Stat(s.blobPath(digest)); err == nil {
				if blobInfo.Size() != raw.Size {
					return nil, &APIError{Status: 409, Code: "size_mismatch", Message: "existing vault object has a different size: " + rel, Paths: []string{rel}}
				}
				reusable = true
			} else if !os.IsNotExist(err) {
				return nil, err
			}
			if !reusable {
				if _, planned := plannedBlobs[digest]; !planned {
					plannedBlobs[digest] = raw.Size
					newBytes += raw.Size
				}
			}
			staged = append(staged, stagedFile{key: key, digest: digest, size: raw.Size, reusable: reusable})
		default:
			return nil, apiError(400, "bad_request", "file needs either a staged key or a sha256 reference: "+rel)
		}
	}
	if len(missingBlobs) != 0 {
		return nil, &APIError{
			Status:  409,
			Code:    "missing_blobs",
			Message: "some referenced vault objects no longer exist; upload those files again",
			Paths:   missingBlobs,
		}
	}
	if s.used+newBytes > s.quota {
		return nil, &APIError{
			Status:  507,
			Code:    "quota_exceeded",
			Message: fmt.Sprintf("vault quota exceeded: %d bytes used, %d bytes required, %d byte quota", s.used, newBytes, s.quota),
		}
	}

	for _, file := range staged {
		if file.reusable {
			if err := os.Remove(s.stagedPath(run, file.key)); err != nil && !os.IsNotExist(err) {
				return nil, err
			}
			continue
		}
		if _, err := os.Stat(s.blobPath(file.digest)); err == nil {
			if err := os.Remove(s.stagedPath(run, file.key)); err != nil && !os.IsNotExist(err) {
				return nil, err
			}
			continue
		}
		if err := syncFile(s.stagedPath(run, file.key)); err != nil {
			return nil, err
		}
		if err := os.Rename(s.stagedPath(run, file.key), s.blobPath(file.digest)); err != nil {
			return nil, err
		}
	}
	if err := syncDir(s.blobs); err != nil {
		return nil, err
	}
	s.used += newBytes

	sort.Slice(manifest.Files, func(i, j int) bool { return manifest.Files[i].Path < manifest.Files[j].Path })
	payload, err := json.MarshalIndent(manifest, "", "  ")
	if err != nil {
		return nil, err
	}
	if err := writeFileAtomic(s.manifestPath(run), payload, 0o600); err != nil {
		return nil, err
	}
	if err := os.RemoveAll(s.runDir(run)); err != nil {
		s.logger("warning: cannot remove committed run staging: %v", err)
	}
	if err := s.ensureStateLocked(manifest); err != nil {
		return nil, err
	}
	if err := s.pruneLocked(); err != nil {
		s.logger("warning: prune failed: %v", err)
	}
	return manifest, nil
}

func (s *Storage) Manifest(run string) (*Manifest, error) {
	if !runIDPattern.MatchString(run) {
		return nil, apiError(400, "bad_request", "run id is malformed")
	}
	manifest, err := readManifest(s.manifestPath(run))
	if os.IsNotExist(err) {
		return nil, apiError(404, "not_found", "snapshot does not exist")
	}
	return manifest, err
}

func (s *Storage) Latest(source string) (*Manifest, error) {
	if !sourcePattern.MatchString(source) {
		return nil, apiError(400, "bad_request", "source is malformed")
	}
	s.mu.Lock()
	latest := s.state.Sources[source].Latest
	s.mu.Unlock()
	if latest == "" {
		return nil, apiError(404, "not_found", "source has no committed snapshot")
	}
	return s.Manifest(latest)
}

// RunSummary is returned by the list API and the CLI.
type RunSummary struct {
	RunID     string `json:"run_id"`
	Source    string `json:"source"`
	Label     string `json:"label"`
	Device    string `json:"device"`
	Committed int64  `json:"committed"`
	Files     int    `json:"files"`
	Bytes     int64  `json:"bytes"`
	Latest    bool   `json:"latest"`
}

func (s *Storage) Summaries() ([]RunSummary, error) {
	entries, err := os.ReadDir(s.snapshots)
	if err != nil {
		return nil, err
	}
	s.mu.Lock()
	latest := make(map[string]string, len(s.state.Sources))
	for source, state := range s.state.Sources {
		latest[source] = state.Latest
	}
	s.mu.Unlock()
	out := make([]RunSummary, 0, len(entries))
	for _, entry := range entries {
		if !entry.IsDir() || !runIDPattern.MatchString(entry.Name()) {
			continue
		}
		manifest, err := readManifest(s.manifestPath(entry.Name()))
		if err != nil {
			continue
		}
		var bytes int64
		for _, file := range manifest.Files {
			bytes += file.Size
		}
		out = append(out, RunSummary{
			RunID:     manifest.RunID,
			Source:    manifest.Source,
			Label:     manifest.Label,
			Device:    manifest.Device,
			Committed: manifest.Committed,
			Files:     len(manifest.Files),
			Bytes:     bytes,
			Latest:    latest[manifest.Source] == manifest.RunID,
		})
	}
	sort.Slice(out, func(i, j int) bool { return out[i].Committed > out[j].Committed })
	return out, nil
}

// Restore copies a snapshot to dest. Existing files are skipped unless force
// is true. Every blob is verified against its digest while being copied.
func (s *Storage) Restore(run, dest string, force bool) (restored, skipped int, err error) {
	manifest, err := s.Manifest(run)
	if err != nil {
		return 0, 0, err
	}
	destAbs, err := filepath.Abs(dest)
	if err != nil {
		return 0, 0, err
	}
	if err := os.MkdirAll(destAbs, 0o755); err != nil {
		return 0, 0, err
	}
	for _, file := range manifest.Files {
		target, err := safeJoin(destAbs, file.Path)
		if err != nil {
			return restored, skipped, err
		}
		if err := os.MkdirAll(filepath.Dir(target), 0o755); err != nil {
			return restored, skipped, err
		}
		if info, err := os.Stat(target); err == nil {
			if info.Size() == file.Size {
				skipped++
				continue
			}
			if !force {
				return restored, skipped, fmt.Errorf("%s already exists with a different size; pass --force to replace it", target)
			}
		} else if !os.IsNotExist(err) {
			return restored, skipped, err
		}
		if err := copyVerified(s.blobPath(file.SHA256), target, file.SHA256, file.Size); err != nil {
			return restored, skipped, err
		}
		mtime := time.UnixMilli(file.Mtime)
		if file.Mtime > 0 {
			_ = os.Chtimes(target, mtime, mtime)
		}
		restored++
	}
	return restored, skipped, nil
}

func (s *Storage) Verify(run string) (verified int, err error) {
	manifest, err := s.Manifest(run)
	if err != nil {
		return 0, err
	}
	for _, file := range manifest.Files {
		digest, size, err := hashFileSize(s.blobPath(file.SHA256))
		if err != nil {
			return verified, fmt.Errorf("%s: %w", file.Path, err)
		}
		if digest != file.SHA256 || size != file.Size {
			return verified, fmt.Errorf("%s: vault object does not match the manifest", file.Path)
		}
		verified++
	}
	return verified, nil
}

func (s *Storage) Prune() error {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.pruneLocked()
}

// pruneLocked keeps the newest keep runs per source and removes unreferenced
// blobs. It must be called with s.mu held.
func (s *Storage) pruneLocked() error {
	entries, err := os.ReadDir(s.snapshots)
	if err != nil {
		return err
	}
	type recorded struct {
		run      string
		manifest *Manifest
	}
	bySource := make(map[string][]recorded)
	for _, entry := range entries {
		if !entry.IsDir() || !runIDPattern.MatchString(entry.Name()) {
			continue
		}
		manifest, err := readManifest(s.manifestPath(entry.Name()))
		if err != nil {
			s.logger("warning: ignoring unreadable manifest %s: %v", entry.Name(), err)
			continue
		}
		bySource[manifest.Source] = append(bySource[manifest.Source], recorded{entry.Name(), manifest})
	}
	removed := make(map[string]bool)
	for source, runs := range bySource {
		sort.Slice(runs, func(i, j int) bool { return runs[i].manifest.Committed > runs[j].manifest.Committed })
		keep := s.keep
		if len(runs) < keep {
			keep = len(runs)
		}
		for _, run := range runs[keep:] {
			if err := os.RemoveAll(filepath.Join(s.snapshots, run.run)); err != nil {
				return err
			}
			removed[run.run] = true
			if s.state.Sources[source].Latest == run.run {
				// Keep the latest pointer on the newest surviving run.
				s.state.Sources[source] = sourceState{Latest: runs[0].run, Label: s.state.Sources[source].Label}
			}
		}
	}
	referenced := make(map[string]struct{})
	for source, runs := range bySource {
		keep := s.keep
		if len(runs) < keep {
			keep = len(runs)
		}
		for _, run := range runs[:keep] {
			for _, file := range run.manifest.Files {
				referenced[file.SHA256] = struct{}{}
			}
		}
		_ = source
	}
	blobs, err := os.ReadDir(s.blobs)
	if err != nil {
		return err
	}
	var used int64
	for _, entry := range blobs {
		name := entry.Name()
		if entry.IsDir() || !sha256Pattern.MatchString(name) {
			continue
		}
		if _, ok := referenced[name]; !ok {
			if err := os.Remove(filepath.Join(s.blobs, name)); err != nil {
				return err
			}
			continue
		}
		info, err := entry.Info()
		if err != nil {
			return err
		}
		used += info.Size()
	}
	s.used = used
	if err := s.writeStateLocked(); err != nil {
		return err
	}
	_ = removed
	return nil
}

// rebuildMissingState repairs state.json after a crash or a manual deletion by
// deriving the latest run per source from the published manifests.
func (s *Storage) rebuildMissingState() error {
	entries, err := os.ReadDir(s.snapshots)
	if err != nil {
		return err
	}
	changed := false
	s.mu.Lock()
	defer s.mu.Unlock()
	for _, entry := range entries {
		if !entry.IsDir() || !runIDPattern.MatchString(entry.Name()) {
			continue
		}
		manifest, err := readManifest(s.manifestPath(entry.Name()))
		if err != nil {
			continue
		}
		current := s.state.Sources[manifest.Source]
		if current.Latest == "" {
			s.state.Sources[manifest.Source] = sourceState{Latest: manifest.RunID, Label: manifest.Label}
			changed = true
			continue
		}
		if existing, err := readManifest(s.manifestPath(current.Latest)); err != nil ||
			existing.Committed < manifest.Committed {
			s.state.Sources[manifest.Source] = sourceState{Latest: manifest.RunID, Label: manifest.Label}
			changed = true
		}
	}
	if changed {
		return s.writeStateLocked()
	}
	return nil
}

// ensureStateLocked records the newest published run for a source. It is
// also called when a retried commit finds an already published manifest, so a
// crash between publishing and updating state.json is repaired.
func (s *Storage) ensureStateLocked(manifest *Manifest) error {
	current := s.state.Sources[manifest.Source]
	if current.Latest == manifest.RunID {
		return nil
	}
	if current.Latest != "" {
		if existing, err := readManifest(s.manifestPath(current.Latest)); err == nil &&
			existing.Committed >= manifest.Committed {
			return nil
		}
	}
	s.state.Sources[manifest.Source] = sourceState{Latest: manifest.RunID, Label: manifest.Label}
	return s.writeStateLocked()
}

func (s *Storage) writeStateLocked() error {
	if s.state.Sources == nil {
		s.state.Sources = map[string]sourceState{}
	}
	s.state.Version = 1
	data, err := json.MarshalIndent(s.state, "", "  ")
	if err != nil {
		return err
	}
	return writeFileAtomic(filepath.Join(s.root, "state.json"), data, 0o600)
}

func readManifest(file string) (*Manifest, error) {
	data, err := os.ReadFile(file)
	if err != nil {
		return nil, err
	}
	var manifest Manifest
	if err := json.Unmarshal(data, &manifest); err != nil {
		return nil, err
	}
	if manifest.Version != protocolVersion || !runIDPattern.MatchString(manifest.RunID) {
		return nil, errors.New("unsupported manifest format")
	}
	for _, file := range manifest.Files {
		if _, err := normalizePath(file.Path); err != nil {
			return nil, errors.New("manifest contains an invalid path")
		}
		if !sha256Pattern.MatchString(file.SHA256) || file.Size < 0 {
			return nil, errors.New("manifest contains an invalid file entry")
		}
	}
	return &manifest, nil
}

func normalizePath(raw string) (string, error) {
	if raw == "" || len(raw) > maxPathBytes {
		return "", apiError(400, "bad_path", "path is empty or too long")
	}
	if strings.ContainsRune(raw, 0) {
		return "", apiError(400, "bad_path", "path contains a NUL byte")
	}
	if strings.Contains(raw, `\`) {
		return "", apiError(400, "bad_path", `backslashes are not supported in backup paths`)
	}
	for _, r := range raw {
		if r < 0x20 || r == 0x7f {
			return "", apiError(400, "bad_path", "path contains a control character")
		}
	}
	if strings.HasPrefix(raw, "/") {
		return "", apiError(400, "bad_path", "path must be relative")
	}
	clean := path.Clean(raw)
	if clean != raw || clean == "." || clean == ".." || strings.HasPrefix(clean, "../") {
		return "", apiError(400, "bad_path", "path is not normalized")
	}
	for _, segment := range strings.Split(clean, "/") {
		if segment == "" || segment == "." || segment == ".." {
			return "", apiError(400, "bad_path", "path contains an invalid segment")
		}
	}
	return clean, nil
}

func cleanLabel(kind, value string) (string, error) {
	value = strings.TrimSpace(value)
	if len(value) > 200 {
		return "", apiError(400, "bad_request", kind+" is too long")
	}
	for _, r := range value {
		if r < 0x20 || r == 0x7f {
			return "", apiError(400, "bad_request", kind+" contains a control character")
		}
	}
	return value, nil
}

func safeJoin(base, rel string) (string, error) {
	clean, err := normalizePath(rel)
	if err != nil {
		return "", err
	}
	target := filepath.Join(base, filepath.FromSlash(clean))
	baseWithSep := base + string(os.PathSeparator)
	if target != base && !strings.HasPrefix(target, baseWithSep) {
		return "", apiError(400, "bad_path", "path escapes the restore directory")
	}
	return target, nil
}

func hashFile(file string) (string, error) {
	digest, _, err := hashFileSize(file)
	return digest, err
}

func hashFileSize(file string) (string, int64, error) {
	f, err := os.Open(file)
	if err != nil {
		return "", 0, err
	}
	defer f.Close()
	h := sha256.New()
	size, err := io.Copy(h, f)
	if err != nil {
		return "", 0, err
	}
	return hex.EncodeToString(h.Sum(nil)), size, nil
}

func copyVerified(source, target, digest string, expected int64) error {
	in, err := os.Open(source)
	if err != nil {
		return err
	}
	defer in.Close()
	dir := filepath.Dir(target)
	tmp, err := os.CreateTemp(dir, ".restore-*")
	if err != nil {
		return err
	}
	tmpName := tmp.Name()
	defer func() {
		tmp.Close()
		_ = os.Remove(tmpName)
	}()
	h := sha256.New()
	written, err := io.Copy(io.MultiWriter(tmp, h), in)
	if err != nil {
		return err
	}
	if written != expected {
		return fmt.Errorf("vault object size changed while restoring %s", target)
	}
	if actual := hex.EncodeToString(h.Sum(nil)); actual != digest {
		return fmt.Errorf("vault object hash changed while restoring %s", target)
	}
	if err := tmp.Sync(); err != nil {
		return err
	}
	if err := tmp.Close(); err != nil {
		return err
	}
	if err := os.Rename(tmpName, target); err != nil {
		return err
	}
	return syncDir(dir)
}

func writeFileAtomic(file string, data []byte, mode os.FileMode) error {
	dir := filepath.Dir(file)
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return err
	}
	tmp, err := os.CreateTemp(dir, ".tmp-*")
	if err != nil {
		return err
	}
	name := tmp.Name()
	defer func() {
		tmp.Close()
		_ = os.Remove(name)
	}()
	if err := tmp.Chmod(mode); err != nil {
		return err
	}
	if _, err := tmp.Write(data); err != nil {
		return err
	}
	if err := tmp.Sync(); err != nil {
		return err
	}
	if err := tmp.Close(); err != nil {
		return err
	}
	if err := os.Rename(name, file); err != nil {
		return err
	}
	return syncDir(dir)
}

func syncDir(dir string) error {
	if filepath.Separator == '\\' {
		return nil
	}
	f, err := os.Open(dir)
	if err != nil {
		return err
	}
	defer f.Close()
	return f.Sync()
}

func syncFile(file string) error {
	f, err := os.Open(file)
	if err != nil {
		return err
	}
	defer f.Close()
	return f.Sync()
}
