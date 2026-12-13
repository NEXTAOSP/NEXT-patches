// SPDX-License-Identifier: Apache-2.0
package main

import (
	"crypto"
	"crypto/aes"
	"crypto/cipher"
	"crypto/rand"
	"crypto/rsa"
	"crypto/sha256"
	"crypto/x509"
	"encoding/base64"
	"encoding/hex"
	"encoding/pem"
	"errors"
	"fmt"
	"os"
	"path/filepath"
)

const (
	protocolVersion  = 1
	envelopeAlgOAEP  = "RSA-OAEP-256+A256GCM"
	envelopeAlgPKCS1 = "RSA-PKCS1v15+A256GCM"
	responseAAD      = "aurora-zt-account-response-v1"
	maxEnvelopeSize  = 128 * 1024
)

// Envelope is both the encrypted request and the encrypted response. The
// signature field is only set on responses.
type Envelope struct {
	V          int    `json:"v"`
	Alg        string `json:"alg"`
	ClientKey  string `json:"client_key"`
	WrappedKey string `json:"wrapped_key"`
	IV         string `json:"iv"`
	Ciphertext string `json:"ciphertext"`
	Signature  string `json:"signature,omitempty"`
}

type ServerKeys struct {
	Envelope          *rsa.PrivateKey
	Signing           *rsa.PrivateKey
	EnvelopePublic    string
	SigningPublic     string
	EnvelopePublicKey *rsa.PublicKey
	SigningPublicKey  *rsa.PublicKey
	KeyID             string
}

func loadOrCreateRSA(path string, bits int) (*rsa.PrivateKey, error) {
	if data, err := os.ReadFile(path); err == nil {
		block, _ := pem.Decode(data)
		if block == nil {
			return nil, fmt.Errorf("%s: invalid PEM", path)
		}
		if key, err := x509.ParsePKCS8PrivateKey(block.Bytes); err == nil {
			if rsaKey, ok := key.(*rsa.PrivateKey); ok {
				return rsaKey, nil
			}
			return nil, fmt.Errorf("%s: not an RSA key", path)
		}
		key, err := x509.ParsePKCS1PrivateKey(block.Bytes)
		if err != nil {
			return nil, fmt.Errorf("%s: %w", path, err)
		}
		return key, nil
	} else if !errors.Is(err, os.ErrNotExist) {
		return nil, err
	}

	key, err := rsa.GenerateKey(rand.Reader, bits)
	if err != nil {
		return nil, err
	}
	der, err := x509.MarshalPKCS8PrivateKey(key)
	if err != nil {
		return nil, err
	}
	if err := os.MkdirAll(filepath.Dir(path), 0o700); err != nil {
		return nil, err
	}
	encoded := pem.EncodeToMemory(&pem.Block{Type: "PRIVATE KEY", Bytes: der})
	if err := writeFileAtomic(path, encoded, 0o600); err != nil {
		return nil, err
	}
	return key, nil
}

func publicKeyBase64(pub *rsa.PublicKey) (string, error) {
	der, err := x509.MarshalPKIXPublicKey(pub)
	if err != nil {
		return "", err
	}
	return base64.StdEncoding.EncodeToString(der), nil
}

func parsePublicKeyBase64(encoded string) (*rsa.PublicKey, error) {
	if len(encoded) == 0 || len(encoded) > 4096 {
		return nil, errors.New("invalid public key")
	}
	der, err := base64.StdEncoding.DecodeString(encoded)
	if err != nil {
		return nil, errors.New("invalid public key")
	}
	parsed, err := x509.ParsePKIXPublicKey(der)
	if err != nil {
		return nil, errors.New("invalid public key")
	}
	pub, ok := parsed.(*rsa.PublicKey)
	if !ok || pub.N.BitLen() < 2048 || pub.N.BitLen() > 8192 {
		return nil, errors.New("invalid public key")
	}
	return pub, nil
}

func loadServerKeys(root string) (*ServerKeys, error) {
	envelope, err := loadOrCreateRSA(filepath.Join(root, "keys", "envelope.key"), 3072)
	if err != nil {
		return nil, err
	}
	signing, err := loadOrCreateRSA(filepath.Join(root, "keys", "signing.key"), 3072)
	if err != nil {
		return nil, err
	}
	envelopePublic, err := publicKeyBase64(&envelope.PublicKey)
	if err != nil {
		return nil, err
	}
	signingPublic, err := publicKeyBase64(&signing.PublicKey)
	if err != nil {
		return nil, err
	}
	sum := sha256.Sum256([]byte(envelopePublic + "\x00" + signingPublic))
	return &ServerKeys{
		Envelope:          envelope,
		Signing:           signing,
		EnvelopePublic:    envelopePublic,
		SigningPublic:     signingPublic,
		EnvelopePublicKey: &envelope.PublicKey,
		SigningPublicKey:  &signing.PublicKey,
		KeyID:             hex.EncodeToString(sum[:8]),
	}, nil
}

