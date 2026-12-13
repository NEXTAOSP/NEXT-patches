# Aurora ZeroTier Account server

单端口 HTTPS 服务端，给 `AuroraZTAccount` 系统应用和浏览器网页使用。它保存每台手机的
ZeroTier 网络 ID 与节点身份，用 IMEI + 序列号识别设备；一个账号最多 10 台设备。

- **一个端口**：网页、`/api/v1/keys` 和 `/api/v1/rpc` 全部在同一个 TLS 监听器上。
- **非对称加密**：设备用 Android Keystore RSA 公钥收取响应；信封用 RSA-OAEP 包裹
  AES-256-GCM；响应带 RSA 签名。TLS 证书另有 SHA-256 指纹固定。
- **隐私**：IMEI/序列号只出现在请求内存中，磁盘只保存 HMAC 标签；ZeroTier 配置在磁盘上
  用独立主密钥加密；日志不记录请求体、识别码、令牌或配置。
- **单文件**：Go 标准库，无运行时依赖；网页资源内嵌。

## 编译

```bash
bash scripts/build-aurora-zt-account-server.sh
```

产物在 `out/zt-account/`：

- `aurora-zt-account-linux-amd64`
- `aurora-zt-account-linux-arm64`
- `aurora-zt-account-windows-amd64.exe`
- `aurora-zt-account-darwin-arm64`

也可以直接：

```bash
cd vendor/auroraos/zt-account/server
go test ./...
go vet ./...
go build -trimpath -o aurora-zt-account .
```

## 首次启动

在已经接入 ZeroTier 的电脑上，绑定该电脑的 ZeroTier 地址（不要用 `0.0.0.0`，不要做公网
端口转发）：

```bash
./aurora-zt-account-linux-amd64 serve \
  --root ~/aurora-zt-account-data \
  --bind 10.186.55.5 \
  --port 8443
```

首次启动会生成：

- RSA-3072 信封/签名密钥（`keys/`，0600）
- 32 字节 HMAC pepper 和配置主密钥（`keys/`，0600）
- 自签名 ECDSA P-256 TLS 证书（`tls/`，私钥 0600）
- `state.json`（0600）

启动输出示例：

```text
TLS SHA-256: 3f2a...c9
URL: https://10.186.55.5:8443
Pairing: AURORA-ZT-ACCOUNT-1|https://10.186.55.5:8443|3f2a...c9
```

把这行 Pairing 通过可信途径交给手机，或在手机应用里分别填写 URL 和 TLS SHA-256 指纹。
用浏览器打开同一 URL；自签名证书首次访问需要手动信任。

停止用 Ctrl-C（或 systemd stop），服务端会优雅关闭。

## 日常使用

1. 浏览器打开 `https://<ZeroTier IP>:8443/`，注册账号（网页只创建空账号，不绑定设备）。
2. 手机打开 `AuroraZTAccount`，粘贴配对串，读取 IMEI/序列号，选择“登录并添加设备”；
   输入刚注册的账号和密码，填写 ZeroTier 网络 ID。
3. 应用先让系统 ZeroTier 服务生成节点身份，再上传配置；成功后即可自动入网。
4. 换机/清数据后，应用检测到设备已注册但本机 Key 变化，会要求再输入一次账号密码，
   然后恢复同一个已授权节点。
5. 网页可查看设备数量、网络 ID（不显示节点身份）、删除设备、修改密码、复制配对串。

## 选项

| 选项 | 说明 |
|------|------|
| `--root DIR` | 数据目录，默认 `./aurora-zt-account-data` |
| `--bind ADDR` | 监听地址，默认 `127.0.0.1`；实际使用填 ZeroTier 地址 |
| `--port PORT` | 唯一端口，默认 `8443` |
| `--name NAME` | 显示给客户端的服务器名 |
| `--no-tls` | 仅本机测试用；Android 应用不支持 |
| `--tls-cert/--tls-key` | 使用已有证书（例如正式 CA 证书） |

`pairing` 子命令只打印配对信息：

```bash
./aurora-zt-account-linux-amd64 pairing --root ~/aurora-zt-account-data \
  --bind 10.186.55.5 --port 8443
```

## systemd 示例

```ini
[Unit]
Description=Aurora ZeroTier Account
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
User=aurora
ExecStart=/opt/aurora/aurora-zt-account-linux-amd64 serve \
  --root /var/lib/aurora-zt-account \
  --bind 10.186.55.5 --port 8443
Restart=on-failure
NoNewPrivileges=true
PrivateTmp=true
ProtectSystem=strict
ReadWritePaths=/var/lib/aurora-zt-account

[Install]
WantedBy=multi-user.target
```

## 安全边界

- 服务端在内存中可以解密 ZeroTier 配置，以便设备换 Key 后重新加密。磁盘上只有用
  `keys/vault.key` 加密的密文。
- IMEI/序列号不是秘密；已注册设备只有在请求公钥与注册公钥一致时才收到配置密文。
  换 Key 必须再过账号密码。
- 首次注册可能被知道识别码的人抢注；请只把端口开在私有 ZeroTier 网络，不要公网暴露。
- 忘记密码没有自助找回。需要管理员停机后直接编辑/恢复 `state.json`。
- 单进程 JSON 存储，适合个人/家庭规模；不要对同一 `--root` 同时启动两个实例。
- 备份 `--root` 时同时备份 `keys/`；只备份 `state.json` 无法恢复设备配置。

## 测试

```bash
cd vendor/auroraos/zt-account/server
go test ./...
go vet ./...
node web_test.mjs
```

Go 测试覆盖注册、查询、换 Key 重新绑定、10 台上限、冲突、Cookie 会话、改密、重放、
篡改、磁盘不泄露明文和文件权限。Node 测试覆盖浏览器端信封加密和签名校验。

## 反向代理 / 443 单端口

当前 VPS 的部署不是让 Go 直接监听公网 443，而是：

```text
客户端 → Caddy :443（自签名 IP 证书，App 固定指纹）
       → https://103.11.76.29/aurorazt/*
       → handle_path 去掉 /aurorazt
       → 127.0.0.1:18443（Go --no-tls）
```

启动参数：

```bash
aurora-zt-account serve --root /var/lib/aurorazt --bind 127.0.0.1 --port 18443 \
  --no-tls --name "Aurora ZeroTier Account"
```

- Caddy 必须设置 `X-Forwarded-Proto {scheme}`；Go 用它校验浏览器 `Origin`。
- `handle_path` 会去掉 `/aurorazt` 前缀，所以 Go 仍按 `/api/v1/rpc` 处理。
- 网页资源已改为相对路径，能在任意前缀下加载。
- `--no-tls` 时 `/api/v1/keys` 的 `tls_fingerprint` 为空；App 以自己固定的证书指纹为
  信任根，不依赖该字段。
- 完整部署片段见 `vendor/auroraos/zt-account/deploy/`。
