// SPDX-License-Identifier: Apache-2.0
package main

import (
	"crypto/aes"
	"crypto/cipher"
	"crypto/hmac"
	"crypto/pbkdf2"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"
	"unicode"
	"unicode/utf8"
)

const (
	stateVersion        = 1
	defaultMaxDevices   = 10
	sessionTTL          = 30 * 24 * time.Hour
	passwordIterations  = 310_000
	passwordSaltBytes   = 16
	passwordHashBytes   = 32
	minPasswordRunes    = 8
	maxPasswordRunes    = 128
	maxAccountDevices   = 10
	maxUsernameRunes    = 32
	minUsernameRunes    = 2
	maxDeviceNameRunes  = 48
	maxSerialCharacters = 64
)

var (
	errInvalidCredentials = errors.New("invalid credentials")
	errDeviceLimit        = errors.New("device limit reached")
	errDeviceConflict     = errors.New("device conflict")
	errAccountConflict    = errors.New("account conflict")
	errNotFound           = errors.New("not found")
)

type ZeroTierConfig struct {
	NetworkID   string `json:"network_id"`
	NodeID      string `json:"node_id,omitempty"`
	Identity    string `json:"identity"`
	AllowGlobal bool   `json:"allow_global"`
}

type VaultBlob struct {
	Nonce      string `json:"nonce"`
	Ciphertext string `json:"ciphertext"`
}

type Device struct {
	ID          string    `json:"id"`
	Name        string    `json:"name"`
	TagIMEI     string    `json:"tag_imei"`
	TagSerial   string    `json:"tag_serial"`
	PublicKey   string    `json:"public_key"`
	ZeroTier    VaultBlob `json:"zerotier"`
	CreatedAt   int64     `json:"created_at"`
	LastSeen    int64     `json:"last_seen"`
	NetworkHint string    `json:"network_hint,omitempty"`
}

type Account struct {
	ID                 string    `json:"id"`
	Username           string    `json:"username"`
	UsernameKey        string    `json:"username_key"`
	PasswordSalt       string    `json:"password_salt"`
	PasswordHash       string    `json:"password_hash"`
	PasswordIterations int       `json:"password_iterations"`
	CreatedAt          int64     `json:"created_at"`
	Devices            []*Device `json:"devices"`
}

type Session struct {
	TokenHash string `json:"token_hash"`
	AccountID string `json:"account_id"`
	CreatedAt int64  `json:"created_at"`
	ExpiresAt int64  `json:"expires_at"`
	Kind      string `json:"kind"`
}

type State struct {
	Version  int        `json:"version"`
	Accounts []*Account `json:"accounts"`
	Sessions []*Session `json:"sessions"`
}

type DeviceView struct {
	ID        string `json:"id"`
	Name      string `json:"name"`
	CreatedAt int64  `json:"created_at"`
	LastSeen  int64  `json:"last_seen"`
	NetworkID string `json:"network_id,omitempty"`
}

type Store struct {
	mu       sync.Mutex
	root     string
	path     string
	state    State
	pepper   []byte
	vaultKey []byte
}

func OpenStore(root string) (*Store, error) {
	if err := os.MkdirAll(root, 0o700); err != nil {
		return nil, err
	}
	if err := os.MkdirAll(filepath.Join(root, "keys"), 0o700); err != nil {
		return nil, err
	}
	pepper, err := loadOrCreateSecret(filepath.Join(root, "keys", "pepper"))
	if err != nil {
		return nil, err
	}
	vaultKey, err := loadOrCreateSecret(filepath.Join(root, "keys", "vault.key"))
	if err != nil {
		return nil, err
	}
	store := &Store{
		root:     root,
		path:     filepath.Join(root, "state.json"),
		pepper:   pepper,
		vaultKey: vaultKey,
	}
	if data, err := os.ReadFile(store.path); err == nil {
		if err := json.Unmarshal(data, &store.state); err != nil {
			return nil, fmt.Errorf("state.json: %w", err)
		}
		if store.state.Version != stateVersion {
			return nil, fmt.Errorf("state.json: unsupported version %d", store.state.Version)
		}
	} else if errors.Is(err, os.ErrNotExist) {
		store.state = State{Version: stateVersion, Accounts: []*Account{}, Sessions: []*Session{}}
		if err := store.saveLocked(); err != nil {
			return nil, err
		}
	} else {
		return nil, err
	}
	store.mu.Lock()
	store.pruneSessionsLocked(time.Now().Unix())
	err = store.saveLocked()
	store.mu.Unlock()
	if err != nil {
		return nil, err
	}
	return store, nil
}

