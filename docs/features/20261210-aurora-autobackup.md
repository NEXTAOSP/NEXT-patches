# Aurora Backup：独立 ZeroTier 目录备份

| 项目 | 内容 |
|------|------|
| 日期 | 2026-12-10 |
| 状态 | 源码接入 / 主机测试与 TLS 回环通过 / Android 快速编译与签名 APK 通过 / Soong 目标待重试 / 真机未验收 |
| 入口 | `vendor/auroraos/autobackup/`；预装应用 `AuroraBackup` |
| 依赖 | 系统 `aurorazt0`（`aurora_zerotier_system` / Aurora 代理）；不依赖 NectarLink、libzt 或 `VpnService` |

## 1. 目标与边界

用户需要一个单独的自动备份工具：在手机上选择若干目录，按计划把变化推送到另一台设备，利用 AuroraAOSP
已经具备的系统级 ZeroTier 网络，而不是再建第二条 VPN 或复用 Aurora 互联应用。

本轮交付：

- 手机端独立应用：目录选择、周期计划、手动触发、增量上传、断点续传、进度与结果通知。
- 另一台设备上的独立接收端：单文件 Go 程序，支持 Linux / Windows / macOS；HTTPS 自签名证书与指纹固定、
  令牌鉴权、内容寻址存储、快照保留、列表、校验和恢复。
- ROM 产品接线和可重放的准备脚本。

明确不做：

- 不做文件浏览、分享、相册同步、应用数据备份或系统配置备份。
- 不替用户启动/停止 ZeroTier；组网仍由 Aurora 代理负责。
- 不实现 Multi-Device 目录发现、二维码配对或互联会话。
- 不保存手机端令牌到主机；主机只保存自己的访问令牌。

与 [Aurora 互联规划](../AURORA-INTERCONNECT.md) 第 5 节的关系：文件备份仍不属于 NectarLink；
本工具是独立实现，协议、存储和 UI 均不复用互联的个人云代码。

## 2. 架构

```text
┌──────────────────────────── 手机 ────────────────────────────┐
│ AuroraBackup                                                  │
│  MainActivity ── SharedPreferences（令牌用 Keystore AES-GCM） │
│       │                                                        │
│  JobScheduler ── BackupJobService ── SyncService（dataSync）  │
│                                         │                      │
│                              SyncEngine ── SAF TreeScanner     │
│                                         │                      │
│                              HostClient（HTTP/HTTPS，直连）    │
└─────────────────────────────────────────┼──────────────────────┘
                                          │ 内核路由
                                    aurorazt0（系统 TAP）
                                          │
┌──────────────────────────── 另一台设备 ─┼──────────────────────┐
│ aurora-backup-host（Go 单文件）           │                      │
│  HTTP(S) API ── Vault：blobs + snapshots + runs               │
└───────────────────────────────────────────────────────────────┘
```

手机端只通过 `NetworkInterface` 读取 `aurorazt0` 的地址和网段，并用普通 TCP/HTTP 连接主机。请求使用
`Proxy.NO_PROXY`，避免系统 HTTP 代理把流量带离 ZeroTier 路由。应用不调用 `IZeroTierSystem` Binder，
因此不需要平台签名权限或新的 SELinux 域；只要系统守护进程已创建 TAP 并下发路由即可工作。

## 3. 协议与存储

协议版本 1，所有请求使用 `Authorization: Bearer <token>`：

- `GET /v1/info`：协议、版本、配额、单文件上限、文件数上限、保留数。
- `PUT /v1/runs/{run}`：客户端生成 32 位十六进制 run id，幂等创建或恢复上传。
- `PUT /v1/runs/{run}/files/{key}?offset=&total=`：追加 8 MiB 分块；`offset` 与服务器已有字节数不一致时
  返回 `409 offset_mismatch` 和 `received`，客户端从该偏移继续。
- `POST /v1/runs/{run}/commit`：校验每个暂存文件的实际大小，计算 SHA-256，按摘要写入内容寻址存储，
  原子发布 `snapshots/<run>/manifest.json`，更新最新指针并按保留策略清理。
- `GET /v1/runs`、`GET /v1/runs/{run}`、`GET /v1/sources/{source}/latest`：浏览。
- `DELETE /v1/runs/{run}`、`DELETE .../files/{key}`：放弃未提交内容。

快照清单只包含 `path`、`size`、`mtime`、`sha256`。路径必须是规范化相对 POSIX 路径；拒绝绝对路径、
`..`、空段、控制字符和反斜杠。同一快照内路径不可重复。提交时如果引用了已被清理的对象，返回
`409 missing_blobs` 和路径列表，客户端重新上传后重试。

存储布局：

```text
vault/
  config.json / token / cert.pem / key.pem
  state.json
  blobs/<sha256>
  snapshots/<run>/manifest.json
  runs/<run>/{meta.json,files/<key>}
```

主机默认每个目录保留 10 个快照，可配置配额和单文件上限。清理时先删除旧快照，再回收不再被任何保留快照
引用的 blob。所有幂等写使用临时文件 + `fsync` + 原子替换。

## 4. 增量、续传与一致性

- 手机端在 `filesDir/sync-store.json` 保存每个目录上次成功提交的路径索引（大小、修改时间、SHA-256）。
- 大小和修改时间都相同且摘要完整时，只发清单条目，复用主机已有对象；否则按
  `path|size|mtime` 生成稳定的文件 key，从服务器返回的 `received` 偏移开始续传。
- 每个目录的 pending run id 持久化；进程退出、断网或重启后继续同一 run。若该 run 已提交
  （例如提交成功但响应丢失），主机返回 `run_committed`，应用自动换新 run。
