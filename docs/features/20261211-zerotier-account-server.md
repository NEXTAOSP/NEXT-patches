# ZeroTier 信息托管服务与系统账户应用

| 项 | 内容 |
|----|------|
| 状态 | 源码接入 / 主机与浏览器端到端通过 / VPS 443 直连部署 / AuroraProxy 真机注册与恢复通过 / 登录与开机回归待验收 |
| 日期 | 2026-12-11 |
| 开关 | `AuroraProxy` 的“账户”页；服务端由 Caddy 443 单端口反代 |
| 上游基线 | uwuAOSP 17.0.184，AuroraAOSP 当前产品 |
| 入口 | `vendor/auroraos/zt-account/`、`vendor/auroraos/proxy/`；文档见本页 |

## 1. 目标与边界

用户只需要一件事：手机首次初始化时，用自己的两个硬件识别码向自己的服务器确认是否注册过；
如果注册过，就把该设备之前保存的 ZeroTier 网络 ID 和节点身份取回，自动恢复入网；如果没有，
就在手机上注册账号；一个账号最多 10 台设备。服务器同时提供一个网页，用于账号登录、查看和
删除设备。手机端是一个系统内置应用。

本轮交付：

- 单端口 HTTPS 服务端：同一个监听端口同时提供网页、静态资源和 JSON API，不另开管理口、
  WebSocket 口或数据库口。
- 网页：注册、登录、设备列表、删除设备、修改密码、显示手机配对信息。
- 代理应用 `AuroraProxy` 内置“账户”页：读取 IMEI + 序列号，自动查询/注册/恢复，调用
  现有 `ZeroTierClient` 恢复节点身份并加入网络；开机时 `ProxyBootReceiver` 优先恢复账户配置。
  原独立 `AuroraZTAccount` 源码保留作参照，不作为本次交付入口。
- 非对称加密：设备首次启动生成 Android Keystore RSA 密钥；Web 用 RSA-OAEP，Android
  代理应用用 RSA PKCS#1 v1.5 包裹随机 AES-256 密钥（Keystore 兼容性），负载用 AES-GCM；
  响应带服务端 RSA 签名；HTTPS 证书 SHA-256 指纹固定。
- 隐私最小化：IMEI 和序列号只在请求内存中出现，服务端只保存带服务器密钥的 HMAC-SHA256
  标签；ZeroTier 配置在磁盘上用独立主密钥加密；日志不记录请求体、识别码、令牌或配置。

明确不做：

- 不替代 ZeroTier 控制器，不保存或使用控制器 API Token，不自动审批新节点。
- 不把同一个节点身份分发给多台手机；每台设备有自己的节点身份。
- 不做找回密码、邮箱/短信验证、多因素认证。忘记密码只能由服务器管理员在停机状态下处理。
- 不额外开放管理端口；公网只经由 VPS 的 443 `/aurorazt/` 路径，内部上游只监听
  `127.0.0.1:18443`。
- 不做账号迁移、跨服务器同步、设备间共享配置。

## 2. 威胁模型与隐私设计

### 2.1 保护什么

- 传输内容：IMEI、序列号、ZeroTier 节点私钥、会话令牌、密码。
- 静态数据：服务器磁盘上的设备标签、ZeroTier 配置、密码哈希、会话。
- 身份真实性：手机必须能确认响应来自自己的服务器；服务器必须只把旧节点的密文交给持有
  原设备私钥的手机，或通过账号密码重新绑定后的手机。

### 2.2 信任边界

- 服务器在内存中可以解密 ZeroTier 配置，以便在设备换 Key（清数据/重装）后重新加密给新
  Key。这是有意的取舍：如果服务端完全零知识，重装后必须由用户另外保管恢复密钥。当前版本
  用服务器主密钥保护磁盘，不承诺“服务器永远看不到配置”。
- IMEI 与序列号不是秘密。仅凭它们不能取回节点身份：已注册设备的查询只有在请求公钥与
  注册公钥一致时才返回密文；公钥不一致时返回 `reauth_required`，必须再输入账号密码。
