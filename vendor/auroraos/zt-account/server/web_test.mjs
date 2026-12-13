// SPDX-License-Identifier: Apache-2.0
// Host-side check for the browser envelope implementation. Uses only WebCrypto
// and the same module the web page loads.
import assert from "node:assert/strict";
import {
  b64decode,
  b64encode,
  generateClientKey,
  importEnvelopeKey,
  importSigningKey,
  openResponse,
  sealRequest,
} from "./web/envelope.mjs";

const encoder = new TextEncoder();
const decoder = new TextDecoder();

async function serverKeys() {
  const envelope = await crypto.subtle.generateKey(
    { name: "RSA-OAEP", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" },
    true,
    ["encrypt", "decrypt"],
  );
  const signing = await crypto.subtle.generateKey(
    { name: "RSASSA-PKCS1-v1_5", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" },
    true,
    ["sign", "verify"],
  );
  return {
    envelope,
    signing,
    envelopePublic: b64encode(await crypto.subtle.exportKey("spki", envelope.publicKey)),
    signingPublic: b64encode(await crypto.subtle.exportKey("spki", signing.publicKey)),
  };
}

async function decryptRequest(envelope, server) {
  const rawKey = await crypto.subtle.decrypt(
    { name: "RSA-OAEP" },
    server.envelope.privateKey,
    b64decode(envelope.wrapped_key),
  );
  const aesKey = await crypto.subtle.importKey("raw", rawKey, { name: "AES-GCM" }, false, ["decrypt"]);
  const aad = encoder.encode(`v=1|alg=RSA-OAEP-256+A256GCM|client_key=${envelope.client_key}`);
  const plaintext = await crypto.subtle.decrypt(
    { name: "AES-GCM", iv: b64decode(envelope.iv), additionalData: aad, tagLength: 128 },
    aesKey,
    b64decode(envelope.ciphertext),
  );
  return decoder.decode(plaintext);
}

async function encryptResponse(payload, clientKey, server) {
  const aesKey = await crypto.subtle.generateKey({ name: "AES-GCM", length: 256 }, true, ["encrypt"]);
  const rawKey = await crypto.subtle.exportKey("raw", aesKey);
  const clientPublic = await crypto.subtle.importKey(
    "spki",
    b64decode(clientKey),
    { name: "RSA-OAEP", hash: "SHA-256" },
    false,
    ["encrypt"],
  );
  const wrapped = await crypto.subtle.encrypt({ name: "RSA-OAEP" }, clientPublic, rawKey);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const plaintext = encoder.encode(JSON.stringify(payload));
  const ciphertext = await crypto.subtle.encrypt(
    { name: "AES-GCM", iv, additionalData: encoder.encode("aurora-zt-account-response-v1"), tagLength: 128 },
    aesKey,
    plaintext,
  );
  const envelope = {
    v: 1,
    alg: "RSA-OAEP-256+A256GCM",
    client_key: "",
    wrapped_key: b64encode(wrapped),
    iv: b64encode(iv),
    ciphertext: b64encode(ciphertext),
  };
  const canonical = `${envelope.v}|${envelope.wrapped_key}|${envelope.iv}|${envelope.ciphertext}`;
  const signature = await crypto.subtle.sign(
    { name: "RSASSA-PKCS1-v1_5" },
    server.signing.privateKey,
    encoder.encode(canonical),
  );
  envelope.signature = b64encode(signature);
  return envelope;
}

const server = await serverKeys();
const client = await generateClientKey();
const serverEnvelopeKey = await importEnvelopeKey(server.envelopePublic);
const serverSigningKey = await importSigningKey(server.signingPublic);

const request = {
  op: "lookup",
  ts: Math.floor(Date.now() / 1000),
  nonce: "00112233445566778899aabbccddeeff",
  imei: "123456789012345",
  serial: "SN-TEST",
};
const envelope = await sealRequest(request, serverEnvelopeKey, client);
const decrypted = JSON.parse(await decryptRequest(envelope, server));
assert.equal(decrypted.op, "lookup");
assert.equal(decrypted.imei, request.imei);

const response = await encryptResponse(
  { ok: true, result: { status: "registered", zerotier: { network_id: "0123456789abcdef" } } },
  envelope.client_key,
  server,
);
const opened = await openResponse(response, serverSigningKey, client);
assert.equal(opened.ok, true);
assert.equal(opened.result.status, "registered");

const tamperedSignature = { ...response, signature: response.signature.slice(0, -4) + "AAAA" };
await assert.rejects(() => openResponse(tamperedSignature, serverSigningKey, client));

const tamperedCiphertext = {
  ...response,
  ciphertext: b64encode(new Uint8Array([1, 2, 3, 4])),
};
await assert.rejects(() => openResponse(tamperedCiphertext, serverSigningKey, client));

console.log("web envelope tests passed");
