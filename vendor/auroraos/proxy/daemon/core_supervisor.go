// SPDX-License-Identifier: Apache-2.0
package main

import (
	"bytes"
	"context"
	"crypto/rand"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"sync"
	"syscall"
	"time"
)

const (
	defaultCoreUID    = 3004 // AID_NET_RAW on Android; dedicated non-app UID
	defaultCoreGID    = 3004 // AID_NET_RAW so daemon (in net_raw group) and core share 0770/0660 access without CAP_DAC_OVERRIDE
	defaultGeoSeedDir = "/system_ext/etc/aurora_proxy/geo"
	maxCompileOutput  = 8 * 1024 * 1024
	androidSSLCertDir = "/apex/com.android.conscrypt/cacerts:/system/etc/security/cacerts"
	capNetBindService = 10
	capNetAdmin       = 12
	// Setting this makes the core shut down on stdin EOF instead of requiring a signal,
	// which this daemon cannot deliver (no CAP_KILL against the core's dedicated UID).
	coreExitOnStdinEOFEnv = "AURORA_PROXY_CORE_EXIT_ON_STDIN_EOF"
	// The core echoes this per-start token in its readiness file after binding inbounds.
	coreSessionEnv = "AURORA_PROXY_CORE_SESSION"
)

type coreSupervisor struct {
	coreBin    string
	stateDir   string
	geoSeedDir string
	coreUID    int
	coreGID    int

	mu        sync.Mutex
	cmd       *exec.Cmd
	pid       int
	startedAt time.Time
	lastError string
	exitCh    chan error
	// stdinW is the parent end of the core's stdin pipe. Closing it gives the core a
	// clean EOF, which is the only termination channel that works without CAP_KILL
	// against the core's dedicated UID.
	stdinW       *os.File
	readySession string
}

func newCoreSupervisor(coreBin, stateDir string, coreUID, coreGID int) *coreSupervisor {
	if coreUID <= 0 {
		coreUID = defaultCoreUID
	}
	if coreGID <= 0 {
		coreGID = defaultCoreGID
	}
	return &coreSupervisor{
		coreBin:    coreBin,
		stateDir:   stateDir,
		geoSeedDir: defaultGeoSeedDir,
		coreUID:    coreUID,
		coreGID:    coreGID,
	}
}

func (s *coreSupervisor) coreSocketPath() string {
	return filepath.Join(s.coreHomeDir(), "core.sock")
}

func (s *coreSupervisor) compiledConfigPath() string {
	return filepath.Join(s.coreHomeDir(), "runtime-config.yaml")
}

func (s *coreSupervisor) coreHomeDir() string {
	return filepath.Join(s.stateDir, "core-home")
}

// coreReadyPath is the readiness attestation the core writes after binding its inbounds.
func (s *coreSupervisor) coreReadyPath() string {
	return filepath.Join(s.coreHomeDir(), "core-ready.json")
}

// readiness returns the path and session token that the routing health check verifies.
func (s *coreSupervisor) readiness() (string, string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.coreReadyPath(), s.readySession
}

func (s *coreSupervisor) coreEnv() []string {
	env := os.Environ()
	hasSSL := false
	for _, e := range env {
		if len(e) > 13 && e[:13] == "SSL_CERT_DIR=" {
			hasSSL = true
			break
		}
	}
	if !hasSSL {
		env = append(env, "SSL_CERT_DIR="+androidSSLCertDir)
	}
	return env
}

func (s *coreSupervisor) ensureCoreHome() error {
	home := s.coreHomeDir()
	if err := os.MkdirAll(home, 0o770); err != nil {
		return err
	}
	if os.Geteuid() == 0 && s.coreUID > 0 {
		// CAP_CHOWN allows taking ownership even on dirty-flashed devices where core-home
		// was previously 0750 net_raw:inet, then 0770 root:net_raw lets both daemon (uid 0)
		// and core (uid/gid net_raw) read/write without CAP_DAC_OVERRIDE.
		_ = os.Chown(s.stateDir, 0, s.coreGID)
		_ = os.Chmod(s.stateDir, 0o750)
		_ = os.Chown(home, 0, s.coreGID)
		_ = os.Chmod(home, 0o770)
	}
	s.seedGeoDatabases()
	return nil
}

