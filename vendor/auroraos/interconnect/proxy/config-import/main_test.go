// SPDX-License-Identifier: Apache-2.0
package main

import (
	"strings"
	"testing"

	"github.com/metacubex/mihomo/listener"
	"go.yaml.in/yaml/v3"
)

const sampleProfile = `proxies:
  - {name: test, type: socks5, server: 192.0.2.1, port: 1080}
rules: ["MATCH,test"]
`

func TestSystemListenersCoverIPv4IPv6TCPAndUDP(t *testing.T) {
	profile, err := prepareProfile([]byte(sampleProfile), false)
	if err != nil {
		t.Fatal(err)
	}
	var decoded struct {
		AllowLAN   bool             `yaml:"allow-lan"`
		TProxyPort int              `yaml:"tproxy-port"`
		Listeners  []map[string]any `yaml:"listeners"`
	}
	if err := yaml.Unmarshal(profile, &decoded); err != nil {
		t.Fatal(err)
	}
	if decoded.AllowLAN || decoded.TProxyPort != 0 || len(decoded.Listeners) != 2 {
		t.Fatal("unexpected global or listener configuration")
	}
	addresses := map[string]bool{}
	for _, mapping := range decoded.Listeners {
		if mapping["type"] != "tproxy" || mapping["udp"] != true || mapping["port"] != proxyPort {
			t.Fatal("incorrect transparent listener")
		}
		parsed, err := listener.ParseListener(mapping)
		if err != nil {
			t.Fatal(err)
		}
		// Constructor validation only. Tests must not bind sockets or modify networking.
		addresses[parsed.RawAddress()] = true
	}
	if !addresses["127.0.0.1:17893"] || !addresses["[::1]:17893"] {
		t.Fatal("missing loopback listener family")
	}
}

func TestImportedProfileCannotOverrideSystemIngress(t *testing.T) {
	profile, err := prepareProfile([]byte(sampleProfile+`
allow-lan: true
tproxy-port: 9999
mixed-port: 7890
external-controller: 0.0.0.0:9090
listeners:
  - {name: untrusted, type: mixed, listen: 0.0.0.0, port: 7890}
tun: {enable: true, auto-route: true}
dns: {enable: true, listen: 0.0.0.0:53}
`), false)
	if err != nil {
		t.Fatal(err)
	}
	var values map[string]any
	if err := yaml.Unmarshal(profile, &values); err != nil {
		t.Fatal(err)
	}
	for _, key := range []string{"tproxy-port", "mixed-port", "external-controller", "tun", "dns"} {
		if _, exists := values[key]; exists {
			t.Fatalf("retained system-controlled key: %s", key)
		}
	}
	if values["allow-lan"] != false || strings.Contains(string(profile), "untrusted") {
		t.Fatal("retained imported ingress configuration")
	}
}

func TestSubscriptionUsesSameFixedListeners(t *testing.T) {
	profile, err := prepareProfile([]byte("socks5://192.0.2.1:1080#example"), true)
	if err != nil {
		t.Fatal(err)
	}
	var values struct {
		Listeners []map[string]any `yaml:"listeners"`
	}
	if err := yaml.Unmarshal(profile, &values); err != nil {
		t.Fatal(err)
	}
	if len(values.Listeners) != 2 {
		t.Fatal("subscription omitted fixed listeners")
	}
}
