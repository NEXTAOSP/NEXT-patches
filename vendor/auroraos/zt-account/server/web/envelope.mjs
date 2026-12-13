// SPDX-License-Identifier: Apache-2.0
// Protocol v1 envelope helpers shared by the Aurora ZeroTier Account web page
// and the Node-based host test. The same wire format is implemented by the
// Android app and the Go server.

const PROTOCOL = 1;
const ALG = "RSA-OAEP-256+A256GCM";
const RESPONSE_AAD = "aurora-zt-account-response-v1";
const encoder = new TextEncoder();
const decoder = new TextDecoder();

function bytesToBase64(bytes) {
  let binary = "";
  for (let index = 0; index < bytes.length; index += 1) {
    binary += String.fromCharCode(bytes[index]);
  }
  return btoa(binary);
}

function base64ToBytes(value) {
  const binary = atob(value);
  const bytes = new Uint8Array(binary.length);
  for (let index = 0; index < binary.length; index += 1) {
    bytes[index] = binary.charCodeAt(index);
  }
  return bytes;
}

export function b64encode(buffer) {
  return bytesToBase64(new Uint8Array(buffer));
}

export function b64decode(value) {
  return base64ToBytes(value);
}

export function randomHex(bytes = 16) {
  const data = crypto.getRandomValues(new Uint8Array(bytes));
  let text = "";
  for (const value of data) {
    text += value.toString(16).padStart(2, "0");
  }
  return text;
}

export async function generateClientKey() {
  return crypto.subtle.generateKey(
    {
      name: "RSA-OAEP",
      modulusLength: 2048,
      publicExponent: new Uint8Array([1, 0, 1]),
      hash: "SHA-256",
    },
    true,
    ["encrypt", "decrypt"],
  );
}

export async function importEnvelopeKey(encoded) {
  return crypto.subtle.importKey(
    "spki",
    b64decode(encoded),
    { name: "RSA-OAEP", hash: "SHA-256" },
    false,
    ["encrypt"],
  );
}

export async function importSigningKey(encoded) {
  return crypto.subtle.importKey(
    "spki",
    b64decode(encoded),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["verify"],
  );
}

export async function sealRequest(payload, serverEnvelopeKey, clientKeyPair) {
  const clientKey = b64encode(await crypto.subtle.exportKey("spki", clientKeyPair.publicKey));
  const aesKey = await crypto.subtle.generateKey({ name: "AES-GCM", length: 256 }, true, [
    "encrypt",
  ]);
  const rawKey = await crypto.subtle.exportKey("raw", aesKey);
  const wrappedKey = await crypto.subtle.encrypt({ name: "RSA-OAEP" }, serverEnvelopeKey, rawKey);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const aad = encoder.encode(`v=${PROTOCOL}|alg=${ALG}|client_key=${clientKey}`);
  const plaintext = encoder.encode(JSON.stringify(payload));
  const ciphertext = await crypto.subtle.encrypt(
    { name: "AES-GCM", iv, additionalData: aad, tagLength: 128 },
    aesKey,
    plaintext,
  );
  return {
    v: PROTOCOL,
    alg: ALG,
    client_key: clientKey,
    wrapped_key: b64encode(wrappedKey),
    iv: b64encode(iv),
    ciphertext: b64encode(ciphertext),
  };
}

export async function openResponse(envelope, serverSigningKey, clientKeyPair) {
  if (!envelope || envelope.v !== PROTOCOL || typeof envelope.signature !== "string") {
    throw new Error("bad_response");
  }
  const canonical = `${envelope.v}|${envelope.wrapped_key}|${envelope.iv}|${envelope.ciphertext}`;
  const valid = await crypto.subtle.verify(
    { name: "RSASSA-PKCS1-v1_5" },
    serverSigningKey,
    b64decode(envelope.signature),
    encoder.encode(canonical),
  );
  if (!valid) {
    throw new Error("bad_signature");
  }
  const rawKey = await crypto.subtle.decrypt(
    { name: "RSA-OAEP" },
    clientKeyPair.privateKey,
    b64decode(envelope.wrapped_key),
  );
  const aesKey = await crypto.subtle.importKey("raw", rawKey, { name: "AES-GCM" }, false, [
    "decrypt",
  ]);
  const plaintext = await crypto.subtle.decrypt(
    {
      name: "AES-GCM",
      iv: b64decode(envelope.iv),
      additionalData: encoder.encode(RESPONSE_AAD),
      tagLength: 128,
    },
    aesKey,
    b64decode(envelope.ciphertext),
  );
  return JSON.parse(decoder.decode(plaintext));
}
