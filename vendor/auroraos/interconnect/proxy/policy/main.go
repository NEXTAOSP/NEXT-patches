// SPDX-License-Identifier: Apache-2.0
// Package main validates and normalizes the persisted per-app routing policy
// used by Aurora's system proxy service.
package main

import (
	"bytes"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"io"
	"os"
	"sort"
	"strings"
)

const maxPolicyBytes = 256 * 1024

type policy struct {
	Version int    `json:"version"`
	Mode    string `json:"mode"`
	Rules   []rule `json:"rules"`
}

type rule struct {
	UID    int    `json:"uid"`
	Action string `json:"action"`
	Label  string `json:"label,omitempty"`
}

var actions = map[string]bool{
	"proxy":  true,
	"direct": true,
	"block":  true,
}

func normalize(raw []byte) ([]byte, error) {
	if len(raw) == 0 || len(raw) > maxPolicyBytes {
		return nil, errors.New("invalid policy size")
	}
	var input policy
	decoder := json.NewDecoder(strings.NewReader(string(raw)))
	decoder.DisallowUnknownFields()
	if err := decoder.Decode(&input); err != nil {
		return nil, errors.New("invalid policy JSON")
	}
	var extra any
	if err := decoder.Decode(&extra); err != io.EOF {
		return nil, errors.New("unexpected trailing policy data")
	}
	if input.Version != 1 {
		return nil, errors.New("unsupported policy version")
	}
	if input.Mode != "default-direct" && input.Mode != "default-proxy" {
		return nil, errors.New("mode must be default-direct or default-proxy")
	}
	if len(input.Rules) > 4096 {
		return nil, errors.New("too many routing rules")
	}
	seen := make(map[int]bool, len(input.Rules))
	for _, entry := range input.Rules {
		if entry.UID < 0 || entry.UID > 1<<31-1 {
			return nil, errors.New("routing rule has an invalid uid")
		}
		if !actions[entry.Action] {
			return nil, errors.New("routing rule has an invalid action")
		}
		if entry.Label != "" && (len(entry.Label) > 256 || !isPrintable(entry.Label)) {
			return nil, errors.New("routing rule has an invalid label")
		}
		if seen[entry.UID] {
			return nil, errors.New("routing rules contain a duplicate uid")
		}
		seen[entry.UID] = true
	}
	output := policy{Version: 1, Mode: input.Mode, Rules: append([]rule(nil), input.Rules...)}
	sort.SliceStable(output.Rules, func(i, j int) bool {
		return output.Rules[i].UID < output.Rules[j].UID
	})
	result, err := json.Marshal(output)
	if err != nil || len(result) > maxPolicyBytes {
		return nil, errors.New("could not prepare policy")
	}
	return result, nil
}

func isPrintable(value string) bool {
	for _, character := range value {
		if character < 0x20 || character == 0x7f {
			return false
		}
	}
	return true
}

func readRoutingOptions(path string) (routingOptions, error) {
	var options routingOptions
	input, err := os.Open(path)
	if err != nil {
		return options, errors.New("could not open routing options")
	}
	defer input.Close()
	raw, err := io.ReadAll(io.LimitReader(input, maxPolicyBytes+1))
	if err != nil || len(raw) > maxPolicyBytes {
		return options, errors.New("invalid routing options size")
	}
	decoder := json.NewDecoder(bytes.NewReader(raw))
	decoder.DisallowUnknownFields()
	if err := decoder.Decode(&options); err != nil {
		return options, errors.New("invalid routing options")
	}
	var extra any
	if err := decoder.Decode(&extra); err != io.EOF {
		return options, errors.New("trailing routing options")
	}
	return options, nil
}

func main() {
	planFile := flag.String("routing-plan", "", "generate a routing plan using trusted runtime options; does not change networking")
	sessionFile := flag.String("routing-session", "", "system-controller entry: activate and supervise an owned routing session")
	recoverOnly := flag.Bool("recover-routing", false, "remove an interrupted session using its private lease journal")
	corePID := flag.Int("core-pid", 0, "PID of the dedicated ROM core, supplied by the trusted system controller")
	stateDirectory := flag.String("state-dir", "", "existing private directory owned by the routing service")
	flag.Parse()
	if (*recoverOnly && (*planFile != "" || *sessionFile != "" || *corePID != 0)) ||
		(*sessionFile != "" && (*planFile != "" || *corePID <= 1 || *stateDirectory == "")) ||
		(*recoverOnly && *stateDirectory == "") ||
		(!*recoverOnly && *sessionFile == "" && (*corePID != 0 || *stateDirectory != "")) {
		flag.Usage()
		os.Exit(2)
	}
	if flag.NArg() != 0 {
		fmt.Fprintln(os.Stderr, "Usage: aurora-proxy-policy [--routing-plan runtime-options.json]")
		os.Exit(2)
	}
	if *recoverOnly {
		if err := recoverRouting(*stateDirectory); err != nil {
			fmt.Fprintln(os.Stderr, err)
			os.Exit(1)
		}
		return
	}
	raw, err := io.ReadAll(io.LimitReader(os.Stdin, maxPolicyBytes+1))
	if err == nil {
		var result []byte
		if *sessionFile != "" {
			var options routingOptions
			options, err = readRoutingOptions(*sessionFile)
			if err == nil {
				err = runRoutingSession(raw, options, *corePID, *stateDirectory)
			}
		} else if *planFile == "" {
			result, err = normalize(raw)
		} else {
			var options routingOptions
			options, err = readRoutingOptions(*planFile)
			if err == nil {
				result, err = buildRoutingPlan(raw, options)
			}
		}
		if err == nil {
			_, err = os.Stdout.Write(result)
		}
	}
	if err != nil {
		fmt.Fprintln(os.Stderr, err)
		os.Exit(1)
	}
}