- 首次注册仍可能被知道 IMEI/序列号的人抢注。服务端应只绑定私有 ZeroTier 地址，ZeroTier
  网络成员资格就是第一道访问控制。需要更强保证时，后续可加邀请码或 Key Attestation。
- 服务器主机被完全攻破（含 `keys/` 目录）时，攻击者可以解密配置并暴力枚举低熵识别码。
  HMAC 只能防止只拿到 `state.json` 的泄露。

### 2.3 密码学原语

| 用途 | 算法 |
|------|------|
| 公网 TLS | Caddy 终止；自签名 RSA-3072 证书（SAN=IP），App 固定 SHA-256 指纹 |
| Web 混合加密 | RSA-3072 OAEP(SHA-256, MGF1-SHA-256) 包裹 32 字节 AES Key；AES-256-GCM |
| Android 混合加密 | RSA-3072 PKCS#1 v1.5 包裹 32 字节 AES Key；AES-256-GCM。Keystore 对 OAEP/MGF1-SHA-256 支持不稳定，PKCS#1 v1.5 只包裹随机密钥，负载仍由 AES-GCM 保护 |
| 响应签名 | RSA-3072 PKCS#1 v1.5 SHA-256 |
| 密码 | PBKDF2-HMAC-SHA256，310000 次，16 字节随机盐 |
| 识别码索引 | HMAC-SHA256(服务器随机 pepper, `imei:<规范值>` / `serial:<规范值>`) |
| 磁盘 ZeroTier 配置 | AES-256-GCM，服务器主密钥 `keys/vault.key` |
| 设备本地配置/令牌 | Android Keystore AES-256-GCM（`SecretStore`） |
| 设备非对称密钥 | Android Keystore RSA-2048，OAEP SHA-256，不可导出私钥 |

服务端信封格式（协议版本 1）：

```json
{
  "v": 1,
  "alg": "RSA-OAEP-256+A256GCM",
  "client_key": "<base64 SPKI>",
  "wrapped_key": "<base64 RSA-OAEP(32-byte AES key)>",
  "iv": "<base64 12-byte nonce>",
  "ciphertext": "<base64 AES-256-GCM(JSON)>"
}
```

请求 AAD 为 `v=1|alg=<alg>|client_key=<base64>`，`alg` 与信封一致。响应另加
`signature`，签名原文为 `v|wrapped_key|iv|ciphertext`（各字段为 base64 文本）。
明文 JSON 内带 `ts`（Unix 秒）和一次性 `nonce`，服务端拒绝超过 ±10 分钟的请求和重复
nonce。

Android 代理应用使用 `alg=RSA-PKCS1v15+A256GCM`，`wrapped_key` 为 RSA PKCS#1 v1.5；
Web 使用 `RSA-OAEP-256+A256GCM`。服务端按 `alg` 选择解密并在响应中使用同一 `alg`。

## 3. 架构

```text
┌──────────────── 手机（AuroraProxy 系统应用） ────────────────────┐
│ ProxyActivity / Prism “账户”页                                    │
│  ├─ AccountDeviceIds：IMEI + 序列号                               │
│  ├─ AccountDeviceKey：Android Keystore RSA（PKCS#1 解密）         │
│  ├─ AccountApiClient：TLS 指纹固定 + 信封加密/验签/解密            │
│  ├─ AccountSecretStore：Keystore AES-GCM 保存会话与 ZeroTier 配置  │
│  └─ ZeroTierAccountClient ── ZeroTierClient ── aurora_zerotier     │
│ ProxyBootReceiver / ProxyViewModel：开机或启动时恢复账户配置        │
└──────────────────────────────┬───────────────────────────────────┘
                               │ https://103.11.76.29/aurorazt
┌──────────────────────────────┴───────────────────────────────────┐
│ VPS：Caddy :443（单公网端口）                                     │
│  ├─ 证书 /etc/caddy/aurorazt-ip.crt（自签名，App 固定指纹）       │
│  └─ handle_path /aurorazt/* → 127.0.0.1:18443                    │
│                                                                  │
│ aurorazt.service：aurora-zt-account（Go 单文件，--no-tls）        │
│  ├─ /                 网页（相对资源，支持路径前缀）               │
│  ├─ /api/v1/keys     信封/签名公钥 + max_devices                  │
│  └─ /api/v1/rpc      加密 JSON 操作                               │
│  Store：state.json（原子写）+ keys/（pepper/vault/envelope）      │
└──────────────────────────────────────────────────────────────────┘
```

