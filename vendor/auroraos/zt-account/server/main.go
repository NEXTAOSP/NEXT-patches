// SPDX-License-Identifier: Apache-2.0
package main

import (
	"context"
	"crypto/tls"
	"errors"
	"flag"
	"fmt"
	"io"
	"log"
	"net"
	"net/http"
	"os"
	"os/signal"
	"path/filepath"
	"strconv"
	"syscall"
	"time"
)

const version = "1.0.0"

func main() {
	log.SetFlags(0)
	if len(os.Args) < 2 {
		usage()
		os.Exit(2)
	}
	var err error
	switch os.Args[1] {
	case "serve":
		err = runServe(os.Args[2:])
	case "pairing":
		err = runPairing(os.Args[2:])
	case "version", "--version", "-version":
		fmt.Printf("aurora-zt-account %s\n", version)
	case "help", "--help", "-h":
		usage()
	default:
		fmt.Fprintf(os.Stderr, "unknown command %q\n", os.Args[1])
		usage()
		os.Exit(2)
	}
	if err != nil {
		fmt.Fprintf(os.Stderr, "error: %v\n", err)
		os.Exit(1)
	}
}

func usage() {
	fmt.Fprintf(os.Stderr, `Aurora ZeroTier Account server

Usage:
  aurora-zt-account serve [flags]
  aurora-zt-account pairing [flags]
  aurora-zt-account version

serve flags:
  --root DIR          data directory (default ./aurora-zt-account-data)
  --bind ADDRESS      listen address; bind the ZeroTier address (default 127.0.0.1)
  --port PORT         single HTTPS port for web, app and API (default 8443)
  --name NAME         display name shown to clients
  --no-tls            plain HTTP for local testing only; not supported by the app
  --tls-cert FILE     use an existing certificate (with --tls-key)
  --tls-key FILE      use an existing private key (with --tls-cert)
`)
}

type commonFlags struct {
	root    string
	bind    string
	port    int
	name    string
	noTLS   bool
	tlsCert string
	tlsKey  string
}

func addCommonFlags(set *flag.FlagSet, flags *commonFlags) {
	set.StringVar(&flags.root, "root", "", "data directory")
	set.StringVar(&flags.bind, "bind", "127.0.0.1", "listen address")
	set.IntVar(&flags.port, "port", 8443, "single HTTPS port")
	set.StringVar(&flags.name, "name", "Aurora ZeroTier Account", "display name")
	set.BoolVar(&flags.noTLS, "no-tls", false, "plain HTTP for local testing only")
	set.StringVar(&flags.tlsCert, "tls-cert", "", "existing certificate file")
	set.StringVar(&flags.tlsKey, "tls-key", "", "existing private key file")
}

func (f *commonFlags) validate() error {
	if f.root == "" {
		f.root = "aurora-zt-account-data"
	}
	absolute, err := filepath.Abs(f.root)
	if err != nil {
		return err
	}
	f.root = absolute
	if f.port < 1 || f.port > 65535 {
		return errors.New("port must be 1..65535")
	}
	if f.bind == "" {
		f.bind = "127.0.0.1"
	}
	if f.name == "" {
		f.name = "Aurora ZeroTier Account"
	}
	if (f.tlsCert == "") != (f.tlsKey == "") {
		return errors.New("--tls-cert and --tls-key must be used together")
	}
	if f.noTLS && f.tlsCert != "" {
		return errors.New("--no-tls cannot be combined with --tls-cert/--tls-key")
	}
	return nil
}

