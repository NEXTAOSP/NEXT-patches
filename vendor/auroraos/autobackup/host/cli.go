// SPDX-License-Identifier: Apache-2.0
package main

import (
	"context"
	"crypto/rand"
	"crypto/sha256"
	"crypto/tls"
	"encoding/hex"
	"encoding/json"
	"encoding/pem"
	"errors"
	"flag"
	"fmt"
	"log"
	"net"
	"net/http"
	"os"
	"os/exec"
	"os/signal"
	"path/filepath"
	"strconv"
	"strings"
	"syscall"
	"time"
)

const (
	hostVersion = "1.0.0"
	defaultRoot = "aurora-backup-vault"
)

type Config struct {
	Version      int    `json:"version"`
	Bind         string `json:"bind"`
	Port         int    `json:"port"`
	TLS          bool   `json:"tls"`
	Cert         string `json:"cert,omitempty"`
	Key          string `json:"key,omitempty"`
	QuotaBytes   int64  `json:"quota_bytes"`
	KeepRuns     int    `json:"keep_runs"`
	MaxFileBytes int64  `json:"max_file_bytes"`
}

func main() {
	log.SetFlags(log.LstdFlags)
	if len(os.Args) < 2 {
		usage()
		os.Exit(2)
	}
	var err error
	switch os.Args[1] {
	case "init":
		err = runInit(os.Args[2:])
	case "serve":
		err = runServe(os.Args[2:])
	case "list":
		err = runList(os.Args[2:])
	case "show":
		err = runShow(os.Args[2:])
	case "restore":
		err = runRestore(os.Args[2:])
	case "verify":
		err = runVerify(os.Args[2:])
	case "prune":
		err = runPrune(os.Args[2:])
	case "token":
		err = runToken(os.Args[2:])
	case "version", "--version", "-version":
		fmt.Println(hostVersion)
	case "help", "--help", "-h":
		usage()
	default:
		fmt.Fprintf(os.Stderr, "unknown command %q\n\n", os.Args[1])
		usage()
		os.Exit(2)
	}
	if err != nil {
		fmt.Fprintln(os.Stderr, "error:", err)
		os.Exit(1)
	}
}

func usage() {
	fmt.Fprint(os.Stderr, `Aurora Backup host

Usage:
  aurora-backup-host init    --root DIR --bind ADDRESS [options]
  aurora-backup-host serve   --root DIR
  aurora-backup-host list    --root DIR
  aurora-backup-host show    --root DIR --run RUN_ID
  aurora-backup-host restore --root DIR --run RUN_ID --dest DIR [--force]
  aurora-backup-host verify  --root DIR [--run RUN_ID]
  aurora-backup-host prune   --root DIR
  aurora-backup-host token   --root DIR
  aurora-backup-host version

The phone talks to this host over the ZeroTier address of the machine running
it. See README.md for the complete setup.
`)
}

func storageFor(root string) (*Storage, *Config, error) {
	config, err := loadConfig(root)
	if err != nil {
		return nil, nil, err
	}
	storage, err := NewStorage(root, config.QuotaBytes, config.MaxFileBytes, config.KeepRuns)
	if err != nil {
		return nil, nil, err
	}
	return storage, config, nil
}

func loadConfig(root string) (*Config, error) {
	data, err := os.ReadFile(filepath.Join(root, "config.json"))
	if err != nil {
		if os.IsNotExist(err) {
			return nil, fmt.Errorf("%s is not an initialized vault; run init first", root)
		}
		return nil, err
	}
	var config Config
	if err := json.Unmarshal(data, &config); err != nil {
		return nil, fmt.Errorf("config.json is invalid: %w", err)
	}
	if config.Version != protocolVersion {
		return nil, fmt.Errorf("unsupported config version %d", config.Version)
	}
	if config.Bind == "" || config.Port < 1 || config.Port > 65535 {
		return nil, errors.New("config.json has an invalid listen address")
	}
	if config.QuotaBytes <= 0 || config.MaxFileBytes <= 0 || config.KeepRuns < 1 {
		return nil, errors.New("config.json has invalid storage limits")
	}
	return &config, nil
}

func readToken(root string) (string, error) {
	data, err := os.ReadFile(filepath.Join(root, "token"))
	if err != nil {
		return "", fmt.Errorf("cannot read the access token: %w", err)
	}
	token := strings.TrimSpace(string(data))
	if token == "" {
		return "", errors.New("the access token file is empty")
	}
	return token, nil
}