// seedGeoDatabases copies prebuilt GeoIP/GeoSite databases from the ROM into core-home
// when missing or empty, so Mihomo never stalls trying to download them over direct
// internet before the proxy is up. Existing non-empty files (e.g. user-updated via
// /v1/core/configs/geo) are preserved.
func (s *coreSupervisor) seedGeoDatabases() {
	if s.geoSeedDir == "" {
		return
	}
	home := s.coreHomeDir()
	for _, name := range []string{"geoip.metadb", "GeoIP.dat", "GeoSite.dat"} {
		dst := filepath.Join(home, name)
		if info, err := os.Stat(dst); err == nil && info.Size() > 0 {
			continue
		}
		src := filepath.Join(s.geoSeedDir, name)
		srcFile, err := os.Open(src)
		if err != nil {
			continue
		}
		tmp, err := os.CreateTemp(home, ".aurora-geo-*.tmp")
		if err != nil {
			srcFile.Close()
			continue
		}
		tmpPath := tmp.Name()
		_, copyErr := io.Copy(tmp, srcFile)
		closeErr := tmp.Close()
		srcFile.Close()
		if copyErr != nil || closeErr != nil {
			_ = os.Remove(tmpPath)
			continue
		}
		if os.Geteuid() == 0 && s.coreUID > 0 {
			_ = os.Chown(tmpPath, s.coreUID, s.coreGID)
		}
		_ = os.Chmod(tmpPath, 0o660)
		if err := os.Rename(tmpPath, dst); err != nil {
			_ = os.Remove(tmpPath)
		}
	}
}

func (s *coreSupervisor) chownCoreHome() {
	if os.Geteuid() != 0 || s.coreUID <= 0 {
		return
	}
	home := s.coreHomeDir()
	_ = os.Chown(home, 0, s.coreGID)
	_ = os.Chmod(home, 0o770)
	if entries, err := os.ReadDir(home); err == nil {
		for _, entry := range entries {
			p := filepath.Join(home, entry.Name())
			info, err := os.Lstat(p)
			if err != nil {
				continue
			}
			_ = os.Chown(p, s.coreUID, s.coreGID)
			if info.Mode().IsRegular() {
				_ = os.Chmod(p, 0o660)
			}
		}
	}
}

func (s *coreSupervisor) CompileProfile(ctx context.Context, rawProfile []byte, subscription bool, overridesJSON []byte, validate bool) ([]byte, error) {
	ctx, cancel := context.WithTimeout(ctx, 60*time.Second)
	defer cancel()

	var ovPath string
	if len(bytes.TrimSpace(overridesJSON)) > 0 {
		tmp, err := os.CreateTemp(s.stateDir, ".aurora-ov-*.json")
		if err != nil {
			return nil, err
		}
		ovPath = tmp.Name()
		defer os.Remove(ovPath)
		if _, err := tmp.Write(overridesJSON); err != nil {
			tmp.Close()
			return nil, err
		}
		tmp.Close()
	}

	outTmp, err := os.CreateTemp(s.stateDir, ".aurora-compiled-*.yaml")
	if err != nil {
		return nil, err
	}
	outPath := outTmp.Name()
	outTmp.Close()
	defer os.Remove(outPath)

	args := []string{"compile", "--input", "-", "--output", outPath}
	if subscription {
		args = append(args, "--subscription")
	}
	if ovPath != "" {
		args = append(args, "--overrides", ovPath)
	}
	if validate {
		_ = s.ensureCoreHome()
		args = append(args, "--validate", "-d", s.coreHomeDir())
	}

	cmd := exec.CommandContext(ctx, s.coreBin, args...)
	cmd.Env = s.coreEnv()
	cmd.Stdin = bytes.NewReader(rawProfile)
	var stdout, stderr bytes.Buffer
	cmd.Stdout = &stdout
	cmd.Stderr = &stderr
	err = cmd.Run()
	s.chownCoreHome()
	if err != nil {
		if errors.Is(ctx.Err(), context.DeadlineExceeded) {
			return nil, errors.New("配置校验超时（可能缺少本地 Geo 数据库或远程规则集拉取受阻）")
		}
		msg := string(bytes.TrimSpace(stderr.Bytes()))
		if msg == "" {
			msg = string(bytes.TrimSpace(stdout.Bytes()))
		}
		if msg == "" {
			msg = err.Error()
		}
		return nil, errors.New(msg)
	}
	compiled, err := os.ReadFile(outPath)
	if err != nil {
		return nil, err
	}
	if len(compiled) == 0 || len(compiled) > maxCompileOutput {
		return nil, errors.New("compiled profile output invalid")
	}
	return compiled, nil
}

