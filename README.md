# NEXTAOSP

以 **VoltageOS 6.4 / Android 17** 为基线的 Android 定制 ROM，面向日常体验、整体一致性与多机型适配。项目品牌、产品目标、系统属性与构建产物统一为 **NEXTAOSP**；旧 AuroraAOSP 源码树的最终改动归档在 `archive/uwu-final-snapshot-20261217/`。

- GitHub 组织：<https://github.com/NEXTAOSP>
- 本仓库（补丁与文档）：`NEXTAOSP/NEXT-patches`
- 源码 manifest：`NEXTAOSP/manifest`（`17` 分支）
- 轻量化 repo：`NEXTAOSP/git-repo`

## 支持设备

| 设备 | 型号 | 产品目标 |
| --- | --- | --- |
| `cerro` | Nubia Z60 Ultra（NX721J） | `nextaosp_cerro-cp2a-user` / `nextaosp_cerro-cp2a-userdebug` |
| `waffle` | OnePlus 12（CPH2573） | `nextaosp_waffle-cp2a-user` / `nextaosp_waffle-cp2a-userdebug` |

旧 `voltage_cerro` / `voltage_waffle` 产品目标保留，用于兼容与过渡，不用于新改动。

## 最近状态

- 2026-12-23 构建并上传两份 OFFICIAL OTA：`nextaosp-6.4-waffle-20261223-0227-OFFICIAL.zip`、`nextaosp-6.4-cerro-20261223-0335-OFFICIAL.zip`，构建与远程校验均通过。
- 功能与缺口总表：[NEXTAOSP 未完成与未接入功能清单](docs/features/20261224-nextaosp-incomplete-features.md)。该表区分了“部分接入 / 已有但未接入 / 旧功能待迁移 / 构建重放缺口”，查看当前能力以它为准；更早的功能文档记录的是旧 uwuAOSP / AuroraAOSP 基线，不能直接视为当前已支持。

## 仓库结构

| 路径 | 作用 |
| --- | --- |
| `source-voltageos/` | VoltageOS 6.4 / Android 17 源码检出树（repo 管理，不纳入本仓库版本管理） |
| `patches/nextaosp/` | NEXTAOSP 自有补丁组，按能力分目录（branding、qs、keybox、proxy-firewall、udfps-prism、waffle 等） |
| `patches/voltage17/` | Liquid Glass、Prism、Region Glass 等框架与 SystemUI 补丁 |
| `devices/` | `nubia/cerro`、`oneplus/waffle` 及公共设备层覆盖 |
| `local_manifests/` | 设备与可选仓库的 repo local manifest |
| `vendor/nextaosp/` | NEXTAOSP 自有组件（Daily Q&A、OTA 站点等） |
| `vendor/auroraos/` | 历史自有组件源文件，按需逐项迁移，不是当前构建的默认输入 |
| `scripts/` | 补丁应用、源码初始化、构建、刷机与验证脚本 |
| `docs/` | 设计、移植记录、功能文档与排障；入口见 [功能索引](docs/features/README.md) 与 [排障记录](docs/TROUBLESHOOTING.md) |
| `logs/`、`releases/` | 构建/上传日志与产物归档，不纳入版本管理 |
| `reference/` | 上游参考仓库（只读） |
| `.work/`、`backups/`、`out/` | 临时状态、手工备份与编译产物，不提交 |

旧补丁组 `patches/uwu/`、`patches/aurora/` 与旧 apply 链仅作历史参考，不能直接对当前 VoltageOS 树执行全量应用。

## 获取源码

```bash
export PATH="$HOME/bin:$PATH"
repo init -u https://github.com/NEXTAOSP/manifest.git -b 17 \
  --repo-url=https://github.com/NEXTAOSP/git-repo.git \
  --depth=1 --partial-clone --clone-filter=blob:none
repo sync -c --no-clone-bundle --no-tags --optimized-fetch --prune -j4
```

设备树通过 local manifest 接入：按需把对应文件复制到源码树的 `.repo/local_manifests/` 后再同步（只构建 `waffle` 时无需复制 `cerro.xml`）：

```bash
cp -a local_manifests/waffle.xml source-voltageos/.repo/local_manifests/
cd source-voltageos
./.repo/repo/repo sync -c --no-tags --optimized-fetch --prune -j4
```

需要代理时使用 `scripts/proxy-env.sh`。源码树采用浅克隆/部分克隆，未同步完成前不能视为检出完整。设备树的仓库来源与同步细节见各设备移植文档，例如 [waffle 接入记录](docs/features/20261220-oneplus12-waffle-voltage-bringup.md)。

## 补丁与构建

自有改动以补丁形式保存在 `patches/`，由 `scripts/apply-nextaosp-*.sh|.py` 应用到源码树；能力说明、依赖和验收记录写在 `docs/features/`。**只改 `source-voltageos/` 会在同步或重建后丢失**，改动必须同时落到补丁与脚本中。

`scripts/build-nextaosp.sh` 会确定性重建已登记的核心补丁序列（`SERIES`），再后台增量构建：

```bash
bash scripts/build-nextaosp.sh --dry-run          # 只检查补丁状态，不改动、不编译
bash scripts/build-nextaosp.sh --patch-only cerro # 只重建核心补丁
bash scripts/build-nextaosp.sh cerro user         # 重建核心补丁并后台构建
```

当前进入自动 `SERIES` 的补丁与未纳入的补丁组见 [缺口清单](docs/features/20261224-nextaosp-incomplete-features.md)；其余能力由各自的 apply 脚本接入。

直接构建：

```bash
cd source-voltageos
source build/envsetup.sh
lunch nextaosp_cerro-cp2a-user        # 或 nextaosp_waffle-cp2a-user
mka bacon -j6
```

产物位于 `source-voltageos/out/target/product/<device>/`，OTA 命名形如 `nextaosp-6.4-<device>-<时间>-<构建类型>.zip`。编译应放在会话之外的独立后台进程，按主机资源限制并发与内存，通过日志和退出状态确认结果；不要用前台长编译占用交互会话。

## 开发约定

- 完整规则见 [AGENTS.md](AGENTS.md)。对外品牌、系统属性与构建输出使用 NEXTAOSP，不泄露无关第三方 ROM 标识；设备真实硬件身份与 Spoof/Keybox 配置不得改动。
- 修改任何 ROM 属性时同步检查 `version.mk`、SELinux `property_contexts` 与所有运行时读取方。
- 移植上游能力或复杂交互前，先查清完整依赖并写设计文档，再动手实现。
- 编译、刷写前核对目标设备与产物兼容性；刷写统一走 **fastbootd**，禁止 recovery sideload；禁止热推 Settings.apk。
- 代表项目所有者提交时使用 `ycrrongos <innovatorycr@gmail.com>`，不添加 AI/助手署名或 `Co-authored-by`；push 需用户明确要求。
- 每次改动、编译或刷写收尾需复查退出状态、产物与（如有）设备运行状态，未验证的内容不宣称完成。

## 参考

- [源码布局与上游来源](docs/SOURCE-LAYOUT.md)
- [功能文档索引](docs/features/README.md)
- [NEXTAOSP 未完成与未接入功能清单](docs/features/20261224-nextaosp-incomplete-features.md)
- [排障记录](docs/TROUBLESHOOTING.md)
