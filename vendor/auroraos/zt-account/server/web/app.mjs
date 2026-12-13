// SPDX-License-Identifier: Apache-2.0
import {
  b64decode,
  generateClientKey,
  importEnvelopeKey,
  importSigningKey,
  openResponse,
  randomHex,
  sealRequest,
} from "./envelope.mjs";

const STRINGS = {
  zh: {
    title: "Aurora ZeroTier 账户",
    tagline: "设备身份与网络恢复",
    connecting: "正在建立加密连接…",
    account_title: "账户",
    account_hint: "网页用于管理账号和设备。新设备请在系统应用 AuroraZTAccount 中注册。",
    login: "登录",
    register: "注册",
    username: "用户名",
    password: "密码",
    password_confirm: "确认密码",
    login_action: "登录",
    register_action: "创建账号",
    register_hint: "账号最多绑定 10 台手机。注册后请在手机上登录并添加设备。",
    signed_in: "已登录",
    logout: "退出登录",
    devices_used: "已绑定设备",
    change_password: "修改密码",
    refresh: "刷新",
    current_password: "当前密码",
    new_password: "新密码",
    save: "保存",
    cancel: "取消",
    my_devices: "我的设备",
    device_hint: "删除后该手机需要重新注册",
    devices_empty: "还没有绑定设备。打开手机上的 AuroraZTAccount 登录并添加设备。",
    pairing_title: "手机配对",
    copy: "复制",
    pairing_hint: "在手机应用里粘贴下面整行，或填入同一个地址和 TLS 指纹。",
    server_url: "服务器地址",
    tls_fingerprint: "TLS 指纹",
    fatal_title: "无法连接",
    fatal_hint: "请确认地址和 TLS 证书指纹正确，并检查服务器是否在运行。",
    retry: "重试",
    footer: "AuroraAOSP · 单端口 HTTPS · RSA-OAEP + AES-256-GCM",
    delete: "删除",
    account_created: "创建于 {date}",
    device_meta: "创建 {created} · 最近使用 {seen}",
    device_network: "网络 {id}",
    device_network_unknown: "网络未知",
    password_changed: "密码已修改，其他会话已退出",
    password_mismatch: "两次输入的新密码不一致",
    device_deleted: "设备已删除",
    copied: "配对信息已复制",
    copy_failed: "无法写入剪贴板，请手动选择复制",
    confirm_delete: "确定删除设备“{name}”吗？该手机下次需要重新注册。",
    error_network: "无法连接服务器，请检查网络和服务器地址。",
    error_invalid_credentials: "用户名或密码错误。",
    error_account_exists: "用户名已被占用。",
    error_device_conflict: "该设备识别码已绑定到其他账号。",
    error_device_limit_reached: "账号已达到 10 台设备上限。",
    error_try_later: "请求过于频繁，请稍后再试。",
    error_unauthorized: "会话已过期，请重新登录。",
    error_invalid_request: "提交的数据无效。",
    error_not_found: "对象不存在或已被删除。",
    error_signature: "服务器响应签名无效，连接可能被篡改，已中止。",
    error_generic: "操作失败，请稍后重试。",
    empty_devices_hint: "没有设备",
  },
  en: {
    title: "Aurora ZeroTier Account",
    tagline: "Device identity and network recovery",
    connecting: "Establishing encrypted connection…",
    account_title: "Account",
    account_hint: "Use this page to manage the account and devices. Register new devices in the AuroraZTAccount system app.",
    login: "Sign in",
    register: "Register",
    username: "Username",
    password: "Password",
    password_confirm: "Confirm password",
    login_action: "Sign in",
    register_action: "Create account",
    register_hint: "An account can hold up to 10 phones. After registering, sign in on the phone to add a device.",
    signed_in: "Signed in",
    logout: "Sign out",
    devices_used: "Devices",
    change_password: "Change password",
    refresh: "Refresh",
    current_password: "Current password",
    new_password: "New password",
    save: "Save",
    cancel: "Cancel",
    my_devices: "My devices",
    device_hint: "A deleted phone must be registered again",
    devices_empty: "No devices yet. Open AuroraZTAccount on the phone, sign in and add this device.",
    pairing_title: "Phone pairing",
    copy: "Copy",
    pairing_hint: "Paste the whole line into the phone app, or enter the same address and TLS fingerprint.",
    server_url: "Server URL",
    tls_fingerprint: "TLS fingerprint",
    fatal_title: "Cannot connect",
    fatal_hint: "Check the URL, the TLS certificate fingerprint and whether the server is running.",
    retry: "Retry",
    footer: "AuroraAOSP · single-port HTTPS · RSA-OAEP + AES-256-GCM",
    delete: "Delete",
    account_created: "Created {date}",
    device_meta: "Created {created} · last used {seen}",
    device_network: "Network {id}",
    device_network_unknown: "Network unknown",
    password_changed: "Password changed; other sessions were signed out",
    password_mismatch: "The new passwords do not match",
    device_deleted: "Device deleted",
    copied: "Pairing information copied",
    copy_failed: "Clipboard unavailable; select and copy manually",
    confirm_delete: "Delete device \"{name}\"? The phone will need to register again.",
    error_network: "Cannot reach the server. Check the network and URL.",
    error_invalid_credentials: "Wrong username or password.",
    error_account_exists: "That username is already taken.",
    error_device_conflict: "These device identifiers belong to another account.",
    error_device_limit_reached: "The account already has 10 devices.",
    error_try_later: "Too many requests. Try again later.",
    error_unauthorized: "Session expired. Sign in again.",
    error_invalid_request: "The submitted data is invalid.",
    error_not_found: "The object does not exist or was removed.",
    error_signature: "The server response signature is invalid; the connection may be tampered with.",
    error_generic: "The operation failed. Try again.",
    empty_devices_hint: "No devices",
  },
};

