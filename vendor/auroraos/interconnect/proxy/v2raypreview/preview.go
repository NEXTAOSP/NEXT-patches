// SPDX-License-Identifier: Apache-2.0
// Package v2raypreview inspects a V2Ray/Xray JSON document without claiming full import support.
package v2raypreview

import (
	"encoding/json"
	"errors"
	"fmt"
	"sort"
	"strings"
)

const maxDocument = 4 * 1024 * 1024

var knownRoot = []string{
	"log", "api", "dns", "stats", "policy", "routing", "inbounds", "outbounds",
	"transport", "reverse", "observatory", "burstObservatory", "metrics", "fakeDns",
}

var supportedProtocols = map[string]bool{
	"vmess": true, "vless": true, "trojan": true, "shadowsocks": true,
}

type Preview struct {
	SupportedOutbounds int      `json:"supported_outbounds"`
	UnsupportedFields  []string `json:"unsupported_fields"`
	OutboundNames      []string `json:"outbound_names"`
	Notes              []string `json:"notes"`
}

func Inspect(raw []byte) (Preview, error) {
	var preview Preview
	if len(raw) == 0 || len(raw) > maxDocument {
		return preview, errors.New("invalid V2Ray JSON size")
	}
	var document map[string]json.RawMessage
	if err := json.Unmarshal(raw, &document); err != nil {
		return preview, errors.New("invalid V2Ray JSON object")
	}
	known := map[string]bool{}
	for _, key := range knownRoot {
		known[key] = true
	}
	for key := range document {
		if !known[key] {
			preview.UnsupportedFields = append(preview.UnsupportedFields, key)
		}
	}
	for _, key := range []string{"inbounds", "routing", "dns", "api", "stats", "policy", "transport", "reverse", "observatory", "burstObservatory", "metrics", "fakeDns", "log"} {
		if _, ok := document[key]; ok && key != "outbounds" {
			preview.UnsupportedFields = append(preview.UnsupportedFields, key)
		}
	}
	preview.UnsupportedFields = unique(preview.UnsupportedFields)
	if rawOut, ok := document["outbounds"]; ok {
		var outbounds []map[string]json.RawMessage
		if err := json.Unmarshal(rawOut, &outbounds); err != nil {
			return preview, errors.New("outbounds must be an array of objects")
		}
		for index, outbound := range outbounds {
			protocol := jsonString(outbound["protocol"])
			tag := jsonString(outbound["tag"])
			if tag == "" {
				tag = fmt.Sprintf("outbound-%d", index+1)
			}
			if !supportedProtocols[strings.ToLower(protocol)] {
				preview.UnsupportedFields = append(preview.UnsupportedFields, "outbounds."+tag+".protocol")
				continue
			}
			if _, ok := outbound["streamSettings"]; ok {
				preview.Notes = append(preview.Notes, "Transport details for "+tag+" need the packaged import tool")
			}
			preview.SupportedOutbounds++
			preview.OutboundNames = append(preview.OutboundNames, tag)
		}
	}
	if preview.SupportedOutbounds == 0 {
		return preview, errors.New("no supported VMess, VLESS, Trojan or Shadowsocks outbounds")
	}
	preview.UnsupportedFields = unique(preview.UnsupportedFields)
	preview.Notes = unique(preview.Notes)
	sort.Strings(preview.UnsupportedFields)
	return preview, nil
}

func jsonString(raw json.RawMessage) string {
	var value string
	if json.Unmarshal(raw, &value) != nil {
		return ""
	}
	return value
}

func unique(values []string) []string {
	seen := map[string]bool{}
	var result []string
	for _, value := range values {
		if value == "" || seen[value] {
			continue
		}
		seen[value] = true
		result = append(result, value)
	}
	return result
}