func requestAAD(v int, alg, clientKey string) []byte {
	return []byte(fmt.Sprintf("v=%d|alg=%s|client_key=%s", v, alg, clientKey))
}

func responseCanonical(v int, wrappedKey, iv, ciphertext string) []byte {
	return []byte(fmt.Sprintf("%d|%s|%s|%s", v, wrappedKey, iv, ciphertext))
}

func (k *ServerKeys) OpenRequest(env *Envelope) ([]byte, *rsa.PublicKey, error) {
	if env == nil || env.V != protocolVersion ||
		(env.Alg != envelopeAlgOAEP && env.Alg != envelopeAlgPKCS1) {
		return nil, nil, errors.New("unsupported envelope")
	}
	clientPub, err := parsePublicKeyBase64(env.ClientKey)
	if err != nil {
		return nil, nil, err
	}
	wrapped, err := base64.StdEncoding.DecodeString(env.WrappedKey)
	if err != nil || len(wrapped) == 0 {
		return nil, nil, errors.New("invalid wrapped key")
	}
	nonce, err := base64.StdEncoding.DecodeString(env.IV)
	if err != nil || len(nonce) != 12 {
		return nil, nil, errors.New("invalid nonce")
	}
	ciphertext, err := base64.StdEncoding.DecodeString(env.Ciphertext)
	if err != nil || len(ciphertext) == 0 || len(ciphertext) > maxEnvelopeSize {
		return nil, nil, errors.New("invalid ciphertext")
	}
	var aesKey []byte
	if env.Alg == envelopeAlgPKCS1 {
		aesKey, err = rsa.DecryptPKCS1v15(rand.Reader, k.Envelope, wrapped)
	} else {
		aesKey, err = rsa.DecryptOAEP(sha256.New(), rand.Reader, k.Envelope, wrapped, nil)
	}
	if err != nil || len(aesKey) != 32 {
		return nil, nil, errors.New("cannot open wrapped key")
	}
	block, err := aes.NewCipher(aesKey)
	if err != nil {
		return nil, nil, errors.New("cannot open wrapped key")
	}
	gcm, err := cipher.NewGCM(block)
	if err != nil {
		return nil, nil, errors.New("cannot open wrapped key")
	}
	plaintext, err := gcm.Open(nil, nonce, ciphertext, requestAAD(env.V, env.Alg, env.ClientKey))
	if err != nil {
		return nil, nil, errors.New("cannot open request")
	}
	return plaintext, clientPub, nil
}

func (k *ServerKeys) SealResponse(clientPub *rsa.PublicKey, plaintext []byte, alg string) (*Envelope, error) {
	aesKey := make([]byte, 32)
	if _, err := rand.Read(aesKey); err != nil {
		return nil, err
	}
	if alg != envelopeAlgOAEP && alg != envelopeAlgPKCS1 {
		return nil, errors.New("unsupported envelope")
	}
	var wrapped []byte
	var err error
	if alg == envelopeAlgPKCS1 {
		wrapped, err = rsa.EncryptPKCS1v15(rand.Reader, clientPub, aesKey)
	} else {
		wrapped, err = rsa.EncryptOAEP(sha256.New(), rand.Reader, clientPub, aesKey, nil)
	}
	if err != nil {
		return nil, err
	}
	block, err := aes.NewCipher(aesKey)
	if err != nil {
		return nil, err
	}
	gcm, err := cipher.NewGCM(block)
	if err != nil {
		return nil, err
	}
	nonce := make([]byte, gcm.NonceSize())
	if _, err := rand.Read(nonce); err != nil {
		return nil, err
	}
	ciphertext := gcm.Seal(nil, nonce, plaintext, []byte(responseAAD))
	env := &Envelope{
		V:          protocolVersion,
		Alg:        alg,
		ClientKey:  "",
		WrappedKey: base64.StdEncoding.EncodeToString(wrapped),
		IV:         base64.StdEncoding.EncodeToString(nonce),
		Ciphertext: base64.StdEncoding.EncodeToString(ciphertext),
	}
	digest := sha256.Sum256(responseCanonical(env.V, env.WrappedKey, env.IV, env.Ciphertext))
	signature, err := rsa.SignPKCS1v15(rand.Reader, k.Signing, crypto.SHA256, digest[:])
	if err != nil {
		return nil, err
	}
	env.Signature = base64.StdEncoding.EncodeToString(signature)
	return env, nil
}