func loadOrCreateSecret(path string) ([]byte, error) {
	if data, err := os.ReadFile(path); err == nil {
		if len(data) != 32 {
			return nil, fmt.Errorf("%s: expected 32 bytes", path)
		}
		return data, nil
	} else if !errors.Is(err, os.ErrNotExist) {
		return nil, err
	}
	secret := make([]byte, 32)
	if _, err := rand.Read(secret); err != nil {
		return nil, err
	}
	if err := writeFileAtomic(path, secret, 0o600); err != nil {
		return nil, err
	}
	return secret, nil
}

func (s *Store) saveLocked() error {
	data, err := json.MarshalIndent(&s.state, "", "  ")
	if err != nil {
		return err
	}
	data = append(data, '\n')
	return writeFileAtomic(s.path, data, 0o600)
}

func (s *Store) pruneSessionsLocked(now int64) {
	kept := s.state.Sessions[:0]
	for _, session := range s.state.Sessions {
		if session.ExpiresAt > now {
			kept = append(kept, session)
		}
	}
	s.state.Sessions = kept
}

func (s *Store) tag(kind, value string) string {
	mac := hmac.New(sha256.New, s.pepper)
	_, _ = mac.Write([]byte(kind))
	_, _ = mac.Write([]byte{0})
	_, _ = mac.Write([]byte(value))
	return hex.EncodeToString(mac.Sum(nil))
}

func (s *Store) tags(imei, serial string) (string, string) {
	return s.tag("imei", imei), s.tag("serial", serial)
}

func normalizeIMEI(value string) (string, error) {
	value = strings.TrimSpace(value)
	var b strings.Builder
	for _, r := range value {
		if r == ' ' || r == '-' {
			continue
		}
		if r < '0' || r > '9' {
			return "", errors.New("invalid IMEI")
		}
		b.WriteRune(r)
	}
	normalized := b.String()
	if len(normalized) < 14 || len(normalized) > 17 {
		return "", errors.New("invalid IMEI")
	}
	return normalized, nil
}

func normalizeSerial(value string) (string, error) {
	value = strings.TrimSpace(value)
	if value == "" || strings.EqualFold(value, "unknown") || len(value) > maxSerialCharacters {
		return "", errors.New("invalid serial")
	}
	for _, r := range value {
		if r < 0x21 || r > 0x7e {
			return "", errors.New("invalid serial")
		}
	}
	return strings.ToUpper(value), nil
}

func validateDeviceName(value string) (string, error) {
	value = strings.TrimSpace(value)
	if value == "" {
		return "", errors.New("device name is required")
	}
	if utf8.RuneCountInString(value) > maxDeviceNameRunes {
		return "", errors.New("device name is too long")
	}
	for _, r := range value {
		if unicode.IsControl(r) {
			return "", errors.New("invalid device name")
		}
	}
	return value, nil
}

func validateUsername(value string) (display, key string, err error) {
	display = strings.TrimSpace(value)
	count := utf8.RuneCountInString(display)
	if count < minUsernameRunes || count > maxUsernameRunes {
		return "", "", errors.New("invalid username")
	}
	for index, r := range display {
		if unicode.IsControl(r) || unicode.IsSpace(r) {
			return "", "", errors.New("invalid username")
		}
		allowed := unicode.IsLetter(r) || unicode.IsDigit(r) || r == '_' || r == '-' || r == '.'
		if !allowed {
			return "", "", errors.New("invalid username")
		}
		if index == 0 && !(unicode.IsLetter(r) || unicode.IsDigit(r)) {
			return "", "", errors.New("invalid username")
		}
	}
	return display, strings.ToLower(display), nil
}

func validatePassword(value string) error {
	count := utf8.RuneCountInString(value)
	if count < minPasswordRunes || count > maxPasswordRunes {
		return errors.New("invalid password")
	}
	for _, r := range value {
		if unicode.IsControl(r) {
			return errors.New("invalid password")
		}
	}
	return nil
}

func validateNetworkID(value string) (string, error) {
	value = strings.ToLower(strings.TrimSpace(value))
	if len(value) != 16 {
		return "", errors.New("invalid network id")
	}
	for _, r := range value {
		if !(r >= '0' && r <= '9' || r >= 'a' && r <= 'f') {
			return "", errors.New("invalid network id")
		}
	}
	return value, nil
}

