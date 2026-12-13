// SPDX-License-Identifier: Apache-2.0
package policy

import (
	"encoding/json"
	"net/netip"
	"strings"
	"testing"
)

func testRoutingOptions() routingOptions {
	return routingOptions{CoreUID: 1066, ExemptUIDs: []int{10123}, ApplicationUIDs: []int{10001, 10002, 10003, 10123}, Bypass: []netip.Prefix{netip.MustParsePrefix("10.147.17.0/24"), netip.MustParsePrefix("fd00:1234::/64")}, Table: 19001, Priority: 9001}
}

func decodePlan(t *testing.T, raw string, options routingOptions) routingPlan {
	t.Helper()
	result, err := buildRoutingPlan([]byte(raw), options)
	if err != nil {
		t.Fatal(err)
	}
	var plan routingPlan
	if err := json.Unmarshal(result, &plan); err != nil {
		t.Fatal(err)
	}
	return plan
}

func TestRoutingUIDActionsAndFamilyIsolation(t *testing.T) {
	plan := decodePlan(t, `{"version":1,"mode":"default-direct","rules":[{"uid":10001,"action":"proxy"},{"uid":10002,"action":"direct"},{"uid":10003,"action":"block"}]}`, testRoutingOptions())
	if len(plan.Families) != 2 {
		t.Fatal("both families required")
	}
	for _, family := range plan.Families {
		mark := "-m owner --uid-owner 10001 -p tcp -j MARK --set-xmark " + proxyMark
		if !strings.Contains(family.Mangle, mark) {
			t.Fatal("missing selected UID mark")
		}
		for _, uid := range []string{"10002", "10003", "10123", "1066"} {
			if strings.Contains(family.Mangle, "--uid-owner "+uid+" -p tcp -j MARK") {
				t.Fatal("marked exempt UID", uid)
			}
		}
		if !strings.Contains(family.Filter, "--uid-owner 10003 -j REJECT") || strings.Contains(family.Filter, "--uid-owner 10002") {
			t.Fatal("incorrect blocking policy")
		}
		for _, protocol := range []string{"tcp", "udp"} {
			if !strings.Contains(family.Mangle, "-i lo -m mark --mark "+proxyMark+" -p "+protocol+" -j TPROXY") {
				t.Fatal("TPROXY must require loopback and owned mark")
			}
		}
		if strings.Contains(family.Mangle, "--set-mark ") {
			t.Fatal("must preserve netd fwmark bits")
		}
		if family.Family == 4 {
			if !strings.Contains(family.Mangle, "10.147.17.0/24") || strings.Contains(family.Mangle, "fd00:1234") {
				t.Fatal("IPv4 bypass mismatch")
			}
		} else if !strings.Contains(family.Mangle, "fd00:1234::/64") || strings.Contains(family.Mangle, "10.147.17") {
			t.Fatal("IPv6 bypass mismatch")
		}
		if len(family.SetupRoute) != 2 || family.SetupRoute[0][1] != "route" || family.SetupRoute[1][1] != "rule" {
			t.Fatal("install route before selector")
		}
		if family.RemoveRoute[0][1] != "rule" || family.RemoveRoute[1][1] != "route" {
			t.Fatal("remove selector before route")
		}
		if family.Attach[len(family.Attach)-1][3] != "OUTPUT" || family.Detach[0][3] != "OUTPUT" {
			t.Fatal("activate output last, deactivate output first")
		}
	}
}

func TestDefaultProxyUsesOnlyResolvedApps(t *testing.T) {
	plan := decodePlan(t, `{"version":1,"mode":"default-proxy","rules":[{"uid":10002,"action":"direct"}]}`, testRoutingOptions())
	for _, family := range plan.Families {
		for _, uid := range []string{"10001", "10003"} {
			if !strings.Contains(family.Mangle, "--uid-owner "+uid+" -p tcp -j MARK") {
				t.Fatal("default application not selected", uid)
			}
		}
		for _, uid := range []string{"10002", "10123", "1066"} {
			if strings.Contains(family.Mangle, "--uid-owner "+uid+" -p tcp -j MARK") {
				t.Fatal("default selected exempt UID", uid)
			}
		}
		if strings.Contains(family.Mangle, "--uid-owner 0-") {
			t.Fatal("must not proxy system UIDs")
		}
	}
}

func TestMultiuserUIDIsRetained(t *testing.T) {
	options := testRoutingOptions()
	options.ApplicationUIDs = []int{1010001}
	plan := decodePlan(t, `{"version":1,"mode":"default-proxy","rules":[]}`, options)
	if !strings.Contains(plan.Families[0].Mangle, "--uid-owner 1010001 -p tcp") {
		t.Fatal("lost Android user component")
	}
}

func TestRejectUnsafeRoutingOptions(t *testing.T) {
	raw := []byte(`{"version":1,"mode":"default-direct","rules":[]}`)
	cases := []routingOptions{}
	for _, table := range []int{0, 253, 254, 255} {
		o := testRoutingOptions()
		o.Table = table
		cases = append(cases, o)
	}
	for _, priority := range []int{0, 10000, 13000} {
		o := testRoutingOptions()
		o.Priority = priority
		cases = append(cases, o)
	}
	o := testRoutingOptions()
	o.CoreUID = 0
	cases = append(cases, o)
	o = testRoutingOptions()
	o.ApplicationUIDs = []int{1000}
	cases = append(cases, o)
	o = testRoutingOptions()
	o.ApplicationUIDs = []int{10001, 10001}
	cases = append(cases, o)
	o = testRoutingOptions()
	o.Bypass = []netip.Prefix{{}}
	cases = append(cases, o)
	for _, options := range cases {
		if _, err := buildRoutingPlan(raw, options); err == nil {
			t.Fatal("accepted invalid options", options)
		}
	}
}

func TestRejectCoreLoopsSystemAndUnknownPolicies(t *testing.T) {
	for _, raw := range []string{
		`{"version":1,"mode":"default-direct","rules":[{"uid":1066,"action":"proxy"}]}`,
		`{"version":1,"mode":"default-direct","rules":[{"uid":10123,"action":"block"}]}`,
		`{"version":1,"mode":"default-direct","rules":[{"uid":1000,"action":"proxy"}]}`,
		`{"version":1,"mode":"default-direct","rules":[{"uid":99001,"action":"proxy"}]}`,
		`{"version":1,"mode":"default-direct","rulez":[]}`,
		`{"version":1,"mode":"default-direct","rules":[{"uid":10001,"action":"proxxy"}]}`,
	} {
		if _, err := buildRoutingPlan([]byte(raw), testRoutingOptions()); err == nil {
			t.Fatal("accepted unsafe policy")
		}
	}
	o := testRoutingOptions()
	o.ApplicationUIDs = nil
	if _, err := buildRoutingPlan([]byte(`{"version":1,"mode":"default-proxy","rules":[]}`), o); err == nil {
		t.Fatal("default proxy without package resolution")
	}
}

func TestLabelsNeverEnterNetfilter(t *testing.T) {
	plan := decodePlan(t, `{"version":1,"mode":"default-direct","rules":[{"uid":10001,"action":"proxy","label":"app; touch /tmp/owned"}]}`, testRoutingOptions())
	result, _ := json.Marshal(plan)
	if strings.Contains(string(result), "touch") || strings.Contains(string(result), "owned") {
		t.Fatal("policy labels must not enter networking commands")
	}
}