- 上传前和上传后重新读取 SAF 元数据；文件变化时删除暂存并重试，连续变化则本次失败、下次再试。
- 每个目录独立提交；一个目录失败不会回滚其他目录，也不会阻止其他目录。
- 主机提交是幂等的：重复提交返回已发布清单；提交与状态写入之间崩溃时，重试会修复最新指针。

## 5. 调度、前台服务与通知

- `JobScheduler` 周期任务：1 / 6 / 12 / 24 / 72 小时，`setPersisted(true)`，网络类型 `ANY`，指数退避。
- `BOOT_COMPLETED` 和 `MY_PACKAGE_REPLACED` 重新登记任务；设置保存时立即重排。
- 到期任务在 `requireZeroTier` 开启时先检查 `aurorazt0`，不可用就跳过，不自行入网。
- 实际传输在 `SyncService` 中执行，声明 `foregroundServiceType="dataSync"`，持 6 小时上限的
  `PARTIAL_WAKE_LOCK`；进度通知节流到约每 500 ms 一次，结束后发结果通知。
- 通知不显示令牌或主机地址；进度只显示计数，错误提示可能包含目录或文件名。通知权限被拒时后台任务仍可运行，
  但通知可能只在系统任务管理器可见。

## 6. 安全

- 主机访问令牌为 32 字节随机值，只存于 `vault/token`（0600）；初始化时显示一次。
- 手机端令牌用 Android Keystore AES-256-GCM 加密后存 SharedPreferences；清数据或 Keystore 失效后需要重新输入。
- HTTPS 默认使用自签名证书 + 手机端固定 SHA-256 指纹；指纹固定时跳过主机名校验，因为自签名证书通常不含
  目标 IP。未填指纹时走系统 CA 和主机名校验。
- 主机只监听显式指定的地址；文档要求绑定 ZeroTier 地址并且不要做公网端口转发。
- 明文 HTTP 模式可用，但同一 ZeroTier 网络内的节点能看到令牌和内容，建议启用 HTTPS。
- 恢复端拒绝目标目录之外的路径；每块恢复都校验摘要。

## 7. 构建与 ROM 接线

```bash
# 应用：复制到构建树，并在 vendor/uwu/config/common.mk 增加产品 include
python3 scripts/prepare-aurora-autobackup.py
source build/envsetup.sh
lunch aurora_cerro-cp2a-userdebug
m AuroraBackup

# 主机：测试 + vet + 四个桌面目标
bash scripts/build-aurora-autobackup-host.sh
```

- Soong 模块：`vendor/aurora-autobackup/app/Android.bp`，`system_ext_specific: true`，平台证书，
  `minSdk 33` / `targetSdk 35`。
- 产品包：`vendor/aurora-autobackup/product.mk` 的 `PRODUCT_PACKAGES += AuroraBackup`。
- 应用不申请平台特权、不新增 SELinux 策略、不加入 `priv-app`。

## 8. 验证记录

2026-12-10：

- 主机 `go test ./...`、`go vet ./...` 与 `go test -race ./...` 通过：续传偏移与 `received`、
  提交幂等、缺块、路径穿越、重复路径、配额、保留期与 blob 回收、空文件、状态文件恢复、恢复内容。
- `bash scripts/test-aurora-autobackup-host.sh` TLS 端到端通过（鉴权、续传、提交、verify、restore、
  提交后写入拒绝）。
- TLS 回环实测：`init --tls` 生成证书与指纹；配对 JSON 权限 0600；未授权 401；`/v1/info`；
  创建 run；两段上传；离线状态查询；提交；`list/show/verify/restore`；提交后写入返回
  `409 run_committed`。恢复文件内容与 SHA-256 匹配。
- 发现并修复：提交后 run 目录被删除，分块请求曾因父目录不存在返回 500；现在统一返回
  `run_committed`，客户端换新 run。
- Android 资源/Kotlin/D8 主机侧快速检查通过：`scripts/check-aurora-autobackup-app.sh`
  （aapt2 链接、kotlinc、D8，56 个类），并用平台证书签出 `out/autobackup/AuroraBackup.apk`
  （证书 SHA-256 `c8a2e9bc…92ab8`，与已构建系统应用一致）。
- Soong：`AuroraBackup kotlinc` 步骤在 system SDK 下实际通过；首次 R8 因 `proguard-rules.pro` 的 `//` 注释失败，
  已改为 `#`。随后 `m AuroraBackup` 重试被另一个并发 `AuroraZTAccount` 构建持有的 `source/out/.lock` 阻塞，
  因此未取得 Soong 产出的最终 APK。产品 include 已写入 `source/vendor/uwu/config/common.mk`，待无锁时重跑
  `m AuroraBackup` 即可。
- **未验收**：真机 `aurorazt0` 传输、SAF 目录授权与撤销、Keystore 存取、JobScheduler 在重启/低电量/
  休眠后的行为、前台 `dataSync` 服务在后台调度中的启动限制、通知权限、TLS 指纹固定、断网续传和
  大文件/大目录性能。当前没有连接设备，不能宣称端到端可用。

## 9. 已知限制与后续

- 空目录、符号链接、权限/所有者/扩展属性不保留。
- 文件名含反斜杠或控制字符会被跳过；SAF 无法给出大小的文件跳过。
- 新文件超过主机单文件上限时跳过；已备份文件增长超过上限时本次不提交，保留上一份快照。
- 同一目录 URI 不要在两台手机上同时作为同一 source 备份。
- 不提供手机端浏览/恢复；恢复在主机命令行完成。
- 后续可选：取消按钮、Wi-Fi/充电约束、只备份指定扩展名、手机端查看快照、主机 systemd 单元和
  Android/Termux 说明。
