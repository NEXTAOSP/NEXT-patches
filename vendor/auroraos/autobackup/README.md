# Aurora Backup（独立 ZeroTier 目录备份）

一个与 Aurora 互联 / NectarLink **无关**的独立备份工具：

- **手机端**：`AuroraBackup` Android 应用。用系统文件选择器选择目录，按小时级计划把变更文件通过系统内置的
  ZeroTier 网卡 `aurorazt0` 推送到另一台设备。
- **另一台设备**：`aurora-backup-host`。单个可执行文件，接收文件、保存不可变快照、按保留策略清理，并可列出或恢复快照。

手机端不创建 VPN，不调用 `VpnService`，也不依赖互联应用的 libzt。ZeroTier 连接由系统
`aurora_zerotier_system` / Aurora 代理提供；本工具只使用内核已经下发的 `aurorazt0` 路由。

## 目录

| 路径 | 内容 |
|------|------|
| `app/` | Android 应用源码（Kotlin + 平台控件，无 AndroidX） |
| `host/` | Go 主机接收端（标准库，无第三方依赖） |
| `product.mk` | ROM 产品接入：`PRODUCT_PACKAGES += AuroraBackup` |
| `scripts/prepare-aurora-autobackup.py` | 把应用复制到 `source/vendor/aurora-autobackup` 并接入产品 |
| `scripts/build-aurora-autobackup-host.sh` | 交叉编译 Linux / Windows / macOS 主机程序 |

## 构建

### Android

```bash
python3 scripts/prepare-aurora-autobackup.py
source build/envsetup.sh
lunch aurora_cerro-cp2a-userdebug
m AuroraBackup
```

APK 位于 `out/target/product/cerro/system_ext/app/AuroraBackup/AuroraBackup.apk`，并已加入产品包。
应用使用平台证书签名，安装在 `/system_ext/app`。

### 主机

```bash
bash scripts/build-aurora-autobackup-host.sh
```

产物在 `out/autobackup/`：

- `aurora-backup-host-linux-amd64`
- `aurora-backup-host-linux-arm64`
- `aurora-backup-host-windows-amd64.exe`
- `aurora-backup-host-darwin-arm64`

只依赖 Go 标准库；构建脚本会先执行 `go test` 和 `go vet`。

## 主机初始化

在接入 ZeroTier 的那台设备上：

```bash
./aurora-backup-host-linux-amd64 init \
  --root ~/aurora-backup-vault \
  --bind 10.186.55.5 \
  --port 8787 \
  --tls \
  --export-pairing ~/aurora-backup-pairing.json
```

- `--bind` 必须是主机的 ZeroTier 地址（`ip addr` 中 `aurorazt0` 上的地址），不要填 `0.0.0.0` 作为日常用法。
- `--tls` 会用 `openssl` 生成自签名证书，并打印 SHA-256 指纹。手机端填同一指纹。
- 输出中的令牌只显示一次，同时写在 `vault/token`（权限 0600）。`--export-pairing` 生成包含令牌的配对 JSON，请通过可信方式交给手机。
- 不加 `--tls` 时使用明文 HTTP；ZeroTier 传输本身加密，但同一虚拟网络内的其他节点可以看到流量，建议启用 HTTPS。

启动：

```bash
./aurora-backup-host-linux-amd64 serve --root ~/aurora-backup-vault
```

主机默认监听 `--bind` 指定的地址。只放行 ZeroTier 接口到这个端口的入站连接；不要把端口转发到公网。

### Windows / macOS

使用对应的可执行文件，命令相同。Windows 上建议为 vault 目录单独设置访问权限，并只在 ZeroTier 网卡对应的防火墙配置文件中放行端口。

## 手机端配置

1. 在 Aurora 代理里连接 ZeroTier 网络，确认 `aurorazt0` 有地址（应用首页会显示）。
2. 打开 **Aurora 备份**，填写主机 ZeroTier 地址、端口、令牌；HTTPS 时填证书指纹。也可以点
   **导入配对文件** 选择主机用 `--export-pairing` 生成的 JSON，核对后再保存。
3. **添加目录**：使用系统目录选择器，授予持久读取权限。可添加多个目录。
4. 选择周期（每小时 / 6 小时 / 12 小时 / 每天 / 每 3 天），保存设置。
5. 先点 **测试连接**，再点 **立即备份** 做第一次完整上传。

定时任务由 `JobScheduler` 持久化，重启后由 `BOOT_COMPLETED` 恢复；实际执行时间由系统决定，只在用户解锁后运行。
每次执行使用前台 `dataSync` 服务，通知显示进度。ZeroTier 未连接时计划任务会跳过，不会自行启动组网。

## 主机操作