func validateNodeID(value string) (string, error) {
	value = strings.ToLower(strings.TrimSpace(value))
	if value == "" {
		return "", nil
	}
	if len(value) > 16 {
		return "", errors.New("invalid node id")
	}
	for _, r := range value {
		if !(r >= '0' && r <= '9' || r >= 'a' && r <= 'f') {
			return "", errors.New("invalid node id")
		}
	}
	return value, nil
}

func normalizeZeroTierConfig(cfg *ZeroTierConfig) (*ZeroTierConfig, error) {
	if cfg == nil {
		return nil, errors.New("zerotier config is required")
	}
	network, err := validateNetworkID(cfg.NetworkID)
	if err != nil {
		return nil, err
	}
	node, err := validateNodeID(cfg.NodeID)
	if err != nil {
		return nil, err
	}
	identity, err := base64.StdEncoding.DecodeString(cfg.Identity)
	if err != nil || len(identity) != 270 {
		return nil, errors.New("invalid zerotier identity")
	}
	for _, b := range identity {
		if b < 0x20 || b > 0x7e {
			return nil, errors.New("invalid zerotier identity")
		}
	}
	return &ZeroTierConfig{
		NetworkID:   network,
		NodeID:      node,
		Identity:    base64.StdEncoding.EncodeToString(identity),
		AllowGlobal: cfg.AllowGlobal,
	}, nil
}

func randomID(bytes int) (string, error) {
	buf := make([]byte, bytes)
	if _, err := rand.Read(buf); err != nil {
		return "", err
	}
	return hex.EncodeToString(buf), nil
}

func (s *Store) encryptConfig(cfg *ZeroTierConfig) (VaultBlob, error) {
	plaintext, err := json.Marshal(cfg)
	if err != nil {
		return VaultBlob{}, err
	}
	block, err := aes.NewCipher(s.vaultKey)
	if err != nil {
		return VaultBlob{}, err
	}
	gcm, err := cipher.NewGCM(block)
	if err != nil {
		return VaultBlob{}, err
	}
	nonce := make([]byte, gcm.NonceSize())
	if _, err := rand.Read(nonce); err != nil {
		return VaultBlob{}, err
	}
	ciphertext := gcm.Seal(nil, nonce, plaintext, []byte("zt-config-v1"))
	return VaultBlob{
		Nonce:      base64.StdEncoding.EncodeToString(nonce),
		Ciphertext: base64.StdEncoding.EncodeToString(ciphertext),
	}, nil
}

func (s *Store) decryptConfig(blob VaultBlob) (*ZeroTierConfig, error) {
	nonce, err := base64.StdEncoding.DecodeString(blob.Nonce)
	if err != nil || len(nonce) == 0 {
		return nil, errors.New("invalid config")
	}
	ciphertext, err := base64.StdEncoding.DecodeString(blob.Ciphertext)
	if err != nil || len(ciphertext) == 0 {
		return nil, errors.New("invalid config")
	}
	block, err := aes.NewCipher(s.vaultKey)
	if err != nil {
		return nil, err
	}
	gcm, err := cipher.NewGCM(block)
	if err != nil {
		return nil, err
	}
	plaintext, err := gcm.Open(nil, nonce, ciphertext, []byte("zt-config-v1"))
	if err != nil {
		return nil, errors.New("cannot decrypt config")
	}
	var cfg ZeroTierConfig
	if err := json.Unmarshal(plaintext, &cfg); err != nil {
		return nil, errors.New("invalid config")
	}
	return &cfg, nil
}

func hashPassword(password string) (salt, hash []byte, err error) {
	salt = make([]byte, passwordSaltBytes)
	if _, err := rand.Read(salt); err != nil {
		return nil, nil, err
	}
	hash, err = pbkdf2.Key(sha256.New, password, salt, passwordIterations, passwordHashBytes)
	return salt, hash, err
}

func verifyPassword(account *Account, password string) bool {
	expected, err := hex.DecodeString(account.PasswordHash)
	if err != nil {
		return false
	}
	salt, err := base64.StdEncoding.DecodeString(account.PasswordSalt)
	if err != nil {
		return false
	}
	iterations := account.PasswordIterations
	if iterations < 100_000 || iterations > 2_000_000 {
		return false
	}
	actual, err := pbkdf2.Key(sha256.New, password, salt, iterations, len(expected))
	if err != nil {
		return false
	}
	return subtle.ConstantTimeCompare(actual, expected) == 1
}

func (s *Store) findAccountLocked(key string) *Account {
	for _, account := range s.state.Accounts {
		if account.UsernameKey == key {
			return account
		}
	}
	return nil
}