手机端不保存密码；注册/登录成功后保存会话令牌和加密后的 ZeroTier 配置。开机或应用启动时
优先用本地配置恢复节点；本地配置丢失时才用识别码查询服务器。公网只开放 443，Caddy 按路径
反代到本机 18443；Go 进程不直接暴露。

## 4. 服务端协议

### 4.1 明文端点（不含隐私）

- `GET /api/v1/health`：`{"ok":true,"version":1}`。
- `GET /api/v1/keys`：`protocol`、`server`、`envelope_key`、`signing_key`、`key_id`、
  `tls_fingerprint`、`max_devices`。只用于引导；真实信任根是固定的 TLS 指纹。
- `GET /`、`/app.mjs`、`/envelope.mjs`、`/style.css`、`/favicon.svg`：网页资源。

### 4.2 加密 RPC

`POST /api/v1/rpc`，请求体是上面的信封。解密后的明文：

```json
{"op":"lookup","ts":1700000000,"nonce":"...","imei":"...","serial":"...",
 "device_public_key":"<base64 SPKI>","session":"<可选>"}
```

响应统一为：

```json
{"ok":true, "result":{...}}
```

错误为 `{"ok":false,"error":"invalid_credentials"}`。HTTP 层只对信封损坏/无法解密返回
400，对不存在的路径返回 404；业务错误都在加密响应里，避免通过状态码泄露账号是否存在。

操作：

| op | 认证 | 说明 |
|----|------|------|
| `lookup` | 设备公钥 | 用 IMEI+序列号找设备。未注册返回 `unregistered`；公钥匹配返回 `registered` + ZeroTier 配置；不匹配返回 `reauth_required`，不返回任何配置。 |
| `register` | 无 | 创建账号并绑定第一台设备（设备数 1/10），返回会话和配置。用户名不区分大小写唯一。 |
| `login` | 密码 | 网页登录；手机带 IMEI/序列号/新公钥时，若设备属于该账号则更新公钥并返回配置，若未绑定且未满 10 台返回 `device_unregistered`，供手机继续 `add_device`。 |
| `add_device` | 会话 | 给当前账号添加设备；属于其他账号的识别码返回 `device_conflict`；满 10 台返回 `device_limit_reached`。 |
| `list_devices` | 会话 | 返回设备 id、名称、创建/最近使用时间、网络 ID；不返回节点身份。 |
| `delete_device` | 会话 | 删除设备记录。 |
| `account` | 会话 | 用户名、设备数、上限、创建时间。 |
| `change_password` | 会话 + 旧密码 | 更新 PBKDF2 记录，注销其他会话。 |
| `logout` | 会话 | 删除当前会话。 |

会话令牌为 32 字节随机值；服务端只保存 SHA-256 哈希，30 天过期。网页使用
`HttpOnly; Secure; SameSite=Strict` Cookie；手机把令牌放进加密信封的 `session` 字段。
所有请求检查 `Origin`（存在时必须同源）和 `Content-Type: application/json`。

### 4.3 失败与限流

- 单请求体上限 128 KiB；RPC 处理 30 秒超时。
- 每 IP 每分钟最多 120 次 RPC；登录/注册每 IP 每分钟最多 10 次；失败登录按用户名做
  递增等待（内存记录，重启清零）。
- 错误码不区分“用户不存在”和“密码错误”，统一 `invalid_credentials`。
- 服务端日志只记录方法、路径、状态和耗时，不记录查询串、请求体、IP 归属或识别码。

## 5. 数据与磁盘布局

