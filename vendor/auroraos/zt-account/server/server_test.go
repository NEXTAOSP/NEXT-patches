// SPDX-License-Identifier: Apache-2.0
package main

import (
	"bytes"
	"crypto/rand"
	"crypto/rsa"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/http/cookiejar"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

type testClient struct {
	t     *testing.T
	base  string
	priv  *rsa.PrivateKey
	pub   string
	http  *http.Client
	nonce int
}

func newTestClient(t *testing.T, base string) *testClient {
	t.Helper()
	priv, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatal(err)
	}
	pub, err := publicKeyBase64(&priv.PublicKey)
	if err != nil {
		t.Fatal(err)
	}
	jar, _ := cookiejar.New(nil)
	return &testClient{
		t:    t,
		base: base,
		priv: priv,
		pub:  pub,
		http: &http.Client{Jar: jar, Timeout: 10 * time.Second},
	}
}

func (c *testClient) payload(op string, fields map[string]any) []byte {
	c.nonce++
	nonce := make([]byte, 16)
	if _, err := rand.Read(nonce); err != nil {
		c.t.Fatal(err)
	}
	payload := map[string]any{
		"op":    op,
		"ts":    time.Now().Unix(),
		"nonce": hex.EncodeToString(nonce),
	}
	for key, value := range fields {
		payload[key] = value
	}
	data, err := json.Marshal(payload)
	if err != nil {
		c.t.Fatal(err)
	}
	return data
}

func (c *testClient) seal(payload []byte, server *Server) *Envelope {
	c.t.Helper()
	envelope, err := sealRequest(c.priv, server.keys.EnvelopePublicKey, payload)
	if err != nil {
		c.t.Fatal(err)
	}
	return envelope
}

func (c *testClient) post(envelope *Envelope) *http.Response {
	c.t.Helper()
	body, err := json.Marshal(envelope)
	if err != nil {
		c.t.Fatal(err)
	}
	request, err := http.NewRequest(http.MethodPost, c.base+"/api/v1/rpc", bytes.NewReader(body))
	if err != nil {
		c.t.Fatal(err)
	}
	request.Header.Set("Content-Type", "application/json")
	response, err := c.http.Do(request)
	if err != nil {
		c.t.Fatal(err)
	}
	return response
}

func (c *testClient) rpc(op string, fields map[string]any, server *Server) map[string]any {
	c.t.Helper()
	envelope := c.seal(c.payload(op, fields), server)
	response := c.post(envelope)
	defer response.Body.Close()
	body, err := io.ReadAll(response.Body)
	if err != nil {
		c.t.Fatal(err)
	}
	if response.StatusCode != http.StatusOK {
		c.t.Fatalf("%s: HTTP %d: %s", op, response.StatusCode, body)
	}
	var sealed Envelope
	if err := json.Unmarshal(body, &sealed); err != nil {
		c.t.Fatal(err)
	}
	plaintext, err := openResponse(&sealed, c.priv, server.keys.SigningPublicKey)
	if err != nil {
		c.t.Fatal(err)
	}
	var result map[string]any
	if err := json.Unmarshal(plaintext, &result); err != nil {
		c.t.Fatal(err)
	}
	if result["ok"] != true {
		c.t.Fatalf("%s: %v", op, result["error"])
	}
	value, ok := result["result"].(map[string]any)
	if !ok {
		c.t.Fatalf("%s: missing result", op)
	}
	return value
}

func (c *testClient) rpcError(op string, fields map[string]any, server *Server) string {
	c.t.Helper()
	envelope := c.seal(c.payload(op, fields), server)
	response := c.post(envelope)
	defer response.Body.Close()
	body, _ := io.ReadAll(response.Body)
	if response.StatusCode != http.StatusOK {
		c.t.Fatalf("%s: HTTP %d", op, response.StatusCode)
	}
	var sealed Envelope
	if err := json.Unmarshal(body, &sealed); err != nil {
		c.t.Fatal(err)
	}
	plaintext, err := openResponse(&sealed, c.priv, server.keys.SigningPublicKey)
	if err != nil {
		c.t.Fatal(err)
	}
	var result map[string]any
	if err := json.Unmarshal(plaintext, &result); err != nil {
		c.t.Fatal(err)
	}
	if result["ok"] == true {
		c.t.Fatalf("%s: expected an error", op)
	}
	return result["error"].(string)
}

