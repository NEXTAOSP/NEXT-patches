// SPDX-License-Identifier: Apache-2.0
package main

import (
	"crypto/subtle"
	"errors"
	"net/http"
	"strings"
)

func (s *Server) dispatch(r *http.Request, req *rpcRequest) rpcOutcome {
	switch req.Op {
	case "lookup":
		return s.opLookup(req)
	case "register":
		return s.opRegister(r, req)
	case "register_account":
		return s.opRegisterAccount(r, req)
	case "login":
		return s.opLogin(r, req)
	case "add_device":
		return s.opAddDevice(r, req)
	case "dashboard", "account":
		return s.opDashboard(r, req)
	case "delete_device":
		return s.opDeleteDevice(r, req)
	case "change_password":
		return s.opChangePassword(r, req)
	case "logout":
		return s.opLogout(r, req)
	default:
		return rpcOutcome{Error: "unknown_op"}
	}
}

func (s *Server) opLookup(req *rpcRequest) rpcOutcome {
	imei, err := normalizeIMEI(req.IMEI)
	if err != nil {
		return rpcOutcome{Error: "invalid_request"}
	}
	serial, err := normalizeSerial(req.Serial)
	if err != nil {
		return rpcOutcome{Error: "invalid_request"}
	}
	pub, err := parsePublicKeyBase64(req.DevicePublicKey)
	if err != nil {
		return rpcOutcome{Error: "invalid_request"}
	}
	canonicalPublicKey, err := publicKeyBase64(pub)
	if err != nil {
		return rpcOutcome{Error: "invalid_request"}
	}
	tagIMEI, tagSerial := s.store.tags(imei, serial)
	account, device := s.store.LookupDevice(tagIMEI, tagSerial)
	if account == nil || device == nil {
		return rpcOutcome{Result: map[string]any{"status": "unregistered"}}
	}
	if subtle.ConstantTimeCompare([]byte(device.PublicKey), []byte(canonicalPublicKey)) != 1 {
		// Device data was cleared and Android Keystore generated a new key. The
		// account is still bound by the hardware identifiers, so re-seal the
		// ZeroTier config to the new key instead of forcing another login.
		config, err := s.store.RebindDevice(account.ID, device.ID, canonicalPublicKey)
		if err != nil {
			return rpcOutcome{Error: "internal"}
		}
		s.store.TouchDevice(account.ID, device.ID)
		return rpcOutcome{Result: map[string]any{
			"status":   "registered",
			"device":   deviceView(device),
			"zerotier": config,
		}}
	}
	config, err := s.store.DeviceConfig(device)
	if err != nil {
		return rpcOutcome{Error: "internal"}
	}
	s.store.TouchDevice(account.ID, device.ID)
	return rpcOutcome{Result: map[string]any{
		"status":   "registered",
		"device":   deviceView(device),
		"zerotier": config,
	}}
}

func (s *Server) opRegister(r *http.Request, req *rpcRequest) rpcOutcome {
	if !s.authLimiter.allow(remoteIP(r)) {
		return rpcOutcome{Error: "try_later"}
	}
	imei, err := normalizeIMEI(req.IMEI)
	if err != nil {
		return rpcOutcome{Error: "invalid_request"}
	}
	serial, err := normalizeSerial(req.Serial)
	if err != nil {
		return rpcOutcome{Error: "invalid_request"}
	}
	pub, err := parsePublicKeyBase64(req.DevicePublicKey)
	if err != nil {
		return rpcOutcome{Error: "invalid_request"}
	}
	canonicalPublicKey, err := publicKeyBase64(pub)
	if err != nil {
		return rpcOutcome{Error: "invalid_request"}
	}
	config, err := normalizeZeroTierConfig(req.ZeroTier)
	if err != nil {
		return rpcOutcome{Error: "invalid_request"}
	}
	tagIMEI, tagSerial := s.store.tags(imei, serial)
	account, device, err := s.store.CreateAccountWithDevice(
		req.Username, req.Password, tagIMEI, tagSerial, req.DeviceName, canonicalPublicKey, config)
	if err != nil {
		return storeError(err)
	}
	token, err := s.store.CreateSession(account.ID, "app")
	if err != nil {
		return rpcOutcome{Error: "internal"}
	}
	return rpcOutcome{
		SessionToken: token,
		Result: map[string]any{
			"status":   "registered",
			"session":  token,
			"account":  s.accountSummary(account.ID),
			"device":   deviceView(device),
			"zerotier": config,
		},
	}
}

