// SPDX-License-Identifier: Apache-2.0
package main

import (
	"context"
	"errors"
	"os"
	"os/signal"
	"syscall"
	"time"
)

// Invoked by the trusted system controller after it starts the dedicated core. The
// Android UI never supplies a shell command, core path, lease or iptables payload.
func runRoutingSession(raw []byte, options routingOptions, corePID int, directory string) (result error) {
	kernel, err := newAndroidKernel(corePID)
	if err != nil {
		return err
	}
	placeholder := options
	if placeholder.Table == 0 {
		placeholder.Table = 900
	}
	if placeholder.Priority == 0 {
		placeholder.Priority = 9000
	}
	backend, err := openDurableRoutingBackend(directory, raw, placeholder, kernel)
	if err != nil {
		return err
	}
	defer func() { result = errors.Join(result, backend.Close()) }()
	cleanup, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	err = backend.Recover(cleanup)
	cancel()
	if err != nil {
		return err
	}
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	options, err = kernel.Allocate(ctx, options)
	if err != nil {
		return err
	}
	if err := backend.Prepare(raw, options); err != nil {
		return err
	}
	transaction, err := newRoutingTransaction(raw, options, backend)
	if err != nil {
		return err
	}
	return transaction.Run(ctx)
}

func recoverRouting(directory string) (result error) {
	kernel, err := newAndroidKernel(0)
	if err != nil {
		return err
	}
	// No new session is claimed. These validated placeholders allow opening the state;
	// Recover always reconstructs cleanup from the stored lease's own policy and options.
	raw := []byte(`{"version":1,"mode":"default-direct","rules":[]}`)
	backend, err := openDurableRoutingBackend(directory, raw, routingOptions{CoreUID: 1, Table: 900, Priority: 9000}, kernel)
	if err != nil {
		return err
	}
	defer func() { result = errors.Join(result, backend.Close()) }()
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	return backend.Recover(ctx)
}
