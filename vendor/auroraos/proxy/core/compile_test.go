// SPDX-License-Identifier: Apache-2.0
package main

import (
	"strings"
	"testing"

	"go.yaml.in/yaml/v3"
)

func TestCompileProfileEnforcesTProxyListenersAndOverrides(t *testing.T) {
	raw := []byte(`
tproxy-port: 9999
external-controller: 0.0.0.0:9090
tun:
  enable: true
proxies:
  - name: HK-1
    type: ss
    server: 1.2.3.4
    port: 443
    cipher: aes-128-gcm
    password: secret
proxy-groups:
  - name: Proxy
    type: select
    proxies: [HK-1, DIRECT]
rules:
  - DOMAIN-SUFFIX,example.com,Proxy
  - MATCH,Proxy
`)
	ipv6 := true
	ov := &FlClashOverride{
		Mode:          "rule",
		IPv6:          &ipv6,
		PrependRules:  []string{"DOMAIN,override.test,DIRECT"},
		AppendRules:   []string{"IP-CIDR,10.0.0.0/8,DIRECT"},
		DisabledRules: []string{"DOMAIN-SUFFIX,example.com,Proxy"},
		YamlMerge:     "external-controller: 0.0.0.0:1234\nkeep-alive-idle: 30\n",
	}
	compiled, err := compileProfile(raw, false, ov)
	if err != nil {
		t.Fatalf("compileProfile failed: %v", err)
	}
	var doc map[string]any
	if err := yaml.Unmarshal(compiled, &doc); err != nil {
		t.Fatalf("unmarshal compiled YAML: %v", err)
	}
	for _, forbidden := range []string{"tun", "tproxy-port", "redir-port", "external-controller"} {
		if _, exists := doc[forbidden]; exists {
			t.Fatalf("forbidden key %q leaked into compiled YAML", forbidden)
		}
	}
	if doc["keep-alive-idle"] != 30 {
		t.Fatalf("yaml_merge did not apply keep-alive-idle=30: got %v", doc["keep-alive-idle"])
	}
	listeners, ok := doc["listeners"].([]any)
	if !ok || len(listeners) != 2 {
		t.Fatalf("expected 2 explicit TPROXY listeners, got %v", doc["listeners"])
	}
	rules := extractStringList(doc["rules"])
	joined := strings.Join(rules, "|")
	if joined != "DOMAIN,override.test,DIRECT|IP-CIDR,10.0.0.0/8,DIRECT|MATCH,Proxy" {
		t.Fatalf("unexpected rules after override: %s", joined)
	}
}

func TestInspectProfileSummary(t *testing.T) {
	raw := []byte(`
proxies:
  - name: JP-1
    type: ss
    server: 1.2.3.4
    port: 443
    cipher: aes-128-gcm
    password: secret
proxy-groups:
  - name: Proxy
    type: select
    proxies: [JP-1]
rules:
  - MATCH,Proxy
`)
	summary := inspectProfile(raw, false)
	if !summary.Valid || summary.ProxyCount != 1 || summary.GroupCount != 1 || summary.RuleCount != 1 {
		t.Fatalf("unexpected summary: %+v", summary)
	}
}