```text
<root>/
  state.json               # 0600，账号、设备标签、会话、加密配置
  keys/
    pepper                 # 0600，32 字节 HMAC 密钥
    vault.key              # 0600，32 字节磁盘配置主密钥
    envelope.key           # 0600，RSA-3072 信封私钥（PKCS#8 PEM）
    signing.key            # 0600，RSA-3072 签名私钥（PKCS#8 PEM）
  tls/
    cert.pem               # 自签名证书，0644
    key.pem                # 0600
```

`state.json` 结构版本 1：

```json
{
  "version": 1,
  "accounts": [{
    "id": "...", "username": "alice", "username_key": "alice",
    "password_salt": "...", "password_hash": "...", "password_iterations": 310000,
    "created_at": 0,
    "devices": [{
      "id": "...", "name": "My phone",
      "tag_imei": "<hmac hex>", "tag_serial": "<hmac hex>",
      "public_key": "<base64 SPKI>",
      "zerotier": {"nonce": "...", "ciphertext": "..."},
      "created_at": 0, "last_seen": 0
    }]
  }],
  "sessions": [{
    "token_hash": "<sha256 hex>", "account_id": "...",
    "created_at": 0, "expires_at": 0, "kind": "web"
  }]
}
```

所有写入使用同目录临时文件 + `fsync` + 原子 rename + 目录 `fsync`。服务端单进程运行，
文档明确不要对同一 root 启动两个实例。设备标签使用 HMAC，`state.json` 中不出现 IMEI、
序列号、ZeroTier 网络 ID 或 identity 明文。

## 6. 手机端流程

### 6.1 首次注册

1. 服务器 URL 和 TLS 指纹预置在 `AuroraProxy` 的 `AccountStore`：
   `https://103.11.76.29/aurorazt` + 固定证书指纹，用户无需输入。
2. App 申请 `READ_PHONE_STATE`，读取 IMEI（`TelephonyManager.getImei()`）和序列号
   （`Build.getSerial()`，失败回退 `ro.serialno`）。两者为空则明确报错，不生成假 ID。
3. 应用生成/读取 Android Keystore RSA 密钥，调用 `lookup`；未注册时显示注册表单。
4. 用户输入用户名、密码、ZeroTier 网络 ID。App 通过 `ZeroTierClient` 启动网络，等待
   `nodeIdHex` 生成，再 `readIdentity()` 取得 270 字符节点身份。
5. App 把 `{network_id, node_id, identity, allow_global:false}` 与账号信息一起 `register`。
6. 服务端保存账号和设备，返回会话与配置；App 用 Keystore AES 保存，并把网络写入代理的
   ZeroTier 网络列表。

### 6.2 重装/清数据

1. 新的 Keystore 密钥与服务器记录不一致，`lookup` 返回 `reauth_required`。
2. 用户输入账号密码；`login` 携带新的设备公钥。服务端确认 IMEI+序列号属于该账号后，
   更新公钥并把 ZeroTier 配置加密给新公钥。
3. 应用调用 `stop()` → `installIdentity(identity, true)` → `start(networkId, false,
   nodeId)`，恢复同一个已授权节点，无需控制器再次审批。

### 6.3 开机自动入网

- `ProxyBootReceiver` 在 `BOOT_COMPLETED` 时读取 `AccountStore`；有账户配置时先调用
  `ZeroTierAccountClient.restore()`，失败才回退到代理原有的 `autoConnectOnBoot` 网络。
- 应用启动时 `ProxyViewModel.restoreAccountConfigQuietly()` 同样优先恢复账户配置。
- 配置来自账号服务器时，网络会写入代理的 ZeroTier 网络列表并设为 active；没有配置时才
  用识别码查询服务器。
- 测试机只更新 APK 时，`READ_PRIVILEGED_PHONE_STATE` 需要用 root 临时 `pm grant`；正式
  ROM 构建由 `privapp-permissions-aurora-proxy.xml` 授予。

### 6.4 应用界面

“账户”页在 AuroraProxy 底部导航中，使用代理现有的 Material3/Prism 卡片与字体：