func runInit(args []string) error {
	flags := flag.NewFlagSet("init", flag.ContinueOnError)
	root := flags.String("root", defaultRoot, "vault directory")
	bind := flags.String("bind", "127.0.0.1", "address the host listens on; use the ZeroTier IP")
	port := flags.Int("port", 8787, "TCP port")
	useTLS := flags.Bool("tls", false, "generate a self-signed certificate and require HTTPS")
	quotaGiB := flags.Int64("quota-gib", 100, "vault quota in GiB")
	maxFileGiB := flags.Int64("max-file-gib", 16, "largest accepted file in GiB")
	keepRuns := flags.Int("keep-runs", 10, "snapshots kept per directory")
	export := flags.String("export-pairing", "", "write a pairing JSON file for the phone")
	if err := flags.Parse(args); err != nil {
		return err
	}
	if *root == "" || *bind == "" {
		return errors.New("--root and --bind must not be empty")
	}
	if *port < 1 || *port > 65535 {
		return errors.New("--port must be between 1 and 65535")
	}
	if *quotaGiB < 1 || *maxFileGiB < 1 || *keepRuns < 1 {
		return errors.New("quota, maximum file size and keep-runs must be positive")
	}
	rootAbs, err := filepath.Abs(*root)
	if err != nil {
		return err
	}
	if _, err := os.Stat(filepath.Join(rootAbs, "config.json")); err == nil {
		return fmt.Errorf("%s is already initialized", rootAbs)
	} else if !os.IsNotExist(err) {
		return err
	}
	if err := os.MkdirAll(rootAbs, 0o700); err != nil {
		return err
	}
	if err := os.Chmod(rootAbs, 0o700); err != nil {
		return err
	}

	tokenBytes := make([]byte, 32)
	if _, err := rand.Read(tokenBytes); err != nil {
		return err
	}
	token := hex.EncodeToString(tokenBytes)
	if err := writeFileAtomic(filepath.Join(rootAbs, "token"), []byte(token+"\n"), 0o600); err != nil {
		return err
	}

	config := Config{
		Version:      protocolVersion,
		Bind:         *bind,
		Port:         *port,
		TLS:          *useTLS,
		Cert:         "cert.pem",
		Key:          "key.pem",
		QuotaBytes:   *quotaGiB << 30,
		KeepRuns:     *keepRuns,
		MaxFileBytes: *maxFileGiB << 30,
	}
	fingerprint := ""
	if *useTLS {
		if err := generateCertificate(rootAbs, *bind); err != nil {
			return err
		}
		fingerprint, err = certificateFingerprint(filepath.Join(rootAbs, config.Cert))
		if err != nil {
			return err
		}
	} else {
		config.Cert = ""
		config.Key = ""
	}
	data, err := json.MarshalIndent(config, "", "  ")
	if err != nil {
		return err
	}
	if err := writeFileAtomic(filepath.Join(rootAbs, "config.json"), data, 0o600); err != nil {
		return err
	}

	fmt.Printf("Aurora Backup host initialized\n")
	fmt.Printf("  vault:       %s\n", rootAbs)
	fmt.Printf("  listen:      %s\n", formatHost(net.JoinHostPort(config.Bind, strconv.Itoa(config.Port))))
	fmt.Printf("  token:       %s\n", token)
	fmt.Printf("  https:       %t\n", config.TLS)
	if config.TLS {
		fmt.Printf("  fingerprint: %s\n", fingerprint)
	}
	fmt.Printf("  quota:       %d GiB\n", *quotaGiB)
	fmt.Printf("  retention:   %d snapshots per directory\n", config.KeepRuns)
	fmt.Println()
	fmt.Println("Enter the address, port, token and (for HTTPS) the certificate")
	fmt.Println("fingerprint in the Aurora Backup app. The address must be reachable")
	fmt.Println("through ZeroTier, for example the host's aurorazt0 address.")
	if ip := net.ParseIP(config.Bind); ip != nil && ip.IsLoopback() {
		fmt.Println()
		fmt.Println("warning: a loopback address is reachable only on this machine;")
		fmt.Println("re-run init with --bind set to the ZeroTier address for the phone.")
	} else if ip != nil && ip.IsUnspecified() {
		fmt.Println()
		fmt.Println("warning: 0.0.0.0 listens on every interface; restrict the firewall to the")
		fmt.Println("ZeroTier interface, or re-run init with --bind set to the ZeroTier address.")
	}

	if *export != "" {
		pairing := map[string]any{
			"protocol":    protocolVersion,
			"host":        config.Bind,
			"port":        config.Port,
			"token":       token,
			"tls":         config.TLS,
			"fingerprint": fingerprint,
		}
		payload, err := json.MarshalIndent(pairing, "", "  ")
		if err != nil {
			return err
		}
		if err := writeFileAtomic(*export, payload, 0o600); err != nil {
			return err
		}
		fmt.Printf("\nPairing file written to %s (contains the token; keep it private).\n", *export)
	}
	return nil
}

