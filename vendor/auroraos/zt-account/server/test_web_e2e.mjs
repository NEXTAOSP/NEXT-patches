// SPDX-License-Identifier: Apache-2.0
// Optional host integration check: browser envelope code against the real Go
// server. Uses a self-signed certificate, so run only against a local test
// instance:
//   NODE_TLS_REJECT_UNAUTHORIZED=0 node test_web_e2e.mjs https://127.0.0.1:18443
import https from "node:https";
import assert from "node:assert/strict";
import {
  b64encode,
  generateClientKey,
  importEnvelopeKey,
  importSigningKey,
  openResponse,
  randomHex,
  sealRequest,
} from "./web/envelope.mjs";

const baseUrl = process.argv[2] || "https://127.0.0.1:18443";
const target = new URL(baseUrl);
const basePath = target.pathname.replace(/\/$/, "");

function request(method, path, body = null) {
  return new Promise((resolve, reject) => {
    const request = https.request(
      {
        hostname: target.hostname,
        port: target.port || 443,
        path: basePath + path,
        method,
        rejectUnauthorized: false,
        headers: body
          ? { "Content-Type": "application/json", "Content-Length": Buffer.byteLength(body) }
          : {},
      },
      (response) => {
        const chunks = [];
        response.on("data", (chunk) => chunks.push(chunk));
        response.on("end", () => {
          if (response.statusCode < 200 || response.statusCode >= 300) {
            reject(new Error(`HTTP ${response.statusCode}`));
            return;
          }
          resolve(Buffer.concat(chunks));
        });
      },
    );
    request.on("error", reject);
    if (body) request.write(body);
    request.end();
  });
}

const keys = JSON.parse((await request("GET", "/api/v1/keys")).toString("utf8"));
const envelopeKey = await importEnvelopeKey(keys.envelope_key);
const signingKey = await importSigningKey(keys.signing_key);
const client = await generateClientKey();

async function rpc(op, fields = {}, session = "") {
  const payload = { op, ts: Math.floor(Date.now() / 1000), nonce: randomHex(16), ...fields };
  if (session) payload.session = session;
  const sealed = await sealRequest(payload, envelopeKey, client);
  const response = JSON.parse(
    (await request("POST", "/api/v1/rpc", JSON.stringify(sealed))).toString("utf8"),
  );
  const opened = await openResponse(response, signingKey, client);
  if (!opened.ok) throw new Error(opened.error);
  return opened.result;
}

const suffix = randomHex(4);
const username = `e2e_${suffix}`;
const password = "integration password";
const imei = `1234567890${String(Date.now()).slice(-5)}`;
const serial = `SN-E2E-${suffix.toUpperCase()}`;
const identity = b64encode(new Uint8Array(270).fill(0x5a));
const zerotier = {
  network_id: "0123456789abcdef",
  node_id: "0123456789",
  identity,
  allow_global: false,
};

await rpc("register_account", { username, password });
const login = await rpc("login", {
  username,
  password,
  imei,
  serial,
  device_public_key: b64encode(await crypto.subtle.exportKey("spki", client.publicKey)),
});
assert.equal(login.status, "device_unregistered");
assert.ok(login.session);

const added = await rpc(
  "add_device",
  {
    imei,
    serial,
    device_name: "E2E phone",
    device_public_key: b64encode(await crypto.subtle.exportKey("spki", client.publicKey)),
    zerotier,
  },
  login.session,
);
assert.equal(added.status, "registered");

const publicKey = b64encode(await crypto.subtle.exportKey("spki", client.publicKey));
const lookup = await rpc("lookup", { imei, serial, device_public_key: publicKey });
assert.equal(lookup.status, "registered");
assert.equal(lookup.zerotier.network_id, zerotier.network_id);

const other = await generateClientKey();
const otherLookup = await rpc("lookup", {
  imei,
  serial,
  device_public_key: b64encode(await crypto.subtle.exportKey("spki", other.publicKey)),
});
assert.equal(otherLookup.status, "reauth_required");
assert.equal(otherLookup.zerotier, undefined);

const dashboard = await rpc("dashboard", {}, login.session);
assert.equal(dashboard.devices.length, 1);
assert.equal(dashboard.devices[0].network_id, zerotier.network_id);

await rpc("delete_device", { device_id: added.device.id }, login.session);
console.log("web-to-Go end-to-end tests passed");