- 顶部账户卡：未绑定/本机已保存配置/已登录、服务器 URL、固定 TLS 指纹、设备数。
- 未绑定：IMEI + 序列号“检测并自动入网”；用户名、密码、Network ID；“注册并添加”、
  “登录并恢复”。
- 已绑定：恢复并入网、退出账号、删除本设备。
- 页面会显示服务器返回的具体错误（未注册、密钥变化、TLS 不匹配、设备上限等）。
- 不显示 IMEI/序列号全值；不显示节点 identity。

## 7. ROM 接线

| 角色 | 路径 |
|------|------|
| 代理应用账户页 | `vendor/auroraos/proxy/app/src/main/kotlin/org/auroraaosp/proxy/account/`、`ui/ZeroTierAccountComponents.kt` |
| 代理产品包 | `vendor/auroraos/proxy/product.mk`（`AuroraProxy`） |
| 代理特权权限 | `vendor/auroraos/proxy/init/privapp-permissions-aurora-proxy.xml` |
| 服务端源码 | `vendor/auroraos/zt-account/server/` |
| 部署文件 | `vendor/auroraos/zt-account/deploy/`（systemd、Caddy 片段、直连说明） |
| 独立 App 参照 | `vendor/auroraos/zt-account/app/`（保留但不再是交付入口） |
| 服务端构建 | `scripts/build-aurora-zt-account-server.sh` |
| 静态检查 | `scripts/check-aurora-zt-account.py` |

- `AuroraProxy` 已存在平台签名、`system_ext/priv-app`、`READ_PHONE_STATE` 请求和
  `ZeroTierClient`；本次新增 `READ_PRIVILEGED_PHONE_STATE` 及对应 privapp allowlist。
- 账户页复用代理已有的 `ZeroTierClient`（Binder `aurora_zerotier`），不新增 SELinux 域。
- 直连部署：Caddy `https://103.11.76.29` 的 `tls` 证书放在 Caddyfile 最前面；
  `handle_path /aurorazt/*` 反代到 `127.0.0.1:18443`。具体命令见
  `vendor/auroraos/zt-account/deploy/README.md`。
- 正式构建：`m AuroraProxy`；测试机可 `adb install -r` 并 root 授权两个电话权限。

## 8. 验证

主机（2026-12-11 已执行）：

```bash
bash scripts/build-aurora-zt-account-server.sh
python3 scripts/check-aurora-zt-account.py
cd vendor/auroraos/zt-account/server
NODE_TLS_REJECT_UNAUTHORIZED=0 node test_web_e2e.mjs https://127.0.0.1:18443
```

已通过：

- Go `go test ./...` 与 `go vet ./...`，覆盖注册、查询、换 Key 重新绑定、10 台上限、冲突、
  Cookie 会话、改密、重放、篡改、磁盘不泄露明文、文件权限、重启后账号/会话/配置恢复。
- Node `web_test.mjs`：浏览器端信封加密、验签、篡改拒绝。
- Chromium + chromedriver：真实页面加载、WebCrypto 请求、注册、登录、改密、退出。
- `test_web_e2e.mjs`：浏览器信封代码对真实 Go 服务完成“注册空账号 → 登录 → 添加设备 →
  同 Key 查询 → 换 Key 拒绝 → 设备列表 → 删除”。
- `--bind 127.0.0.1 --port 18443` 只出现一个 TCP listener；网页、`/api/v1/keys`、
  `/api/v1/rpc` 均由同一端口提供；响应头为 HTTP/2。
- 四平台服务端交叉编译产物已生成到 `out/zt-account/`。

Android / VPS / 真机：

- **Soong `m AuroraProxy` 通过**：产物
  `source/out/target/product/cerro/system_ext/priv-app/AuroraProxy/AuroraProxy.apk`
  （7.2 MiB），含“账户”页、`AccountApiClient`、`AccountDeviceKey`、`ZeroTierAccountClient`
  和 `privapp-permissions-aurora-proxy.xml`。
- 独立 `AuroraZTAccount` 仍可构建（资源/Java/Kotlin/DEX/平台签名、Soong 均通过），但本次
  交付入口改为 AuroraProxy 的账户页。