func runServe(args []string) error {
	flags := commonFlags{}
	set := flag.NewFlagSet("serve", flag.ContinueOnError)
	set.SetOutput(os.Stderr)
	addCommonFlags(set, &flags)
	if err := set.Parse(args); err != nil {
		return err
	}
	if err := flags.validate(); err != nil {
		return err
	}
	if err := os.MkdirAll(flags.root, 0o700); err != nil {
		return err
	}
	fmt.Println("Aurora ZeroTier Account")
	fmt.Printf("Data: %s\n", flags.root)
	store, err := OpenStore(flags.root)
	if err != nil {
		return err
	}
	fmt.Println("Loading server keys (the first run generates RSA-3072 keys)...")
	keys, err := loadServerKeys(flags.root)
	if err != nil {
		return err
	}
	scheme := "https"
	certPath, keyPath, fingerprint := "", "", ""
	if flags.noTLS {
		scheme = "http"
	} else {
		certPath, keyPath, fingerprint, err = ensureTLSCert(flags.root, flags.bind, flags.tlsCert, flags.tlsKey)
		if err != nil {
			return err
		}
	}
	handler := NewServer(store, keys, flags.name, fingerprint)
	address := net.JoinHostPort(flags.bind, strconv.Itoa(flags.port))
	listener, err := net.Listen("tcp", address)
	if err != nil {
		return err
	}
	defer listener.Close()
	httpServer := &http.Server{
		Handler:           handler.Handler(),
		ReadHeaderTimeout: 10 * time.Second,
		ReadTimeout:       30 * time.Second,
		WriteTimeout:      60 * time.Second,
		IdleTimeout:       120 * time.Second,
		MaxHeaderBytes:    64 << 10,
		TLSConfig: &tls.Config{
			MinVersion: tls.VersionTLS12,
			NextProtos: []string{"h2", "http/1.1"},
		},
		// TLS handshake errors normally include client addresses. Keep privacy
		// logs clean; the request log below never includes bodies or queries.
		ErrorLog: log.New(io.Discard, "", 0),
	}
	printPairing(scheme, flags.bind, flags.port, fingerprint, flags.root)
	if scheme == "https" {
		fmt.Printf("Web/API: %s\n", displayURL(scheme, flags.bind, flags.port))
	} else {
		fmt.Println("WARNING: plain HTTP is for local testing only; the Android app requires HTTPS pinning.")
	}
	fmt.Println("Press Ctrl-C to stop.")

	shutdownDone := make(chan struct{})
	go func() {
		signals := make(chan os.Signal, 1)
		signal.Notify(signals, os.Interrupt, syscall.SIGTERM)
		<-signals
		ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer cancel()
		_ = httpServer.Shutdown(ctx)
		close(shutdownDone)
	}()

	if scheme == "https" {
		err = httpServer.ServeTLS(listener, certPath, keyPath)
	} else {
		err = httpServer.Serve(listener)
	}
	if err != nil && !errors.Is(err, http.ErrServerClosed) {
		return err
	}
	<-shutdownDone
	fmt.Println("stopped")
	return nil
}

func runPairing(args []string) error {
	flags := commonFlags{}
	set := flag.NewFlagSet("pairing", flag.ContinueOnError)
	set.SetOutput(os.Stderr)
	addCommonFlags(set, &flags)
	if err := set.Parse(args); err != nil {
		return err
	}
	if err := flags.validate(); err != nil {
		return err
	}
	if flags.noTLS {
		return errors.New("pairing requires TLS")
	}
	certPath := flags.tlsCert
	if certPath == "" {
		certPath = filepath.Join(flags.root, "tls", "cert.pem")
	}
	cert, err := readCertificate(certPath)
	if err != nil {
		return fmt.Errorf("%w (run serve once to create the certificate)", err)
	}
	printPairing("https", flags.bind, flags.port, certFingerprint(cert), flags.root)
	return nil
}

func printPairing(scheme, bind string, port int, fingerprint, root string) {
	hosts := []string{bind}
	if bind == "0.0.0.0" || bind == "::" || bind == "" {
		hosts = hosts[:0]
		for _, ip := range localIPs() {
			if ip.IsLoopback() {
				continue
			}
			hosts = append(hosts, ip.String())
		}
		if len(hosts) == 0 {
			hosts = []string{"127.0.0.1"}
		}
	}
	fmt.Println()
	fmt.Printf("Root: %s\n", root)
	if fingerprint != "" {
		fmt.Printf("TLS SHA-256: %s\n", fingerprint)
	}
	for _, host := range hosts {
		url := displayURL(scheme, host, port)
		fmt.Printf("URL: %s\n", url)
		if fingerprint != "" {
			fmt.Printf("Pairing: AURORA-ZT-ACCOUNT-1|%s|%s\n", url, fingerprint)
		}
	}
	fmt.Println()
}
