# 直连 VPS 部署（443 / 无 Cloudflare）

当前测试部署：

- 服务端：`/opt/aurorazt/aurora-zt-account`，systemd 单元 `aurorazt.service`
- 数据：`/var/lib/aurorazt`（`0600` 密钥和 `state.json`）
- 内部监听：`127.0.0.1:18443`，明文 HTTP，只给 Caddy 用
- 公网：`https://103.11.76.29/aurorazt/`，Caddy 终止 TLS 后按路径反代
- 证书：`/etc/caddy/aurorazt-ip.crt` / `.key`，自签名 10 年，SAN 仅 IP
- App 预置：`https://103.11.76.29/aurorazt`
- App 指纹：`343491e1639c781b9fcc047fd3c673f7c6ca359c44ffb59f63afd210bebbb432`

## 一次性初始化

```bash
useradd --system --home-dir /var/lib/aurorazt --create-home --shell /usr/sbin/nologin aurorazt
install -d -m 0755 /opt/aurorazt
install -m 0755 aurora-zt-account-linux-amd64 /opt/aurorazt/aurora-zt-account
install -d -m 0750 -o aurorazt -g aurorazt /var/lib/aurorazt
install -m 0644 deploy/aurorazt.service /etc/systemd/system/aurorazt.service
systemctl daemon-reload
systemctl enable --now aurorazt

openssl req -x509 -newkey rsa:3072 -sha256 -nodes -days 3650 \
  -keyout /etc/caddy/aurorazt-ip.key -out /etc/caddy/aurorazt-ip.crt \
  -subj "/CN=103.11.76.29" -addext "subjectAltName=IP:103.11.76.29,DNS:localhost"
chown root:caddy /etc/caddy/aurorazt-ip.{key,crt}
chmod 640 /etc/caddy/aurorazt-ip.key
chmod 644 /etc/caddy/aurorazt-ip.crt
```

把 `Caddyfile.snippet` 放到 `/etc/caddy/Caddyfile` **最前面**，保留已有站点块，然后：

```bash
caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile
systemctl reload caddy
```

`Caddyfile.snippet` 必须排在前面，因为客户端直接访问 IP 时通常不发 SNI，Caddy 会用第一个站点的证书。`openssl s_client -connect 103.11.76.29:443` 应显示 `CN = 103.11.76.29`。

## 验证

```bash
curl -k https://103.11.76.29/aurorazt/api/v1/health
# {"ok":true,"protocol":1}

curl -k https://103.11.76.29/aurorazt/api/v1/keys
# tls_fingerprint 为空；App 以固定指纹校验 TLS，不依赖该字段
```

手机 App（AuroraProxy 的“账户”页）预置了 URL 和指纹。证书重新生成后必须同步更新：

- `vendor/auroraos/proxy/app/src/main/kotlin/org/auroraaosp/proxy/account/AccountStore.kt`
  的 `DEFAULT_FINGERPRINT`
- 重新 `m AuroraProxy` 并安装

## 权限

正式 ROM 构建会把 `privapp-permissions-aurora-proxy.xml` 装到
`/system_ext/etc/permissions/`，授予 `READ_PHONE_STATE` 与
`READ_PRIVILEGED_PHONE_STATE`。测试机如果只更新 APK，可用 root 临时授权：

```bash
adb shell su -c 'pm grant org.auroraaosp.proxy android.permission.READ_PRIVILEGED_PHONE_STATE'
adb shell pm grant org.auroraaosp.proxy android.permission.READ_PHONE_STATE
```

## 服务端升级

```bash
install -m 0755 aurora-zt-account-linux-amd64 /opt/aurorazt/aurora-zt-account
systemctl restart aurorazt
```

数据目录和 `keys/` 必须保留；只换二进制不会影响账号和已保存配置。