func testServer(t *testing.T) (*Server, *Store, *httptest.Server) {
	t.Helper()
	root := t.TempDir()
	store, err := OpenStore(root)
	if err != nil {
		t.Fatal(err)
	}
	envelopeKey, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatal(err)
	}
	signingKey, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatal(err)
	}
	envelopePublic, err := publicKeyBase64(&envelopeKey.PublicKey)
	if err != nil {
		t.Fatal(err)
	}
	signingPublic, err := publicKeyBase64(&signingKey.PublicKey)
	if err != nil {
		t.Fatal(err)
	}
	keys := &ServerKeys{
		Envelope:          envelopeKey,
		Signing:           signingKey,
		EnvelopePublic:    envelopePublic,
		SigningPublic:     signingPublic,
		EnvelopePublicKey: &envelopeKey.PublicKey,
		SigningPublicKey:  &signingKey.PublicKey,
		KeyID:             "test",
	}
	server := NewServer(store, keys, "test", "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff")
	server.limiter = newRateLimiter(100_000, 100_000)
	server.authLimiter = newRateLimiter(100_000, 100_000)
	httpServer := httptest.NewServer(server.Handler())
	t.Cleanup(httpServer.Close)
	return server, store, httpServer
}

func testConfig() map[string]any {
	return map[string]any{
		"network_id":   "0123456789abcdef",
		"node_id":      "0123456789",
		"identity":     base64.StdEncoding.EncodeToString(bytes.Repeat([]byte("Z"), 270)),
		"allow_global": false,
	}
}

func registerFirstDevice(t *testing.T, client *testClient, server *Server, username, imei, serial string) map[string]any {
	t.Helper()
	return client.rpc("register", map[string]any{
		"username":          username,
		"password":          "correct horse battery",
		"imei":              imei,
		"serial":            serial,
		"device_name":       "Test phone",
		"device_public_key": client.pub,
		"zerotier":          testConfig(),
	}, server)
}

func TestRegisterLookupAndRekey(t *testing.T) {
	server, store, httpServer := testServer(t)
	client := newTestClient(t, httpServer.URL)
	imei, serial := "123456789012345", "SN-TEST-0001"

	lookup := client.rpc("lookup", map[string]any{
		"imei": imei, "serial": serial, "device_public_key": client.pub,
	}, server)
	if lookup["status"] != "unregistered" {
		t.Fatalf("expected unregistered, got %v", lookup["status"])
	}

	registered := registerFirstDevice(t, client, server, "alice", imei, serial)
	if registered["status"] != "registered" {
		t.Fatalf("register status: %v", registered["status"])
	}
	if registered["session"] == nil || registered["session"] == "" {
		t.Fatal("missing session")
	}

	lookup = client.rpc("lookup", map[string]any{
		"imei": imei, "serial": serial, "device_public_key": client.pub,
	}, server)
	if lookup["status"] != "registered" {
		t.Fatalf("expected registered, got %v", lookup["status"])
	}
	config, ok := lookup["zerotier"].(map[string]any)
	if !ok || config["network_id"] != "0123456789abcdef" {
		t.Fatalf("unexpected config: %#v", lookup["zerotier"])
	}

	other := newTestClient(t, httpServer.URL)
	lookup = other.rpc("lookup", map[string]any{
		"imei": imei, "serial": serial, "device_public_key": other.pub,
	}, server)
	if lookup["status"] != "registered" {
		t.Fatalf("expected auto-rebind registered, got %v", lookup["status"])
	}
	if _, present := lookup["zerotier"]; !present {
		t.Fatal("auto-rebind did not return a config")
	}

	login := other.rpc("login", map[string]any{
		"username":          "alice",
		"password":          "correct horse battery",
		"imei":              imei,
		"serial":            serial,
		"device_public_key": other.pub,
	}, server)
	if login["status"] != "registered" {
		t.Fatalf("login status: %v", login["status"])
	}
	if _, ok := login["zerotier"].(map[string]any); !ok {
		t.Fatal("login did not return the config")
	}

	lookup = other.rpc("lookup", map[string]any{
		"imei": imei, "serial": serial, "device_public_key": other.pub,
	}, server)
	if lookup["status"] != "registered" {
		t.Fatalf("new key should be registered, got %v", lookup["status"])
	}
	lookup = client.rpc("lookup", map[string]any{
		"imei": imei, "serial": serial, "device_public_key": client.pub,
	}, server)
	if lookup["status"] != "registered" {
		t.Fatalf("old key should auto-rebind again, got %v", lookup["status"])
	}

	session := login["session"].(string)
	dashboard := other.rpc("dashboard", map[string]any{"session": session}, server)
	devices, ok := dashboard["devices"].([]any)
	if !ok || len(devices) != 1 {
		t.Fatalf("dashboard devices: %#v", dashboard["devices"])
	}
	device := devices[0].(map[string]any)
	deleted := other.rpc("delete_device", map[string]any{
		"session": session, "device_id": device["id"],
	}, server)
	if deleted["status"] != "deleted" {
		t.Fatalf("delete status: %v", deleted["status"])
	}
	dashboard = other.rpc("dashboard", map[string]any{"session": session}, server)
	if devices, _ := dashboard["devices"].([]any); len(devices) != 0 {
		t.Fatalf("device still present: %#v", devices)
	}

	if data, err := os.ReadFile(filepath.Join(store.root, "state.json")); err == nil {
		text := string(data)
		for _, secret := range []string{imei, serial, "0123456789abcdef", strings.Repeat("Z", 32)} {
			if strings.Contains(text, secret) {
				t.Fatalf("state.json leaked %q", secret)
			}
		}
	} else {
		t.Fatal(err)
	}
}