// openResponse is used by tests and host-side tooling.
func openResponse(env *Envelope, clientPrivate *rsa.PrivateKey, signingPublic *rsa.PublicKey) ([]byte, error) {
	if env == nil || env.V != protocolVersion {
		return nil, errors.New("unsupported response")
	}
	signature, err := base64.StdEncoding.DecodeString(env.Signature)
	if err != nil || len(signature) == 0 {
		return nil, errors.New("invalid signature")
	}
	digest := sha256.Sum256(responseCanonical(env.V, env.WrappedKey, env.IV, env.Ciphertext))
	if err := rsa.VerifyPKCS1v15(signingPublic, crypto.SHA256, digest[:], signature); err != nil {
		return nil, errors.New("invalid signature")
	}
	wrapped, err := base64.StdEncoding.DecodeString(env.WrappedKey)
	if err != nil {
		return nil, errors.New("invalid wrapped key")
	}
	var aesKey []byte
	if env.Alg == envelopeAlgPKCS1 {
		aesKey, err = rsa.DecryptPKCS1v15(rand.Reader, clientPrivate, wrapped)
	} else {
		aesKey, err = rsa.DecryptOAEP(sha256.New(), rand.Reader, clientPrivate, wrapped, nil)
	}
	if err != nil || len(aesKey) != 32 {
		return nil, errors.New("cannot open wrapped key")
	}
	nonce, err := base64.StdEncoding.DecodeString(env.IV)
	if err != nil || len(nonce) != 12 {
		return nil, errors.New("invalid nonce")
	}
	ciphertext, err := base64.StdEncoding.DecodeString(env.Ciphertext)
	if err != nil {
		return nil, errors.New("invalid ciphertext")
	}
	block, err := aes.NewCipher(aesKey)
	if err != nil {
		return nil, err
	}
	gcm, err := cipher.NewGCM(block)
	if err != nil {
		return nil, err
	}
	return gcm.Open(nil, nonce, ciphertext, []byte(responseAAD))
}

// sealRequest is used by tests and host-side tooling.
func sealRequest(clientPrivate *rsa.PrivateKey, serverPublic *rsa.PublicKey, plaintext []byte) (*Envelope, error) {
	return sealRequestWithAlg(clientPrivate, serverPublic, plaintext, envelopeAlgOAEP)
}

func sealRequestWithAlg(clientPrivate *rsa.PrivateKey, serverPublic *rsa.PublicKey, plaintext []byte, alg string) (*Envelope, error) {
	clientPublic, err := publicKeyBase64(&clientPrivate.PublicKey)
	if err != nil {
		return nil, err
	}
	aesKey := make([]byte, 32)
	if _, err := rand.Read(aesKey); err != nil {
		return nil, err
	}
	var wrapped []byte
	if alg == envelopeAlgPKCS1 {
		wrapped, err = rsa.EncryptPKCS1v15(rand.Reader, serverPublic, aesKey)
	} else {
		wrapped, err = rsa.EncryptOAEP(sha256.New(), rand.Reader, serverPublic, aesKey, nil)
	}
	if err != nil {
		return nil, err
	}
	block, err := aes.NewCipher(aesKey)
	if err != nil {
		return nil, err
	}
	gcm, err := cipher.NewGCM(block)
	if err != nil {
		return nil, err
	}
	nonce := make([]byte, gcm.NonceSize())
	if _, err := rand.Read(nonce); err != nil {
		return nil, err
	}
	ciphertext := gcm.Seal(nil, nonce, plaintext, requestAAD(protocolVersion, alg, clientPublic))
	return &Envelope{
		V:          protocolVersion,
		Alg:        alg,
		ClientKey:  clientPublic,
		WrappedKey: base64.StdEncoding.EncodeToString(wrapped),
		IV:         base64.StdEncoding.EncodeToString(nonce),
		Ciphertext: base64.StdEncoding.EncodeToString(ciphertext),
	}, nil
}

func writeFileAtomic(path string, data []byte, mode os.FileMode) error {
	dir := filepath.Dir(path)
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return err
	}
	tmp, err := os.CreateTemp(dir, "."+filepath.Base(path)+".tmp-*")
	if err != nil {
		return err
	}
	tmpName := tmp.Name()
	defer os.Remove(tmpName)
	if err := tmp.Chmod(mode); err != nil {
		tmp.Close()
		return err
	}
	if _, err := tmp.Write(data); err != nil {
		tmp.Close()
		return err
	}
	if err := tmp.Sync(); err != nil {
		tmp.Close()
		return err
	}
	if err := tmp.Close(); err != nil {
		return err
	}
	if err := os.Rename(tmpName, path); err != nil {
		return err
	}
	if directory, err := os.Open(dir); err == nil {
		_ = directory.Sync()
		_ = directory.Close()
	}
	return nil
}
