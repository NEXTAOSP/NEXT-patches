// SPDX-License-Identifier: Apache-2.0
package v2raypreview

import "testing"

func TestInspectsSupportedOutboundAndListsUnsupported(t *testing.T) {
	preview, err := Inspect([]byte(`{
          "inbounds": [{"protocol":"socks","port":1080}],
          "outbounds": [
            {"protocol":"vmess","tag":"node","settings":{"vnext":[{"address":"192.0.2.1","port":443}]}},
            {"protocol":"freedom","tag":"direct"}
          ],
          "routing": {"domainStrategy":"AsIs"},
          "unknownFeature": {}
        }`))
	if err != nil {
		t.Fatal(err)
	}
	if preview.SupportedOutbounds != 1 || preview.OutboundNames[0] != "node" {
		t.Fatalf("supported outbounds: %+v", preview)
	}
	joined := stringsJoin(preview.UnsupportedFields)
	for _, field := range []string{"inbounds", "routing", "unknownFeature", "outbounds.direct.protocol"} {
		if !contains(preview.UnsupportedFields, field) {
			t.Fatalf("missing %s in %s", field, joined)
		}
	}
}

func TestRejectsDocumentWithoutSupportedOutbound(t *testing.T) {
	if _, err := Inspect([]byte(`{"outbounds":[{"protocol":"freedom"}]}`)); err == nil {
		t.Fatal("expected rejection")
	}
}

func stringsJoin(values []string) string {
	result := ""
	for i, value := range values {
		if i > 0 {
			result += ","
		}
		result += value
	}
	return result
}

func contains(values []string, wanted string) bool {
	for _, value := range values {
		if value == wanted {
			return true
		}
	}
	return false
}