func TestAccountLimitsAndConflicts(t *testing.T) {
	server, _, httpServer := testServer(t)
	alice := newTestClient(t, httpServer.URL)
	registered := registerFirstDevice(t, alice, server, "alice", "123456789012345", "SN-A")
	session := registered["session"].(string)

	for index := 1; index <= 9; index++ {
		imei := fmt.Sprintf("123456789012%02d", index)
		device := alice.rpc("add_device", map[string]any{
			"session":           session,
			"imei":              imei,
			"serial":            fmt.Sprintf("SN-A-%02d", index),
			"device_name":       fmt.Sprintf("Phone %d", index),
			"device_public_key": alice.pub,
			"zerotier":          testConfig(),
		}, server)
		if device["status"] != "registered" {
			t.Fatalf("add_device %d: %v", index, device["status"])
		}
	}
	if code := alice.rpcError("add_device", map[string]any{
		"session":           session,
		"imei":              "123456789012999",
		"serial":            "SN-A-99",
		"device_name":       "Phone 11",
		"device_public_key": alice.pub,
		"zerotier":          testConfig(),
	}, server); code != "device_limit_reached" {
		t.Fatalf("expected device_limit_reached, got %s", code)
	}

	bob := newTestClient(t, httpServer.URL)
	registerFirstDevice(t, bob, server, "bob", "223456789012345", "SN-B")
	if code := bob.rpcError("register", map[string]any{
		"username":          "alice2",
		"password":          "correct horse battery",
		"imei":              "123456789012345",
		"serial":            "SN-A",
		"device_name":       "Conflict",
		"device_public_key": bob.pub,
		"zerotier":          testConfig(),
	}, server); code != "device_conflict" {
		t.Fatalf("expected device_conflict, got %s", code)
	}
	if code := bob.rpcError("register", map[string]any{
		"username":          "alice",
		"password":          "correct horse battery",
		"imei":              "323456789012345",
		"serial":            "SN-C",
		"device_name":       "Conflict",
		"device_public_key": bob.pub,
		"zerotier":          testConfig(),
	}, server); code != "account_exists" {
		t.Fatalf("expected account_exists, got %s", code)
	}
	if code := bob.rpcError("login", map[string]any{
		"username": "alice", "password": "wrong password",
	}, server); code != "invalid_credentials" {
		t.Fatalf("expected invalid_credentials, got %s", code)
	}
}

func TestWebSessionCookieAndPasswordChange(t *testing.T) {
	server, _, httpServer := testServer(t)
	client := newTestClient(t, httpServer.URL)
	account := client.rpc("register_account", map[string]any{
		"username": "webuser", "password": "first password",
	}, server)
	if account["status"] != "ok" {
		t.Fatalf("register_account: %v", account["status"])
	}
	dashboard := client.rpc("dashboard", map[string]any{}, server)
	if dashboard["devices"] == nil {
		t.Fatal("cookie session not accepted")
	}
	changed := client.rpc("change_password", map[string]any{
		"current_password": "first password",
		"new_password":     "second password",
	}, server)
	if changed["status"] != "ok" {
		t.Fatalf("change_password: %v", changed["status"])
	}
	if code := client.rpcError("login", map[string]any{
		"username": "webuser", "password": "first password",
	}, server); code != "invalid_credentials" {
		t.Fatalf("old password should fail, got %s", code)
	}
	login := client.rpc("login", map[string]any{
		"username": "webuser", "password": "second password",
	}, server)
	if login["status"] != "ok" {
		t.Fatalf("new password login: %v", login["status"])
	}
}