- VPS：`aurorazt.service` active，内部 `127.0.0.1:18443`；Caddy 443 的
  `https://103.11.76.29/aurorazt/` 返回 `{"ok":true,"protocol":1}`。直连 IP 证书
  SHA-256 为 `343491e1639c781b9fcc047fd3c673f7c6ca359c44ffb59f63afd210bebbb432`，
  App 预置同一指纹。`rong.yill.fyi` 的 Cloudflare 路径保留但本轮手机不用。
- 真机（NX721J / AuroraAOSP 17.0.184，移动网络）：
  - 账户页正确显示预置服务器 `https://103.11.76.29/aurorazt` 和 TLS 指纹。
  - 读取 IMEI/序列号成功；点“检测并自动入网”返回“此设备尚未注册”。
  - 使用数字用户名/密码/Network ID 注册成功，页面显示“已登录”“设备 1 / 10”
    和“注册成功，已加入网络 8056002200010001”。
  - 清空 App 账户偏好后重新检测，服务器按同一 Keystore 公钥返回配置，页面显示
    “已恢复网络 8056002200010001”；证明 lookup、PKCS#1 信封、AES-GCM、签名校验、
    节点身份恢复链路在真机可用。
  - 截图：`out/zt-account/proxy-account.png`。
- **未完成**：登录已有账号的 UI 路径、退出/删除按钮、开机 `ProxyBootReceiver` 自动恢复
  尚未逐项做真机回归；测试机通过 root `pm grant` 临时授予 `READ_PRIVILEGED_PHONE_STATE`，
  正式 ROM 需由 privapp allowlist 安装。

覆盖：

- 注册 → 同 Key 查询返回配置；换 Key 查询只返回 `reauth_required`；密码登录后重新绑定并
  返回配置。
- 用户名/识别码冲突、错误密码、10 台上限、删除设备、会话失效、修改密码。
- 信封篡改、错误签名、重放 nonce/时间戳、超大请求体。
- `state.json` 不含 IMEI、序列号、网络 ID、identity 明文；无权限读取 `keys/` 时无法解密。
- 单端口：只创建一个 TCP listener；网页、`/api/v1/keys`、`/api/v1/rpc` 同端口访问。

待验收：

- 登录已有账号（device_unregistered / 已绑定）的 UI 路径。
- 退出账号、删除本设备。
- 重启后的 `ProxyBootReceiver` 自动恢复。
- 证书重新生成后的 App 指纹更新流程。

## 9. 已知限制与后续

- 服务端在内存中可以解密 ZeroTier 配置；零知识版本需要额外的恢复密钥设计。
- 直连部署使用自签名证书 + App 固定指纹；重新生成 `/etc/caddy/aurorazt-ip.crt` 后必须更新
  `AccountStore.DEFAULT_FINGERPRINT` 并重编 `AuroraProxy`，否则 App 会拒绝连接。
- 直连 IP 在部分网络（例如未开代理的家庭 Wi-Fi）可能不可达；手机移动网络已验证可用。
  需要更通用的可达性时再加回 Cloudflare/域名路径。
- 浏览器直接访问 `https://103.11.76.29/aurorazt/` 会看到自签名证书警告；App 不受影响。
- 服务端 `/api/v1/keys` 的 `tls_fingerprint` 为空（Go 内部 no-tls）；App 以固定证书指纹为
  信任根，空值被接受。
- 忘记密码无法自助恢复；账号创建后不建议更换服务器根目录，否则旧记录丢失。
- 首次注册抢注、Root/改机伪造 IMEI/序列号无法完全防御；这是私有/个人服务的边界。
- 服务端是单进程 JSON 存储，适合个人/家庭规模；多实例和高并发需要数据库与共享会话。
- 正式 ROM 必须安装新的 `privapp-permissions-aurora-proxy.xml`；只更新 APK 时测试机需
  root 临时授权。
- 登录已有账号、退出/删除、开机恢复和证书轮换仍需真机逐项验收。
