# Aurora ZeroTier Account

单端口 ZeroTier 信息托管：服务端 + 网页 + Android 系统应用。手机用 IMEI + 序列号识别，
注册过的设备可以从服务器取回网络 ID 和节点身份并自动恢复入网；一个账号最多 10 台设备。

## 目录

| 路径 | 内容 |
|------|------|
| `server/` | Go 单文件 HTTPS 服务端，内嵌网页；开发/部署见 [server/README.md](server/README.md) |
| `app/` | 独立 `AuroraZTAccount` 参照应用（Kotlin，平台控件），当前交付入口是 AuroraProxy 的账户页 |
| `deploy/` | 直连 VPS 的 systemd、Caddy 片段和部署说明 |
| `product.mk` | `PRODUCT_PACKAGES += AuroraZTAccount` |
| `../../scripts/prepare-aurora-zt-account.py` | 把应用复制进 ROM 构建树，接产品包和 seapp 映射 |
| `../../scripts/build-aurora-zt-account-server.sh` | 服务端测试和四平台构建 |
| `../../scripts/check-aurora-zt-account.py` | 资源、manifest、权限、SELinux 和主机测试的静态检查 |

## 服务端

```bash
bash scripts/build-aurora-zt-account-server.sh
```

当前 VPS 部署是 **Caddy 443 单公网端口** + 内部 `127.0.0.1:18443`：

- 公网：`https://103.11.76.29/aurorazt/`
- 内部：`aurora-zt-account serve --root /var/lib/aurorazt --bind 127.0.0.1 --port 18443 --no-tls`
- 证书：`/etc/caddy/aurorazt-ip.crt`，App 固定 SHA-256
  `343491e1639c781b9fcc047fd3c673f7c6ca359c44ffb59f63afd210bebbb432`
- 部署细节见 [deploy/README.md](deploy/README.md)。

不用 Caddy 时也可以让 Go 直接监听 443 并自带证书；单端口要求不变。

## Android

当前入口是代理应用 `AuroraProxy` 的“账户”页：

```bash
source build/envsetup.sh
lunch aurora_cerro-cp2a-userdebug
m AuroraProxy
```

APK 在 `out/target/product/cerro/system_ext/priv-app/AuroraProxy/AuroraProxy.apk`。账户页
预置直连 VPS URL 和证书指纹，复用代理已有的 `ZeroTierClient`。正式构建需要新的
`privapp-permissions-aurora-proxy.xml` 授予：

- `android.permission.READ_PRIVILEGED_PHONE_STATE`
- `android.permission.READ_PHONE_STATE`（运行时授予）

代理应用已经能调用 `aurora_zerotier`，账户页直接复用它的 `ZeroTierClient`，不需要新增
SELinux 域。测试机只更新 APK 时可用 root 临时 `pm grant`。

## 手机流程

1. 打开 AuroraProxy → “账户”；URL 和 TLS 指纹已预置。
2. 点“检测并自动入网”：读取 IMEI/序列号，生成 Android Keystore RSA 密钥，向
   `/api/v1/rpc` 发加密查询。
3. 未注册：输入用户名、密码、ZeroTier 网络 ID，应用先让系统服务生成节点身份，再注册。
4. 已注册且本机 Key 未变：直接取回配置，调用 `ZeroTierClient.installIdentity` 和
   `start` 恢复同一节点。
5. 已注册但本机 Key 变了（清数据/重装）：输入账号密码重新绑定，再恢复配置。
6. 开机：`ProxyBootReceiver` 优先用本地加密配置恢复；应用启动时
   `ProxyViewModel.restoreAccountConfigQuietly()` 也会恢复。

## 安全与限制

- 传输：TLS 1.2+ 自签名证书 SHA-256 指纹固定；Web 用 RSA-OAEP、Android 代理应用用
  RSA PKCS#1 v1.5 包裹随机 AES-256-GCM 密钥；响应带 RSA 签名。
- 磁盘：IMEI/序列号只存 HMAC 标签；ZeroTier 配置用独立主密钥 AES-256-GCM 加密；
  密码用 PBKDF2-HMAC-SHA256（310000 次）；日志不记录请求体或识别码。
- 服务端在内存中可以解密 ZeroTier 配置，以便换 Key 后重新加密；不是零知识设计。
- 没有找回密码；忘记密码需要管理员停机处理。首次注册可能被知道 IMEI/序列号的人抢注；
  服务端只暴露 443 的 `/aurorazt` 路径，并依赖 App 固定证书指纹。
- 网页删除设备只删除服务器记录；手机上的本地加密配置不会被远程擦除，仍可能继续入网。
- 当前已部署到 VPS，并在 NX721J 真机完成注册、自动查询与恢复；登录、退出/删除和开机恢复待回归。详见功能文档。

## 文档

- [功能设计与验证记录](../../docs/features/20261211-zerotier-account-server.md)
- [服务端使用说明](server/README.md)