func TestReplayAndTamper(t *testing.T) {
	server, _, httpServer := testServer(t)
	client := newTestClient(t, httpServer.URL)
	payload := client.payload("lookup", map[string]any{
		"imei": "123456789012345", "serial": "SN-T", "device_public_key": client.pub,
	})
	envelope := client.seal(payload, server)
	response := client.post(envelope)
	response.Body.Close()
	if response.StatusCode != http.StatusOK {
		t.Fatalf("first request: %d", response.StatusCode)
	}
	replay := client.post(envelope)
	body, _ := io.ReadAll(replay.Body)
	replay.Body.Close()
	var sealed Envelope
	if err := json.Unmarshal(body, &sealed); err != nil {
		t.Fatal(err)
	}
	plaintext, err := openResponse(&sealed, client.priv, server.keys.SigningPublicKey)
	if err != nil {
		t.Fatal(err)
	}
	var result map[string]any
	_ = json.Unmarshal(plaintext, &result)
	if result["error"] != "duplicate_request" {
		t.Fatalf("expected duplicate_request, got %v", result["error"])
	}

	tampered := *envelope
	raw, _ := base64.StdEncoding.DecodeString(tampered.Ciphertext)
	raw[0] ^= 0x01
	tampered.Ciphertext = base64.StdEncoding.EncodeToString(raw)
	request, _ := http.NewRequest(http.MethodPost, httpServer.URL+"/api/v1/rpc",
		strings.NewReader(mustJSON(t, &tampered)))
	request.Header.Set("Content-Type", "application/json")
	response, err = http.DefaultClient.Do(request)
	if err != nil {
		t.Fatal(err)
	}
	response.Body.Close()
	if response.StatusCode != http.StatusBadRequest {
		t.Fatalf("tampered request: HTTP %d", response.StatusCode)
	}

	sealedResponse, err := server.keys.SealResponse(&client.priv.PublicKey, []byte(`{"ok":true}`), envelopeAlgOAEP)
	if err != nil {
		t.Fatal(err)
	}
	signature, _ := base64.StdEncoding.DecodeString(sealedResponse.Signature)
	signature[0] ^= 0x01
	sealedResponse.Signature = base64.StdEncoding.EncodeToString(signature)
	if _, err := openResponse(sealedResponse, client.priv, server.keys.SigningPublicKey); err == nil {
		t.Fatal("tampered signature accepted")
	}
}

func TestOriginRejected(t *testing.T) {
	server, _, httpServer := testServer(t)
	client := newTestClient(t, httpServer.URL)
	envelope := client.seal(client.payload("lookup", map[string]any{}), server)
	body := mustJSON(t, envelope)
	request, _ := http.NewRequest(http.MethodPost, httpServer.URL+"/api/v1/rpc", strings.NewReader(body))
	request.Header.Set("Content-Type", "application/json")
	request.Header.Set("Origin", "https://evil.example")
	response, err := http.DefaultClient.Do(request)
	if err != nil {
		t.Fatal(err)
	}
	defer response.Body.Close()
	if response.StatusCode != http.StatusForbidden {
		t.Fatalf("expected 403, got %d", response.StatusCode)
	}
}

func TestStateFilePermissions(t *testing.T) {
	_, store, _ := testServer(t)
	info, err := os.Stat(filepath.Join(store.root, "state.json"))
	if err != nil {
		t.Fatal(err)
	}
	if info.Mode().Perm() != 0o600 {
		t.Fatalf("state.json mode = %o", info.Mode().Perm())
	}
	for _, name := range []string{"pepper", "vault.key"} {
		info, err := os.Stat(filepath.Join(store.root, "keys", name))
		if err != nil {
			t.Fatal(err)
		}
		if info.Mode().Perm() != 0o600 {
			t.Fatalf("%s mode = %o", name, info.Mode().Perm())
		}
	}
}

func TestKeysEndpoint(t *testing.T) {
	server, _, httpServer := testServer(t)
	response, err := http.Get(httpServer.URL + "/api/v1/keys")
	if err != nil {
		t.Fatal(err)
	}
	defer response.Body.Close()
	var payload map[string]any
	if err := json.NewDecoder(response.Body).Decode(&payload); err != nil {
		t.Fatal(err)
	}
	if payload["envelope_key"] != server.keys.EnvelopePublic {
		t.Fatal("wrong envelope key")
	}
	if payload["tls_fingerprint"] == "" {
		t.Fatal("missing TLS fingerprint")
	}
	if payload["max_devices"] != float64(maxAccountDevices) {
		t.Fatalf("max devices: %v", payload["max_devices"])
	}
}