func (s *coreSupervisor) InspectProfile(ctx context.Context, rawProfile []byte, subscription bool) (json.RawMessage, error) {
	ctx, cancel := context.WithTimeout(ctx, 30*time.Second)
	defer cancel()

	args := []string{"inspect", "--input", "-"}
	if subscription {
		args = append(args, "--subscription")
	}
	cmd := exec.CommandContext(ctx, s.coreBin, args...)
	cmd.Stdin = bytes.NewReader(rawProfile)
	var stdout, stderr bytes.Buffer
	cmd.Stdout = &stdout
	cmd.Stderr = &stderr
	err := cmd.Run()
	if stdout.Len() > 0 {
		return json.RawMessage(stdout.Bytes()), nil
	}
	if err != nil {
		if errors.Is(ctx.Err(), context.DeadlineExceeded) {
			return nil, errors.New("配置校验超时（可能缺少本地 Geo 数据库或远程规则集拉取受阻）")
		}
		msg := string(bytes.TrimSpace(stderr.Bytes()))
		if msg == "" {
			msg = err.Error()
		}
		return nil, errors.New(msg)
	}
	return nil, errors.New("empty inspect response")
}

func (s *coreSupervisor) Start(ctx context.Context, compiledYAML []byte) (int, error) {
	s.mu.Lock()
	if s.cmd != nil {
		s.mu.Unlock()
		return 0, errors.New("proxy core is already running")
	}
	s.mu.Unlock()

	homeDir := s.coreHomeDir()
	if err := s.ensureCoreHome(); err != nil {
		return 0, err
	}
	cfgPath := s.compiledConfigPath()
	if err := writeFileAtomic(cfgPath, compiledYAML, 0o660); err != nil {
		return 0, err
	}
	sockPath := s.coreSocketPath()
	_ = os.Remove(sockPath)
	_ = os.Remove(s.coreReadyPath())
	session, err := randomHex(16)
	if err != nil {
		return 0, err
	}

	// Ensure core user owns core-home, GeoIP files, and compiled config.
	s.chownCoreHome()

	coreOut := &limitedWriter{buf: &bytes.Buffer{}, max: 4096}
	cmd := exec.Command(s.coreBin, "-d", homeDir, "-f", cfgPath, "-ext-ctl-unix", sockPath)
	cmd.Env = append(s.coreEnv(), coreExitOnStdinEOFEnv+"=1", coreSessionEnv+"="+session)
	cmd.Stdout = coreOut
	cmd.Stderr = coreOut
	// The core exits on stdin EOF. This avoids needing CAP_KILL to signal a process
	// running under the dedicated core UID, and also stops the core if this daemon dies.
	stdinR, stdinW, err := os.Pipe()
	if err != nil {
		return 0, err
	}
	cmd.Stdin = stdinR
	attr := &syscall.SysProcAttr{
		Pdeathsig: syscall.SIGTERM,
	}
	// When running as root on Android, spawn core under dedicated coreUID/coreGID
	// with Ambient CAP_NET_ADMIN + CAP_NET_BIND_SERVICE so IP_TRANSPARENT TPROXY binds succeed.
	if os.Geteuid() == 0 && s.coreUID > 0 {
		attr.Credential = &syscall.Credential{
			Uid:    uint32(s.coreUID),
			Gid:    uint32(s.coreGID),
			Groups: []uint32{uint32(s.coreGID), 3003, 3004},
		}
		attr.AmbientCaps = []uintptr{capNetAdmin, capNetBindService}
	}
	cmd.SysProcAttr = attr

	if err := cmd.Start(); err != nil {
		_ = stdinR.Close()
		_ = stdinW.Close()
		return 0, fmt.Errorf("failed to start proxy core: %w", err)
	}
	_ = stdinR.Close()

	exitCh := make(chan error, 1)
	go func() {
		err := cmd.Wait()
		errMsg := ""
		if err != nil {
			detail := strings.TrimSpace(coreOut.String())
			if detail != "" {
				errMsg = fmt.Sprintf("%v: %s", err, detail)
			} else {
				errMsg = err.Error()
			}
		}
		s.mu.Lock()
		if s.cmd == cmd {
			s.cmd = nil
			s.pid = 0
			if s.stdinW != nil {
				_ = s.stdinW.Close()
				s.stdinW = nil
			}
			if errMsg != "" {
				s.lastError = errMsg
			}
		}
		s.mu.Unlock()
		if errMsg != "" {
			exitCh <- errors.New(errMsg)
		} else {
			exitCh <- err
		}
		close(exitCh)
	}()

	s.mu.Lock()
	s.cmd = cmd
	s.pid = cmd.Process.Pid
	s.startedAt = time.Now()
	s.lastError = ""
	s.exitCh = exitCh
	s.stdinW = stdinW
	s.readySession = session
	s.mu.Unlock()

	// Wait until core UDS controller socket is ready (up to 8s).
	deadline := time.Now().Add(8 * time.Second)
	for time.Now().Before(deadline) {
		select {
		case err := <-exitCh:
			return 0, fmt.Errorf("proxy core exited prematurely: %v", err)
		case <-ctx.Done():
			_ = s.Stop()
			return 0, ctx.Err()
		default:
		}
		conn, err := net.DialTimeout("unix", sockPath, 200*time.Millisecond)
		if err == nil {
			_ = conn.Close()
			return cmd.Process.Pid, nil
		}
		time.Sleep(100 * time.Millisecond)
	}

	_ = s.Stop()
	return 0, errors.New("timed out waiting for proxy core controller socket")
}