func (s *Store) accountByIDLocked(id string) *Account {
	for _, account := range s.state.Accounts {
		if account.ID == id {
			return account
		}
	}
	return nil
}

func (s *Store) findDeviceLocked(tagIMEI, tagSerial string) (*Account, *Device) {
	for _, account := range s.state.Accounts {
		for _, device := range account.Devices {
			if subtle.ConstantTimeCompare([]byte(device.TagIMEI), []byte(tagIMEI)) == 1 &&
				subtle.ConstantTimeCompare([]byte(device.TagSerial), []byte(tagSerial)) == 1 {
				return account, device
			}
		}
	}
	return nil, nil
}

func (s *Store) findDeviceByIDLocked(account *Account, id string) *Device {
	for _, device := range account.Devices {
		if device.ID == id {
			return device
		}
	}
	return nil
}

func (s *Store) newDeviceLocked(name, tagIMEI, tagSerial, publicKey string, cfg *ZeroTierConfig) (*Device, error) {
	blob, err := s.encryptConfig(cfg)
	if err != nil {
		return nil, err
	}
	id, err := randomID(8)
	if err != nil {
		return nil, err
	}
	now := time.Now().Unix()
	return &Device{
		ID:        id,
		Name:      name,
		TagIMEI:   tagIMEI,
		TagSerial: tagSerial,
		PublicKey: publicKey,
		ZeroTier:  blob,
		CreatedAt: now,
		LastSeen:  now,
	}, nil
}