func TestPasswordHashIsSalted(t *testing.T) {
	_, store, _ := testServer(t)
	password := "a password with enough length"
	saltOne, hashOne, err := hashPassword(password)
	if err != nil {
		t.Fatal(err)
	}
	saltTwo, hashTwo, err := hashPassword(password)
	if err != nil {
		t.Fatal(err)
	}
	if bytes.Equal(saltOne, saltTwo) || bytes.Equal(hashOne, hashTwo) {
		t.Fatal("password hashes are not salted")
	}
	_ = store
}

func mustJSON(t *testing.T, value any) string {
	t.Helper()
	data, err := json.Marshal(value)
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

func TestNonceCacheRejectsDuplicate(t *testing.T) {
	cache := newNonceCache()
	if !cache.accept("00112233445566778899aabbccddeeff", 100) {
		t.Fatal("first nonce rejected")
	}
	if cache.accept("00112233445566778899aabbccddeeff", 101) {
		t.Fatal("duplicate nonce accepted")
	}
	if !cache.accept("ffeeddccbbaa99887766554433221100", 102) {
		t.Fatal("second nonce rejected")
	}
}

func TestDisplayURL(t *testing.T) {
	if got := displayURL("https", "10.0.0.1", 8443); got != "https://10.0.0.1:8443" {
		t.Fatal(got)
	}
	if got := displayURL("https", "fd00::1", 443); got != "https://[fd00::1]" {
		t.Fatal(got)
	}
	if got := displayURL("http", "127.0.0.1", 80); got != "http://127.0.0.1" {
		t.Fatal(got)
	}
}

func TestStorePersistence(t *testing.T) {
	root := t.TempDir()
	store, err := OpenStore(root)
	if err != nil {
		t.Fatal(err)
	}
	tagIMEI, tagSerial := store.tags("123456789012345", "SN-PERSIST")
	account, device, err := store.CreateAccountWithDevice(
		"persist", "a long enough password", tagIMEI, tagSerial, "Persisted phone",
		"public-key", &ZeroTierConfig{
			NetworkID: "0123456789abcdef",
			NodeID:    "0123456789",
			Identity:  base64.StdEncoding.EncodeToString(bytes.Repeat([]byte("Q"), 270)),
		})
	if err != nil {
		t.Fatal(err)
	}
	token, err := store.CreateSession(account.ID, "app")
	if err != nil {
		t.Fatal(err)
	}

	reopened, err := OpenStore(root)
	if err != nil {
		t.Fatal(err)
	}
	reopenedAccount, reopenedDevice := reopened.LookupDevice(tagIMEI, tagSerial)
	if reopenedAccount == nil || reopenedDevice == nil || reopenedDevice.ID != device.ID {
		t.Fatal("device did not survive reopen")
	}
	config, err := reopened.DeviceConfig(reopenedDevice)
	if err != nil {
		t.Fatal(err)
	}
	if config.NetworkID != "0123456789abcdef" {
		t.Fatalf("network id: %s", config.NetworkID)
	}
	if _, err := reopened.SessionAccount(token); err != nil {
		t.Fatal("session did not survive reopen")
	}
	if _, err := reopened.Authenticate("persist", "a long enough password"); err != nil {
		t.Fatal("password did not survive reopen")
	}
}

func TestPKCS1Envelope(t *testing.T) {
	server, _, httpServer := testServer(t)
	client := newTestClient(t, httpServer.URL)
	envelope, err := sealRequestWithAlg(
		client.priv,
		server.keys.EnvelopePublicKey,
		client.payload("lookup", map[string]any{
			"imei": "123456789012345", "serial": "SN-PKCS1", "device_public_key": client.pub,
		}),
		envelopeAlgPKCS1,
	)
	if err != nil {
		t.Fatal(err)
	}
	response := client.post(envelope)
	defer response.Body.Close()
	body, _ := io.ReadAll(response.Body)
	if response.StatusCode != http.StatusOK {
		t.Fatalf("HTTP %d: %s", response.StatusCode, body)
	}
	var sealed Envelope
	if err := json.Unmarshal(body, &sealed); err != nil {
		t.Fatal(err)
	}
	if sealed.Alg != envelopeAlgPKCS1 {
		t.Fatalf("response alg = %s", sealed.Alg)
	}
	plaintext, err := openResponse(&sealed, client.priv, server.keys.SigningPublicKey)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(plaintext), "unregistered") {
		t.Fatalf("unexpected response: %s", plaintext)
	}
}