```bash
# 列出快照
aurora-backup-host list --root ~/aurora-backup-vault

# 查看某个快照的文件
aurora-backup-host show --root ~/aurora-backup-vault --run <run-id>

# 恢复到一个空目录（已存在同尺寸文件会跳过）
aurora-backup-host restore --root ~/aurora-backup-vault --run <run-id> --dest /path/to/restore

# 校验所有快照的哈希
aurora-backup-host verify --root ~/aurora-backup-vault

# 手动清理旧快照和未引用对象
aurora-backup-host prune --root ~/aurora-backup-vault
```

默认每个目录保留最近 10 个快照，可在 `init` 时用 `--keep-runs` 调整。快照提交后旧快照按保留策略自动清理。

## 数据布局

```text
vault/
  config.json            监听地址、配额、TLS 开关
  token                  32 字节随机令牌（0600）
  cert.pem / key.pem     TLS 时存在
  state.json             每个目录的最新快照
  blobs/<sha256>         内容寻址的文件内容
  snapshots/<run>/manifest.json
  runs/<run>/            未提交的上传暂存
```

快照只记录路径、大小、修改时间和内容摘要；同一内容只存一份。恢复时逐块核对 SHA-256。

## 协议

| 方法 | 路径 | 作用 |
|------|------|------|
| GET | `/v1/info` | 协议版本、配额、单文件上限 |
| PUT | `/v1/runs/{run}` | 幂等创建/恢复一次上传（客户端生成 run id） |
| GET | `/v1/runs/{run}/files/{key}` | 已收到的字节数，用于续传 |
| PUT | `/v1/runs/{run}/files/{key}?offset=&total=` | 追加 8 MiB 分块 |
| DELETE | `/v1/runs/{run}/files/{key}` | 丢弃某个文件的分块 |
| POST | `/v1/runs/{run}/commit` | 校验并原子发布快照 |
| GET | `/v1/runs` / `/v1/runs/{run}` / `/v1/sources/{source}/latest` | 浏览 |
| DELETE | `/v1/runs/{run}` | 放弃未提交的上传 |

所有请求带 `Authorization: Bearer <token>`。路径必须是规范化的相对 POSIX 路径；拒绝 `..`、绝对路径、控制字符和反斜杠。
同一快照不能有重复路径。提交时按内容哈希去重；引用已被清理的旧对象会返回 `missing_blobs`，客户端重新上传后重试。

## 增量与恢复

- 手机端在应用私有目录保存每个目录上次成功提交的 `路径 → 大小/修改时间/SHA-256` 索引。
- 大小和修改时间都相同且存在摘要时只发清单；否则按 `路径|大小|修改时间` 生成稳定的文件 key 并分块上传。
- run id 和已上传偏移在进程退出、断网或重启后保留；下一次继续同一 run。
- 文件在上传期间发生变化会删除暂存并重试；连续变化则本次失败、下次再试。
- 快照按目录独立提交；某个目录失败不会阻止其他目录。

## 明确限制

- 只备份普通文件。空目录、符号链接、权限、所有者、扩展属性不保留。
- SAF 提供方不提供大小或读取权限的文件会跳过，并在状态中报告。
- 超过主机 `--max-file-gib` 的文件跳过。
- 文件名包含反斜杠或控制字符时跳过（主机拒绝这些路径）。
- 同一目录不要在多个手机上使用同一个 source 同时备份；source 由目录 URI 派生，不包含设备名。
- 主机不保存令牌以外的身份信息；令牌泄露等同于备份写权限。轮换令牌需要重新 `init` 或手工替换 `vault/token` 并重启。
- 恢复时目标目录中的已有文件若大小相同会被跳过，不比较内容；需要强制覆盖时使用 `--force`。
- 主机只在启动时绑定地址；ZeroTier 地址变化后需要重启主机。
- Android 15 对 `dataSync` 前台服务有 6 小时上限；超长任务会被系统停止，下一次计划从已上传偏移继续。
- Windows 与 macOS 二进制的交叉编译已通过，但只在本机 Linux 上做了协议与 TLS 回环验证。

## 验证状态

- Go 主机：`go test ./...` 和 `go vet ./...` 通过，覆盖续传偏移、提交幂等、缺块、路径穿越、配额、保留和恢复。
- 主机 TLS 回环：初始化、配对指纹、鉴权、分块上传、提交、`list/show/verify/restore`、提交后写入拒绝均已实际执行。
- Android：`scripts/check-aurora-autobackup-app.sh` 通过（aapt2、kotlinc、D8，56 个类），
  `out/autobackup/AuroraBackup.apk` 已用平台证书签名；Soong 的 Kotlin 步骤通过，最终 R8 重试被并发
  `AuroraZTAccount` 构建持有的 `out/.lock` 阻塞，未取得 Soong 最终 APK。
- 未连接真机，因此文件选择器、Keystore、JobScheduler、前台通知和 `aurorazt0` 端到端传输仍需设备验收。