func (s *Store) CreateAccount(username, password string) (*Account, error) {
	display, key, err := validateUsername(username)
	if err != nil {
		return nil, err
	}
	if err := validatePassword(password); err != nil {
		return nil, err
	}
	accountID, err := randomID(8)
	if err != nil {
		return nil, err
	}
	salt, hash, err := hashPassword(password)
	if err != nil {
		return nil, err
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.findAccountLocked(key) != nil {
		return nil, errAccountConflict
	}
	account := &Account{
		ID:                 accountID,
		Username:           display,
		UsernameKey:        key,
		PasswordSalt:       base64.StdEncoding.EncodeToString(salt),
		PasswordHash:       hex.EncodeToString(hash),
		PasswordIterations: passwordIterations,
		CreatedAt:          time.Now().Unix(),
		Devices:            []*Device{},
	}
	s.state.Accounts = append(s.state.Accounts, account)
	if err := s.saveLocked(); err != nil {
		return nil, err
	}
	return account, nil
}

func (s *Store) CreateAccountWithDevice(username, password, tagIMEI, tagSerial, deviceName, publicKey string, cfg *ZeroTierConfig) (*Account, *Device, error) {
	display, key, err := validateUsername(username)
	if err != nil {
		return nil, nil, err
	}
	if err := validatePassword(password); err != nil {
		return nil, nil, err
	}
	cfg, err = normalizeZeroTierConfig(cfg)
	if err != nil {
		return nil, nil, err
	}
	deviceName, err = validateDeviceName(deviceName)
	if err != nil {
		return nil, nil, err
	}
	accountID, err := randomID(8)
	if err != nil {
		return nil, nil, err
	}
	salt, hash, err := hashPassword(password)
	if err != nil {
		return nil, nil, err
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.findAccountLocked(key) != nil {
		return nil, nil, errAccountConflict
	}
	if _, existing := s.findDeviceLocked(tagIMEI, tagSerial); existing != nil {
		return nil, nil, errDeviceConflict
	}
	device, err := s.newDeviceLocked(deviceName, tagIMEI, tagSerial, publicKey, cfg)
	if err != nil {
		return nil, nil, err
	}
	account := &Account{
		ID:                 accountID,
		Username:           display,
		UsernameKey:        key,
		PasswordSalt:       base64.StdEncoding.EncodeToString(salt),
		PasswordHash:       hex.EncodeToString(hash),
		PasswordIterations: passwordIterations,
		CreatedAt:          time.Now().Unix(),
		Devices:            []*Device{device},
	}
	s.state.Accounts = append(s.state.Accounts, account)
	if err := s.saveLocked(); err != nil {
		return nil, nil, err
	}
	deviceCopy := *device
	return account, &deviceCopy, nil
}

func (s *Store) Authenticate(username, password string) (*Account, error) {
	_, key, err := validateUsername(username)
	if err != nil {
		return nil, errInvalidCredentials
	}
	if len(password) == 0 || len(password) > 1024 {
		return nil, errInvalidCredentials
	}
	s.mu.Lock()
	account := s.findAccountLocked(key)
	if account == nil {
		s.mu.Unlock()
		// Keep unknown-user and wrong-password paths roughly equivalent.
		_, _ = pbkdf2.Key(sha256.New, password, []byte("aurora-zt-account-dummy"), passwordIterations, passwordHashBytes)
		return nil, errInvalidCredentials
	}
	salt, err := base64.StdEncoding.DecodeString(account.PasswordSalt)
	if err != nil {
		s.mu.Unlock()
		return nil, errInvalidCredentials
	}
	expected, err := hex.DecodeString(account.PasswordHash)
	if err != nil {
		s.mu.Unlock()
		return nil, errInvalidCredentials
	}
	iterations := account.PasswordIterations
	s.mu.Unlock()
	if iterations < 100_000 || iterations > 2_000_000 {
		return nil, errInvalidCredentials
	}
	actual, err := pbkdf2.Key(sha256.New, password, salt, iterations, len(expected))
	if err != nil || subtle.ConstantTimeCompare(actual, expected) != 1 {
		return nil, errInvalidCredentials
	}
	return account, nil
}

func (s *Store) AddDevice(accountID, tagIMEI, tagSerial, deviceName, publicKey string, cfg *ZeroTierConfig) (*Device, error) {
	cfg, err := normalizeZeroTierConfig(cfg)
	if err != nil {
		return nil, err
	}
	deviceName, err = validateDeviceName(deviceName)
	if err != nil {
		return nil, err
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	account := s.accountByIDLocked(accountID)
	if account == nil {
		return nil, errNotFound
	}
	otherAccount, existing := s.findDeviceLocked(tagIMEI, tagSerial)
	if existing != nil {
		if otherAccount.ID != account.ID {
			return nil, errDeviceConflict
		}
		existing.Name = deviceName
		existing.PublicKey = publicKey
		blob, err := s.encryptConfig(cfg)
		if err != nil {
			return nil, err
		}
		existing.ZeroTier = blob
		existing.LastSeen = time.Now().Unix()
		if err := s.saveLocked(); err != nil {
			return nil, err
		}
		existingCopy := *existing
		return &existingCopy, nil
	}
	if len(account.Devices) >= maxAccountDevices {
		return nil, errDeviceLimit
	}
	device, err := s.newDeviceLocked(deviceName, tagIMEI, tagSerial, publicKey, cfg)
	if err != nil {
		return nil, err
	}
	account.Devices = append(account.Devices, device)
	if err := s.saveLocked(); err != nil {
		return nil, err
	}
	deviceCopy := *device
	return &deviceCopy, nil
}

func (s *Store) LookupDevice(tagIMEI, tagSerial string) (*Account, *Device) {
	s.mu.Lock()
	defer s.mu.Unlock()
	account, device := s.findDeviceLocked(tagIMEI, tagSerial)
	if device == nil {
		return account, nil
	}
	deviceCopy := *device
	return account, &deviceCopy
}

func (s *Store) TouchDevice(accountID, deviceID string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	account := s.accountByIDLocked(accountID)
	if account == nil {
		return
	}
	device := s.findDeviceByIDLocked(account, deviceID)
	if device == nil {
		return
	}
	now := time.Now().Unix()
	if now-device.LastSeen < 60 {
		return
	}
	device.LastSeen = now
	_ = s.saveLocked()
}

func (s *Store) DeviceConfig(device *Device) (*ZeroTierConfig, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.decryptConfig(device.ZeroTier)
}

func (s *Store) RebindDevice(accountID, deviceID, publicKey string) (*ZeroTierConfig, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	account := s.accountByIDLocked(accountID)
	if account == nil {
		return nil, errNotFound
	}
	device := s.findDeviceByIDLocked(account, deviceID)
	if device == nil {
		return nil, errNotFound
	}
	device.PublicKey = publicKey
	device.LastSeen = time.Now().Unix()
	if err := s.saveLocked(); err != nil {
		return nil, err
	}
	return s.decryptConfig(device.ZeroTier)
}

func (s *Store) ListDevices(accountID string) ([]DeviceView, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	account := s.accountByIDLocked(accountID)
	if account == nil {
		return nil, errNotFound
	}
	views := make([]DeviceView, 0, len(account.Devices))
	for _, device := range account.Devices {
		view := DeviceView{
			ID:        device.ID,
			Name:      device.Name,
			CreatedAt: device.CreatedAt,
			LastSeen:  device.LastSeen,
		}
		if cfg, err := s.decryptConfig(device.ZeroTier); err == nil {
			view.NetworkID = cfg.NetworkID
		}
		views = append(views, view)
	}
	return views, nil
}

func (s *Store) DeleteDevice(accountID, deviceID string) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	account := s.accountByIDLocked(accountID)
	if account == nil {
		return errNotFound
	}
	for index, device := range account.Devices {
		if device.ID == deviceID {
			account.Devices = append(account.Devices[:index], account.Devices[index+1:]...)
			return s.saveLocked()
		}
	}
	return errNotFound
}

func (s *Store) DeviceCount(accountID string) (int, int, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	account := s.accountByIDLocked(accountID)
	if account == nil {
		return 0, 0, errNotFound
	}
	return len(account.Devices), maxAccountDevices, nil
}

func (s *Store) CreateSession(accountID, kind string) (string, error) {
	tokenBytes := make([]byte, 32)
	if _, err := rand.Read(tokenBytes); err != nil {
		return "", err
	}
	token := base64.RawURLEncoding.EncodeToString(tokenBytes)
	hash := sha256.Sum256([]byte(token))
	now := time.Now().Unix()
	s.mu.Lock()
	defer s.mu.Unlock()
	s.pruneSessionsLocked(now)
	s.state.Sessions = append(s.state.Sessions, &Session{
		TokenHash: hex.EncodeToString(hash[:]),
		AccountID: accountID,
		CreatedAt: now,
		ExpiresAt: now + int64(sessionTTL/time.Second),
		Kind:      kind,
	})
	if err := s.saveLocked(); err != nil {
		return "", err
	}
	return token, nil
}

func (s *Store) SessionAccount(token string) (*Account, error) {
	if len(token) < 20 || len(token) > 128 {
		return nil, errInvalidCredentials
	}
	hash := sha256.Sum256([]byte(token))
	hashText := hex.EncodeToString(hash[:])
	now := time.Now().Unix()
	s.mu.Lock()
	defer s.mu.Unlock()
	for _, session := range s.state.Sessions {
		if session.ExpiresAt <= now {
			continue
		}
		if subtle.ConstantTimeCompare([]byte(session.TokenHash), []byte(hashText)) == 1 {
			account := s.accountByIDLocked(session.AccountID)
			if account == nil {
				return nil, errInvalidCredentials
			}
			return account, nil
		}
	}
	return nil, errInvalidCredentials
}

func (s *Store) DeleteSession(token string) {
	hash := sha256.Sum256([]byte(token))
	hashText := hex.EncodeToString(hash[:])
	s.mu.Lock()
	defer s.mu.Unlock()
	kept := s.state.Sessions[:0]
	for _, session := range s.state.Sessions {
		if subtle.ConstantTimeCompare([]byte(session.TokenHash), []byte(hashText)) != 1 {
			kept = append(kept, session)
		}
	}
	s.state.Sessions = kept
	_ = s.saveLocked()
}

func (s *Store) ChangePassword(accountID, current, next string) error {
	if err := validatePassword(next); err != nil {
		return err
	}
	s.mu.Lock()
	account := s.accountByIDLocked(accountID)
	if account == nil {
		s.mu.Unlock()
		return errNotFound
	}
	if !verifyPassword(account, current) {
		s.mu.Unlock()
		return errInvalidCredentials
	}
	salt, hash, err := hashPassword(next)
	if err != nil {
		s.mu.Unlock()
		return err
	}
	account.PasswordSalt = base64.StdEncoding.EncodeToString(salt)
	account.PasswordHash = hex.EncodeToString(hash)
	account.PasswordIterations = passwordIterations
	// Invalidate every other session for this account.
	kept := s.state.Sessions[:0]
	for _, session := range s.state.Sessions {
		if session.AccountID != accountID {
			kept = append(kept, session)
		}
	}
	s.state.Sessions = kept
	err = s.saveLocked()
	s.mu.Unlock()
	return err
}

func (s *Store) AccountInfo(accountID string) (username string, created int64, devices int, max int, err error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	account := s.accountByIDLocked(accountID)
	if account == nil {
		return "", 0, 0, 0, errNotFound
	}
	return account.Username, account.CreatedAt, len(account.Devices), maxAccountDevices, nil
}

func (s *Store) UsernameForDevice(accountID string) string {
	s.mu.Lock()
	defer s.mu.Unlock()
	account := s.accountByIDLocked(accountID)
	if account == nil {
		return ""
	}
	return account.Username
}