func (s *Server) opRegisterAccount(r *http.Request, req *rpcRequest) rpcOutcome {
	if !s.authLimiter.allow(remoteIP(r)) {
		return rpcOutcome{Error: "try_later"}
	}
	account, err := s.store.CreateAccount(req.Username, req.Password)
	if err != nil {
		return storeError(err)
	}
	token, err := s.store.CreateSession(account.ID, "web")
	if err != nil {
		return rpcOutcome{Error: "internal"}
	}
	return rpcOutcome{
		SessionToken: token,
		Result: map[string]any{
			"status":  "ok",
			"session": token,
			"account": s.accountSummary(account.ID),
		},
	}
}

func (s *Server) opLogin(r *http.Request, req *rpcRequest) rpcOutcome {
	if !s.authLimiter.allow(remoteIP(r)) {
		return rpcOutcome{Error: "try_later"}
	}
	if s.logins.blocked(req.Username) {
		return rpcOutcome{Error: "try_later"}
	}
	account, err := s.store.Authenticate(req.Username, req.Password)
	if err != nil {
		s.logins.fail(req.Username)
		return rpcOutcome{Error: "invalid_credentials"}
	}
	s.logins.success(req.Username)

	hasDevice := req.IMEI != "" || req.Serial != "" || req.DevicePublicKey != ""
	if !hasDevice {
		token, err := s.store.CreateSession(account.ID, "web")
		if err != nil {
			return rpcOutcome{Error: "internal"}
		}
		return rpcOutcome{
			SessionToken: token,
			Result: map[string]any{
				"status":  "ok",
				"session": token,
				"account": s.accountSummary(account.ID),
			},
		}
	}

	imei, err := normalizeIMEI(req.IMEI)
	if err != nil {
		return rpcOutcome{Error: "invalid_request"}
	}
	serial, err := normalizeSerial(req.Serial)
	if err != nil {
		return rpcOutcome{Error: "invalid_request"}
	}
	pub, err := parsePublicKeyBase64(req.DevicePublicKey)
	if err != nil {
		return rpcOutcome{Error: "invalid_request"}
	}
	canonicalPublicKey, err := publicKeyBase64(pub)
	if err != nil {
		return rpcOutcome{Error: "invalid_request"}
	}
	tagIMEI, tagSerial := s.store.tags(imei, serial)
	owner, device := s.store.LookupDevice(tagIMEI, tagSerial)
	if owner != nil && device != nil {
		if owner.ID != account.ID {
			return rpcOutcome{Error: "device_conflict"}
		}
		config, err := s.store.RebindDevice(account.ID, device.ID, canonicalPublicKey)
		if err != nil {
			return rpcOutcome{Error: "internal"}
		}
		token, err := s.store.CreateSession(account.ID, "app")
		if err != nil {
			return rpcOutcome{Error: "internal"}
		}
		return rpcOutcome{
			SessionToken: token,
			Result: map[string]any{
				"status":   "registered",
				"session":  token,
				"account":  s.accountSummary(account.ID),
				"device":   deviceView(device),
				"zerotier": config,
			},
		}
	}

	count, max, err := s.store.DeviceCount(account.ID)
	if err != nil {
		return rpcOutcome{Error: "internal"}
	}
	token, err := s.store.CreateSession(account.ID, "app")
	if err != nil {
		return rpcOutcome{Error: "internal"}
	}
	status := "device_unregistered"
	if count >= max {
		status = "device_limit_reached"
	}
	return rpcOutcome{
		SessionToken: token,
		Result: map[string]any{
			"status":       status,
			"session":      token,
			"account":      s.accountSummary(account.ID),
			"device_count": count,
			"max_devices":  max,
		},
	}
}

func (s *Server) opAddDevice(r *http.Request, req *rpcRequest) rpcOutcome {
	account, _, err := s.sessionAccount(r, req)
	if err != nil {
		return rpcOutcome{Error: "unauthorized"}
	}
	imei, err := normalizeIMEI(req.IMEI)
	if err != nil {
		return rpcOutcome{Error: "invalid_request"}
	}
	serial, err := normalizeSerial(req.Serial)
	if err != nil {
		return rpcOutcome{Error: "invalid_request"}
	}
	pub, err := parsePublicKeyBase64(req.DevicePublicKey)
	if err != nil {
		return rpcOutcome{Error: "invalid_request"}
	}
	canonicalPublicKey, err := publicKeyBase64(pub)
	if err != nil {
		return rpcOutcome{Error: "invalid_request"}
	}
	config, err := normalizeZeroTierConfig(req.ZeroTier)
	if err != nil {
		return rpcOutcome{Error: "invalid_request"}
	}
	tagIMEI, tagSerial := s.store.tags(imei, serial)
	device, err := s.store.AddDevice(account.ID, tagIMEI, tagSerial, req.DeviceName, canonicalPublicKey, config)
	if err != nil {
		return storeError(err)
	}
	return rpcOutcome{Result: map[string]any{
		"status":   "registered",
		"device":   deviceView(device),
		"zerotier": config,
		"account":  s.accountSummary(account.ID),
	}}
}

