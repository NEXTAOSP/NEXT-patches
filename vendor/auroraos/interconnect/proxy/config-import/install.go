// SPDX-License-Identifier: Apache-2.0
package main

import (
	"bytes"
	"context"
	"errors"
	"os"
	"os/exec"
	"path/filepath"
	"time"
)

func installProfile(directory, core string, profile []byte) error {
	if !filepath.IsAbs(core) {
		return errors.New("Mihomo executable path must be absolute")
	}
	directory, err := filepath.Abs(directory)
	if err != nil {
		return err
	}
	info, err := os.Stat(directory)
	if err != nil {
		return err
	}
	if !info.IsDir() || info.Mode().Perm()&0077 != 0 {
		return errors.New("installation requires a private service directory")
	}

	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	validator := exec.CommandContext(ctx, core, "-t", "-d", directory, "-f", "-")
	validator.Dir = directory
	// Ignore inherited Clash overrides and avoid logging profile credentials.
	validator.Env = []string{"HOME=" + directory}
	validator.Stdin = bytes.NewReader(profile)
	if err := validator.Run(); err != nil {
		if ctx.Err() != nil {
			return errors.New("Mihomo configuration check timed out")
		}
		var exitError *exec.ExitError
		if errors.As(err, &exitError) {
			return errors.New("Mihomo rejected the configuration")
		}
		return errors.New("could not run Mihomo configuration check")
	}

	candidate, err := os.CreateTemp(directory, ".config-*.yaml")
	if err != nil {
		return err
	}
	defer os.Remove(candidate.Name())
	defer candidate.Close()
	if _, err := candidate.Write(profile); err != nil {
		return err
	}
	if err := candidate.Sync(); err != nil {
		return err
	}
	if err := candidate.Close(); err != nil {
		return err
	}
	return os.Rename(candidate.Name(), filepath.Join(directory, "config.yaml"))
}