const state = {
  lang: navigator.language && navigator.language.toLowerCase().startsWith("zh") ? "zh" : "en",
  keys: null,
  envelopeKey: null,
  signingKey: null,
  clientKey: null,
  dashboard: null,
};

const $ = (id) => document.getElementById(id);

function t(key) {
  return (STRINGS[state.lang] && STRINGS[state.lang][key]) || STRINGS.en[key] || key;
}

function formatDate(seconds) {
  if (!seconds) return "—";
  try {
    return new Date(seconds * 1000).toLocaleString(state.lang === "zh" ? "zh-CN" : "en", {
      dateStyle: "medium",
      timeStyle: "short",
    });
  } catch (_) {
    return new Date(seconds * 1000).toISOString();
  }
}

function applyLanguage() {
  document.documentElement.lang = state.lang === "zh" ? "zh-CN" : "en";
  document.title = t("title");
  for (const node of document.querySelectorAll("[data-i18n]")) {
    node.textContent = t(node.dataset.i18n);
  }
  $("lang-toggle").textContent = state.lang === "zh" ? "EN" : "中文";
  if (state.dashboard) {
    renderDashboard(state.dashboard);
  }
}

function show(view) {
  for (const id of ["loading", "auth-view", "dashboard-view", "fatal-view"]) {
    $(id).classList.toggle("hidden", id !== view);
  }
}

function toast(message) {
  const node = $("toast");
  node.textContent = message;
  node.classList.add("show");
  window.clearTimeout(toast.timer);
  toast.timer = window.setTimeout(() => node.classList.remove("show"), 2600);
}

function errorText(error) {
  if (!error || !error.code) {
    return t("error_network");
  }
  if (error.code === "bad_signature" || error.code === "bad_response") {
    return t("error_signature");
  }
  const key = `error_${error.code}`;
  const value = t(key);
  return value === key ? t("error_generic") : value;
}