func (s *coreSupervisor) Reload(compiledYAML []byte) error {
	s.mu.Lock()
	cmd := s.cmd
	s.mu.Unlock()
	if cmd == nil || cmd.Process == nil {
		return errors.New("proxy core is not running")
	}
	cfgPath := s.compiledConfigPath()
	if err := s.ensureCoreHome(); err != nil {
		return err
	}
	// A refresh that produces the same effective configuration must not SIGHUP the core:
	// the reload can reset established connections and interrupt active downloads.
	if existing, err := os.ReadFile(cfgPath); err == nil &&
		bytes.Equal(bytes.TrimSpace(existing), bytes.TrimSpace(compiledYAML)) {
		return nil
	}
	if err := writeFileAtomic(cfgPath, compiledYAML, 0o660); err != nil {
		return err
	}
	if os.Geteuid() == 0 {
		_ = os.Chown(cfgPath, s.coreUID, s.coreGID)
	}
	return cmd.Process.Signal(syscall.SIGHUP)
}

func (s *coreSupervisor) Stop() error {
	s.mu.Lock()
	cmd := s.cmd
	exitCh := s.exitCh
	stdinW := s.stdinW
	s.mu.Unlock()
	if cmd == nil || cmd.Process == nil {
		return nil
	}
	// Primary channel: stdin EOF makes the core shut down gracefully. SIGTERM/SIGKILL are
	// best-effort only, because this daemon has no CAP_KILL against the core's dedicated UID.
	if stdinW != nil {
		_ = stdinW.Close()
	}
	_ = cmd.Process.Signal(syscall.SIGTERM)
	select {
	case <-exitCh:
	case <-time.After(5 * time.Second):
		_ = cmd.Process.Kill()
		select {
		case <-exitCh:
		case <-time.After(3 * time.Second):
			return errors.New("proxy core did not exit after shutdown request")
		}
	}
	_ = os.Remove(s.coreSocketPath())
	return nil
}

func (s *coreSupervisor) Status() (running bool, pid int, uptimeSec int64, lastErr string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.cmd != nil && s.pid > 0 {
		return true, s.pid, int64(time.Since(s.startedAt).Seconds()), s.lastError
	}
	return false, 0, 0, s.lastError
}

func writeFileAtomic(path string, data []byte, mode os.FileMode) error {
	dir := filepath.Dir(path)
	tmp, err := os.CreateTemp(dir, ".aurora-tmp-*")
	if err != nil {
		return err
	}
	tmpPath := tmp.Name()
	defer os.Remove(tmpPath)
	if err := tmp.Chmod(mode); err != nil {
		tmp.Close()
		return err
	}
	if _, err := tmp.Write(data); err != nil {
		tmp.Close()
		return err
	}
	if err := tmp.Sync(); err != nil {
		tmp.Close()
		return err
	}
	if err := tmp.Close(); err != nil {
		return err
	}
	return os.Rename(tmpPath, path)
}

type limitedWriter struct {
	mu  sync.Mutex
	buf *bytes.Buffer
	max int
}

func (w *limitedWriter) Write(p []byte) (int, error) {
	w.mu.Lock()
	defer w.mu.Unlock()
	if w.buf.Len() < w.max {
		rem := w.max - w.buf.Len()
		if len(p) > rem {
			w.buf.Write(p[:rem])
		} else {
			w.buf.Write(p)
		}
	}
	return len(p), nil
}

func (w *limitedWriter) String() string {
	w.mu.Lock()
	defer w.mu.Unlock()
	return w.buf.String()
}

// randomHex returns a random lowercase hex token.
func randomHex(n int) (string, error) {
	buf := make([]byte, n)
	if _, err := rand.Read(buf); err != nil {
		return "", err
	}
	return hex.EncodeToString(buf), nil
}
