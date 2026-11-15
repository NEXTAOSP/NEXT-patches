// SPDX-License-Identifier: Apache-2.0
package main

import (
	"bytes"
	"errors"
	"flag"
	"fmt"
	"io"
	"os"
	"strings"

	"github.com/metacubex/mihomo/common/convert"
	"github.com/metacubex/mihomo/log"

	"go.yaml.in/yaml/v3"
)

const maxProfileBytes = 4 * 1024 * 1024
const proxyPort = 17893

// Keep network ingress and routing under the system service's control. The
// imported profile supplies outbound proxies, providers, and rule selection.
func prepareProfile(raw []byte, subscription bool) ([]byte, error) {
	if len(raw) == 0 || len(raw) > maxProfileBytes {
		return nil, errors.New("invalid profile size")
	}
	var input map[string]any
	if subscription {
		nodes, err := convert.ConvertsV2Ray(raw)
		if err != nil || len(nodes) == 0 {
			return nil, errors.New("subscription contains no supported proxy links")
		}
		const group = "Aurora subscription"
		choices := make([]string, 0, len(nodes))
		for index, node := range nodes {
			// Use internal names so that imported labels cannot collide with built-in targets.
			label, ok := node["name"].(string)
			if !ok || strings.TrimSpace(label) == "" {
				return nil, errors.New("subscription contains an unnamed proxy")
			}
			name := fmt.Sprintf("Imported %d · %s", index+1, label)
			node["name"] = name
			choices = append(choices, name)
		}
		input = map[string]any{
			"proxies": nodes,
			"proxy-groups": []map[string]any{
				{"name": group, "type": "select", "proxies": choices},
			},
			"rules": []string{"MATCH," + group},
		}
	} else {
		decoder := yaml.NewDecoder(bytes.NewReader(raw))
		if err := decoder.Decode(&input); err != nil || input == nil {
			return nil, errors.New("invalid Clash YAML mapping")
		}
		var extra any
		if err := decoder.Decode(&extra); err != io.EOF {
			return nil, errors.New("expected one YAML document")
		}
	}

	profile := map[string]any{
		"allow-lan":    false,
		"mode":         "rule",
		"log-level":    "silent",
		"ipv6":         true,
		"geodata-mode": false,
		// Global tproxy-port with allow-lan=false binds only 127.0.0.1 in the pinned
		// core. Explicit listeners keep IPv6 routes backed by an actual ::1 listener.
		"listeners": []map[string]any{
			{"name": "aurora-tproxy-v4", "type": "tproxy", "listen": "127.0.0.1", "port": proxyPort, "udp": true},
			{"name": "aurora-tproxy-v6", "type": "tproxy", "listen": "::1", "port": proxyPort, "udp": true},
		},
	}
	for _, key := range []string{"proxies", "proxy-groups", "proxy-providers",
		"rule-providers", "rules", "sub-rules", "hosts"} {
		if value, ok := input[key]; ok {
			profile[key] = value
		}
	}
	if !hasProxies(profile["proxies"]) && !hasProviders(profile["proxy-providers"]) {
		return nil, errors.New("profile must define a proxy or proxy provider")
	}
	if !hasRules(profile["rules"]) {
		return nil, errors.New("profile must define routing rules")
	}
	result, err := yaml.Marshal(profile)
	if err != nil || len(result) > maxProfileBytes {
		return nil, errors.New("could not prepare profile")
	}
	return result, nil
}

func hasProxies(value any) bool {
	switch entries := value.(type) {
	case []map[string]any:
		return len(entries) > 0
	case []any:
		if len(entries) == 0 {
			return false
		}
		for _, entry := range entries {
			proxy, ok := entry.(map[string]any)
			if !ok || proxy["name"] == nil || proxy["type"] == nil {
				return false
			}
		}
		return true
	default:
		return false
	}
}

func hasProviders(value any) bool {
	entries, ok := value.(map[string]any)
	return ok && len(entries) > 0
}

func hasRules(value any) bool {
	switch entries := value.(type) {
	case []string:
		return len(entries) > 0
	case []any:
		if len(entries) == 0 {
			return false
		}
		for _, entry := range entries {
			rule, ok := entry.(string)
			if !ok || strings.TrimSpace(rule) == "" {
				return false
			}
		}
		return true
	default:
		return false
	}
}

func main() {
	log.SetLevel(log.SILENT)
	subscription := flag.Bool("subscription", false, "import proxy links or a Base64 subscription")
	installDir := flag.String("install-dir", "", "install config.yaml in an existing private service directory")
	core := flag.String("mihomo", "", "absolute path to the trusted Mihomo executable")
	flag.Parse()
	if flag.NArg() != 0 || (*installDir == "") != (*core == "") {
		flag.Usage()
		os.Exit(2)
	}
	raw, err := io.ReadAll(io.LimitReader(os.Stdin, maxProfileBytes+1))
	var profile []byte
	if err == nil {
		profile, err = prepareProfile(raw, *subscription)
	}
	if err == nil {
		if *installDir == "" {
			_, err = os.Stdout.Write(profile)
		} else {
			err = installProfile(*installDir, *core, profile)
		}
	}
	if err != nil {
		fmt.Fprintln(os.Stderr, err)
		os.Exit(1)
	}
}