func runServe(args []string) error {
	flags := flag.NewFlagSet("serve", flag.ContinueOnError)
	root := flags.String("root", defaultRoot, "vault directory")
	bind := flags.String("bind", "", "override the configured bind address")
	port := flags.Int("port", 0, "override the configured port")
	noTLS := flags.Bool("no-tls", false, "override the configured TLS setting")
	if err := flags.Parse(args); err != nil {
		return err
	}
	storage, config, err := storageFor(*root)
	if err != nil {
		return err
	}
	token, err := readToken(*root)
	if err != nil {
		return err
	}
	if *bind != "" {
		config.Bind = *bind
	}
	if *port != 0 {
		config.Port = *port
	}
	if config.Port < 1 || config.Port > 65535 {
		return errors.New("listen port is invalid")
	}
	useTLS := config.TLS && !*noTLS
	logger := log.New(os.Stderr, "", log.LstdFlags)
	server, err := NewServer(storage, token, logger)
	if err != nil {
		return err
	}
	address := net.JoinHostPort(config.Bind, strconv.Itoa(config.Port))
	listener, err := net.Listen("tcp", address)
	if err != nil {
		return err
	}
	if useTLS {
		certPath := filepath.Join(*root, config.Cert)
		keyPath := filepath.Join(*root, config.Key)
		certificate, err := tls.LoadX509KeyPair(certPath, keyPath)
		if err != nil {
			listener.Close()
			return fmt.Errorf("cannot load the TLS certificate: %w", err)
		}
		listener = tls.NewListener(listener, &tls.Config{
			Certificates: []tls.Certificate{certificate},
			MinVersion:   tls.VersionTLS12,
		})
	}
	scheme := "http"
	if useTLS {
		scheme = "https"
	}
	logger.Printf("Aurora Backup host %s listening on %s://%s (vault %s, %d GiB quota, %d snapshots per directory)",
		hostVersion, scheme, formatHost(listener.Addr().String()), storage.Root(), config.QuotaBytes>>30, config.KeepRuns)

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	httpServer := &http.Server{
		Handler:           server.Handler(),
		ReadHeaderTimeout: 15 * time.Second,
		IdleTimeout:       5 * time.Minute,
		MaxHeaderBytes:    64 << 10,
	}
	go func() {
		<-ctx.Done()
		shutdownCtx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer cancel()
		_ = httpServer.Shutdown(shutdownCtx)
	}()
	err = httpServer.Serve(listener)
	if errors.Is(err, http.ErrServerClosed) {
		logger.Println("shutting down")
		return nil
	}
	return err
}

func runList(args []string) error {
	flags := flag.NewFlagSet("list", flag.ContinueOnError)
	root := flags.String("root", defaultRoot, "vault directory")
	if err := flags.Parse(args); err != nil {
		return err
	}
	storage, _, err := storageFor(*root)
	if err != nil {
		return err
	}
	runs, err := storage.Summaries()
	if err != nil {
		return err
	}
	if len(runs) == 0 {
		fmt.Println("No snapshots yet.")
		return nil
	}
	fmt.Printf("%-34s %-9s %-20s %8s %10s  %s\n", "RUN", "SOURCE", "COMMITTED", "FILES", "BYTES", "LABEL")
	for _, run := range runs {
		latest := ""
		if run.Latest {
			latest = "  [latest]"
		}
		fmt.Printf("%-34s %-9s %-20s %8d %10d  %s%s\n",
			run.RunID, run.Source[:8], time.UnixMilli(run.Committed).Format("2006-01-02 15:04:05"),
			run.Files, run.Bytes, run.Label, latest)
	}
	return nil
}