async function rpc(op, fields = {}) {
  const payload = {
    op,
    ts: Math.floor(Date.now() / 1000),
    nonce: randomHex(16),
    ...fields,
  };
  const envelope = await sealRequest(payload, state.envelopeKey, state.clientKey);
  const response = await fetch("api/v1/rpc", {
    method: "POST",
    credentials: "same-origin",
    cache: "no-store",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(envelope),
  });
  if (!response.ok) {
    const failure = new Error(`http_${response.status}`);
    failure.code = "network";
    throw failure;
  }
  const data = await openResponse(await response.json(), state.signingKey, state.clientKey);
  if (!data.ok) {
    const failure = new Error(data.error || "request_failed");
    failure.code = data.error || "generic";
    throw failure;
  }
  return data.result;
}

function showFatal(error) {
  show("fatal-view");
  $("fatal-message").textContent = error instanceof Error ? error.message : String(error);
}

async function boot() {
  show("loading");
  $("auth-error").textContent = "";
  try {
    const response = await fetch("api/v1/keys", { cache: "no-store", credentials: "same-origin" });
    if (!response.ok) throw new Error("cannot load server keys");
    state.keys = await response.json();
    state.envelopeKey = await importEnvelopeKey(state.keys.envelope_key);
    state.signingKey = await importSigningKey(state.keys.signing_key);
    state.clientKey = await generateClientKey();
  } catch (error) {
    showFatal(error);
    return;
  }
  renderPairing();
  await loadDashboard();
}

function renderPairing() {
  const fingerprint = state.keys && state.keys.tls_fingerprint ? state.keys.tls_fingerprint : "";
  const serverURL = new URL(".", window.location.href).href.replace(/\/$/, "");
  $("server-url").textContent = serverURL;
  $("tls-fingerprint").textContent = fingerprint || "—";
  if (!fingerprint) {
    $("pairing-card").classList.add("hidden");
    return;
  }
  const pairing = `AURORA-ZT-ACCOUNT-1|${serverURL}|${fingerprint}`;
  $("pairing-string").textContent = pairing;
  $("pairing-card").classList.remove("hidden");
}

async function loadDashboard() {
  try {
    const result = await rpc("dashboard", {});
    state.dashboard = result;
    renderDashboard(result);
    show("dashboard-view");
  } catch (error) {
    state.dashboard = null;
    if (error.code === "unauthorized") {
      show("auth-view");
    } else if (error.code === "bad_signature" || error.code === "bad_response") {
      showFatal(error);
    } else {
      showFatal(error);
    }
  }
}

function renderDashboard(result) {
  const account = result.account || {};
  const devices = result.devices || [];
  $("account-name").textContent = account.username || "—";
  $("account-created").textContent = account.created_at
    ? t("account_created").replace("{date}", formatDate(account.created_at))
    : "";
  const count = account.device_count || 0;
  const max = account.max_devices || 10;
  $("device-count").textContent = `${count} / ${max}`;
  $("device-progress").style.width = `${Math.min(100, Math.round((count / Math.max(1, max)) * 100))}%`;

  const list = $("device-list");
  list.replaceChildren();
  $("devices-empty").classList.toggle("hidden", devices.length !== 0);
  const template = $("device-template");
  for (const device of devices) {
    const node = template.content.firstElementChild.cloneNode(true);
    node.querySelector(".device-name").textContent = device.name || "—";
    node.querySelector(".device-meta").textContent = t("device_meta")
      .replace("{created}", formatDate(device.created_at))
      .replace("{seen}", formatDate(device.last_seen));
    node.querySelector(".device-network").textContent = device.network_id
      ? t("device_network").replace("{id}", device.network_id)
      : t("device_network_unknown");
    const button = node.querySelector(".device-delete");
    button.addEventListener("click", () => deleteDevice(device));
    list.append(node);
  }
}

async function deleteDevice(device) {
  if (!window.confirm(t("confirm_delete").replace("{name}", device.name || device.id))) return;
  $("devices-error").textContent = "";
  try {
    await rpc("delete_device", { device_id: device.id });
    toast(t("device_deleted"));
    await loadDashboard();
  } catch (error) {
    $("devices-error").textContent = errorText(error);
  }
}