func (s *Server) opDashboard(r *http.Request, req *rpcRequest) rpcOutcome {
	account, _, err := s.sessionAccount(r, req)
	if err != nil {
		return rpcOutcome{Error: "unauthorized"}
	}
	devices, err := s.store.ListDevices(account.ID)
	if err != nil {
		return rpcOutcome{Error: "internal"}
	}
	return rpcOutcome{Result: map[string]any{
		"account": s.accountSummary(account.ID),
		"devices": devices,
	}}
}

func (s *Server) opDeleteDevice(r *http.Request, req *rpcRequest) rpcOutcome {
	account, _, err := s.sessionAccount(r, req)
	if err != nil {
		return rpcOutcome{Error: "unauthorized"}
	}
	if len(req.DeviceID) < 4 || len(req.DeviceID) > 64 {
		return rpcOutcome{Error: "invalid_request"}
	}
	if err := s.store.DeleteDevice(account.ID, req.DeviceID); err != nil {
		return storeError(err)
	}
	return rpcOutcome{Result: map[string]any{
		"status":  "deleted",
		"account": s.accountSummary(account.ID),
	}}
}

func (s *Server) opChangePassword(r *http.Request, req *rpcRequest) rpcOutcome {
	account, _, err := s.sessionAccount(r, req)
	if err != nil {
		return rpcOutcome{Error: "unauthorized"}
	}
	if err := s.store.ChangePassword(account.ID, req.CurrentPassword, req.NewPassword); err != nil {
		return storeError(err)
	}
	token, err := s.store.CreateSession(account.ID, "web")
	if err != nil {
		return rpcOutcome{Error: "internal"}
	}
	return rpcOutcome{
		SessionToken: token,
		Result: map[string]any{
			"status":  "ok",
			"session": token,
		},
	}
}

func (s *Server) opLogout(r *http.Request, req *rpcRequest) rpcOutcome {
	token := s.requestSession(r, req)
	if token != "" {
		s.store.DeleteSession(token)
	}
	return rpcOutcome{ClearSession: true, Result: map[string]any{"status": "ok"}}
}

func (s *Server) sessionAccount(r *http.Request, req *rpcRequest) (*Account, string, error) {
	token := s.requestSession(r, req)
	if token == "" {
		return nil, "", errInvalidCredentials
	}
	account, err := s.store.SessionAccount(token)
	if err != nil {
		return nil, "", err
	}
	return account, token, nil
}

func (s *Server) requestSession(r *http.Request, req *rpcRequest) string {
	if req.Session != "" {
		return req.Session
	}
	if cookie, err := r.Cookie(sessionCookieName); err == nil {
		return cookie.Value
	}
	return ""
}

func (s *Server) accountSummary(accountID string) map[string]any {
	username, created, count, max, err := s.store.AccountInfo(accountID)
	if err != nil {
		return map[string]any{}
	}
	return map[string]any{
		"username":     username,
		"created_at":   created,
		"device_count": count,
		"max_devices":  max,
	}
}

func deviceView(device *Device) map[string]any {
	return map[string]any{
		"id":         device.ID,
		"name":       device.Name,
		"created_at": device.CreatedAt,
		"last_seen":  device.LastSeen,
	}
}

func storeError(err error) rpcOutcome {
	switch {
	case errors.Is(err, errAccountConflict):
		return rpcOutcome{Error: "account_exists"}
	case errors.Is(err, errDeviceConflict):
		return rpcOutcome{Error: "device_conflict"}
	case errors.Is(err, errDeviceLimit):
		return rpcOutcome{Error: "device_limit_reached"}
	case errors.Is(err, errInvalidCredentials):
		return rpcOutcome{Error: "invalid_credentials"}
	case errors.Is(err, errNotFound):
		return rpcOutcome{Error: "not_found"}
	default:
		return rpcOutcome{Error: "invalid_request"}
	}
}

func isSafePublicKey(value string) bool {
	value = strings.TrimSpace(value)
	if value == "" {
		return false
	}
	_, err := parsePublicKeyBase64(value)
	return err == nil
}