func runShow(args []string) error {
	flags := flag.NewFlagSet("show", flag.ContinueOnError)
	root := flags.String("root", defaultRoot, "vault directory")
	run := flags.String("run", "", "run id")
	if err := flags.Parse(args); err != nil {
		return err
	}
	if *run == "" {
		return errors.New("--run is required")
	}
	storage, _, err := storageFor(*root)
	if err != nil {
		return err
	}
	manifest, err := storage.Manifest(*run)
	if err != nil {
		return err
	}
	fmt.Printf("Run %s\n  source:  %s (%s)\n  device:  %s\n  started: %s\n  files:   %d\n\n",
		manifest.RunID, manifest.Source, manifest.Label, manifest.Device,
		time.Unix(manifest.Started, 0).Format(time.RFC3339), len(manifest.Files))
	for _, file := range manifest.Files {
		fmt.Printf("%10d  %s  %s\n", file.Size, file.SHA256[:12], file.Path)
	}
	return nil
}

func runRestore(args []string) error {
	flags := flag.NewFlagSet("restore", flag.ContinueOnError)
	root := flags.String("root", defaultRoot, "vault directory")
	run := flags.String("run", "", "run id")
	dest := flags.String("dest", "", "destination directory")
	force := flags.Bool("force", false, "replace existing files with different sizes")
	if err := flags.Parse(args); err != nil {
		return err
	}
	if *run == "" || *dest == "" {
		return errors.New("--run and --dest are required")
	}
	storage, _, err := storageFor(*root)
	if err != nil {
		return err
	}
	restored, skipped, err := storage.Restore(*run, *dest, *force)
	if err != nil {
		return err
	}
	fmt.Printf("Restored %d files, skipped %d existing files into %s\n", restored, skipped, filepath.Clean(*dest))
	return nil
}

func runVerify(args []string) error {
	flags := flag.NewFlagSet("verify", flag.ContinueOnError)
	root := flags.String("root", defaultRoot, "vault directory")
	run := flags.String("run", "", "verify only this run")
	if err := flags.Parse(args); err != nil {
		return err
	}
	storage, _, err := storageFor(*root)
	if err != nil {
		return err
	}
	targets := []string{*run}
	if *run == "" {
		runs, err := storage.Summaries()
		if err != nil {
			return err
		}
		targets = targets[:0]
		for _, summary := range runs {
			targets = append(targets, summary.RunID)
		}
	}
	for _, target := range targets {
		verified, err := storage.Verify(target)
		if err != nil {
			return fmt.Errorf("run %s: %w", target, err)
		}
		fmt.Printf("Run %s: %d objects verified\n", target, verified)
	}
	return nil
}

func runPrune(args []string) error {
	flags := flag.NewFlagSet("prune", flag.ContinueOnError)
	root := flags.String("root", defaultRoot, "vault directory")
	if err := flags.Parse(args); err != nil {
		return err
	}
	storage, _, err := storageFor(*root)
	if err != nil {
		return err
	}
	if err := storage.Prune(); err != nil {
		return err
	}
	fmt.Printf("Pruned old snapshots; %d bytes remain in %s\n", storage.UsedBytes(), storage.Root())
	return nil
}

func runToken(args []string) error {
	flags := flag.NewFlagSet("token", flag.ContinueOnError)
	root := flags.String("root", defaultRoot, "vault directory")
	if err := flags.Parse(args); err != nil {
		return err
	}
	token, err := readToken(*root)
	if err != nil {
		return err
	}
	fmt.Println(token)
	return nil
}

func generateCertificate(root, bind string) error {
	openssl, err := exec.LookPath("openssl")
	if err != nil {
		return errors.New("openssl is required to generate a certificate; install it or initialize without --tls")
	}
	subjectAltName := "DNS:localhost"
	if ip := net.ParseIP(bind); ip != nil && !ip.IsUnspecified() {
		subjectAltName = "IP:" + bind + ",DNS:localhost"
	}
	command := exec.Command(openssl, "req", "-x509", "-newkey", "rsa:2048", "-nodes",
		"-keyout", filepath.Join(root, "key.pem"),
		"-out", filepath.Join(root, "cert.pem"),
		"-days", "3650",
		"-subj", "/CN=aurora-backup-host",
		"-addext", "subjectAltName="+subjectAltName)
	if output, err := command.CombinedOutput(); err != nil {
		return fmt.Errorf("openssl failed: %w: %s", err, strings.TrimSpace(string(output)))
	}
	if err := os.Chmod(filepath.Join(root, "key.pem"), 0o600); err != nil {
		return err
	}
	return nil
}

func certificateFingerprint(certFile string) (string, error) {
	data, err := os.ReadFile(certFile)
	if err != nil {
		return "", err
	}
	block, _ := pem.Decode(data)
	if block == nil {
		return "", errors.New("certificate file does not contain a PEM certificate")
	}
	digest := sha256.Sum256(block.Bytes)
	return hex.EncodeToString(digest[:]), nil
}