async function onLogin(event) {
  event.preventDefault();
  const errorNode = $("auth-error");
  errorNode.textContent = "";
  const username = $("login-username").value.trim();
  const password = $("login-password").value;
  if (!username || !password) return;
  $("login-submit").disabled = true;
  try {
    await rpc("login", { username, password });
    $("login-password").value = "";
    await loadDashboard();
  } catch (error) {
    errorNode.textContent = errorText(error);
  } finally {
    $("login-submit").disabled = false;
  }
}

async function onRegister(event) {
  event.preventDefault();
  const errorNode = $("auth-error");
  errorNode.textContent = "";
  const username = $("register-username").value.trim();
  const password = $("register-password").value;
  const confirm = $("register-confirm").value;
  if (password !== confirm) {
    errorNode.textContent = t("password_mismatch");
    return;
  }
  if (password.length < 8) {
    errorNode.textContent = t("error_invalid_request");
    return;
  }
  $("register-submit").disabled = true;
  try {
    await rpc("register_account", { username, password });
    $("register-password").value = "";
    $("register-confirm").value = "";
    await loadDashboard();
  } catch (error) {
    errorNode.textContent = errorText(error);
  } finally {
    $("register-submit").disabled = false;
  }
}

async function onLogout() {
  try {
    await rpc("logout", {});
  } catch (_) {
    // The local view is cleared even if the session already expired.
  }
  state.dashboard = null;
  await loadDashboard();
}

async function onChangePassword(event) {
  event.preventDefault();
  const errorNode = $("password-error");
  errorNode.textContent = "";
  const current = $("current-password").value;
  const next = $("new-password").value;
  const confirm = $("new-confirm").value;
  if (next !== confirm) {
    errorNode.textContent = t("password_mismatch");
    return;
  }
  if (next.length < 8) {
    errorNode.textContent = t("error_invalid_request");
    return;
  }
  try {
    await rpc("change_password", { current_password: current, new_password: next });
    $("password-card").classList.add("hidden");
    $("current-password").value = "";
    $("new-password").value = "";
    $("new-confirm").value = "";
    toast(t("password_changed"));
    await loadDashboard();
  } catch (error) {
    errorNode.textContent = errorText(error);
  }
}

async function copyPairing() {
  const text = $("pairing-string").textContent;
  try {
    await navigator.clipboard.writeText(text);
    toast(t("copied"));
  } catch (_) {
    const area = document.createElement("textarea");
    area.value = text;
    area.setAttribute("readonly", "");
    area.style.position = "fixed";
    area.style.opacity = "0";
    document.body.append(area);
    area.select();
    const ok = document.execCommand("copy");
    area.remove();
    toast(ok ? t("copied") : t("copy_failed"));
  }
}

function switchTab(registering) {
  $("tab-login").classList.toggle("active", !registering);
  $("tab-register").classList.toggle("active", registering);
  $("tab-login").setAttribute("aria-selected", String(!registering));
  $("tab-register").setAttribute("aria-selected", String(registering));
  $("login-form").classList.toggle("hidden", registering);
  $("register-form").classList.toggle("hidden", !registering);
  $("auth-error").textContent = "";
}

function bindEvents() {
  $("lang-toggle").addEventListener("click", () => {
    state.lang = state.lang === "zh" ? "en" : "zh";
    applyLanguage();
  });
  $("tab-login").addEventListener("click", () => switchTab(false));
  $("tab-register").addEventListener("click", () => switchTab(true));
  $("login-form").addEventListener("submit", onLogin);
  $("register-form").addEventListener("submit", onRegister);
  $("logout").addEventListener("click", onLogout);
  $("refresh").addEventListener("click", loadDashboard);
  $("password-toggle").addEventListener("click", () => {
    $("password-card").classList.toggle("hidden");
  });
  $("password-cancel").addEventListener("click", () => {
    $("password-card").classList.add("hidden");
    $("password-error").textContent = "";
  });
  $("password-form").addEventListener("submit", onChangePassword);
  $("copy-pairing").addEventListener("click", copyPairing);
  $("retry").addEventListener("click", boot);
}

applyLanguage();
bindEvents();
boot();
