# 类原生环境隐藏：开源项目选型与中国应用检测面对照

| 项 | 内容 |
|----|------|
| 状态 | 调研完成，未接入 |
| 日期 | 2026-12-08 |
| 范围 | 面向类原生 / AOSP 系 ROM 的开源环境隐藏项目（ROM 内置、密钥模块、注入框架、内核隐藏、应用可见性），以及中国应用的实际检测面 |
| 证据 | GitHub API 星数与最近推送（2026-12-08 实测）；春秋 Native check-Eros 4.6.5 真机结果；[春秋检测项解决方案 4.6.2](https://github.com/mingzun09/Chunqiu-Detector-Problem-solution)（文档更新 2026-10-21，CC BY-SA 4.0） |
| 不在范围 | 闭源模块、破解整合包、keybox 私钥分发、具体绕过某家银行的承诺 |
| 结论去向 | 施工计划见 [20261208-env-hide-plan.md](20261208-env-hide-plan.md) |

---

## 1. 结论摘要

1. **“类原生隐藏”不是单个项目**，至少分六层；中国应用的检测点分散在每一层，单装一个模块补不齐。
2. 中国用户场景下**必装且公认**的是应用可见性层：[HMA-OSS](https://github.com/frknkrc44/HMA-OSS)（原 HMA 已闭源）。国产 App 读应用列表和 `/sdcard/Android/data` 目录名是最普遍的检测手段。
3. 密钥 / 证明层已换代：[TrickyStore](https://github.com/5ec1cff/TrickyStore) 停更（最后提交 2025-11-30），现在的主流是 [TEESimulator-RS](https://github.com/Enginex0/TEESimulator-RS) 和 [OhMyKeymint](https://github.com/qwq233/OhMyKeymint)。
4. 注入层三选一：[Zygisk Next](https://github.com/Dr-TSNG/ZygiskNext)、[NeoZygisk](https://github.com/JingMatrix/NeoZygisk)、[ReZygisk](https://github.com/PerformanC/ReZygisk)，同时只能装一个。
5. 内核层 [SUSFS](https://gitlab.com/simonpunk/susfs4ksu) 已迁到 GitLab，GitHub 原仓库 404；社区模块与 LKM 移植仍在活跃。
6. **ROM 内置的参考实现**是 Neoteric OS（`bka`）与 PixelOS（`sixteen-qpr2`）。Neoteric 的 `com.android.internal.util.neoteric.HideDeveloperStatusUtils` 与 `HideAppListUtils` 是本项目最直接可借鉴的“类原生 ROM 自带隐藏”；PixelOS 把 TrickyStore 的 keybox 逻辑编进了 `frameworks/base`。
7. 对本项目：模块层不该由 ROM 预装（HMA-OSS 是 AGPL-3.0，SUSFS 需要内核支持）；ROM 层可做的是 Neoteric 的 `HideAppListUtils` 移植、Lineage 痕迹清理和 KSU 属性收敛。

---

## 2. 六层模型

| 层 | 作用对象 | 代表实现 | 能否进 ROM 编译树 |
|----|----------|----------|------------------|
| ROM / 框架层 | 包可见性、开发者选项读取、属性 | Neoteric `HideDeveloperStatusUtils` / `HideAppListUtils`、PixelOS `KeyboxImitationHooks` | 能，需改 `frameworks/base` |
| 密钥 / 证明层 | KeyMint / keystore2 / attestation | TEESimulator-RS、OhMyKeymint、PlayIntegrityFork | 模块形态，不进 ROM |
| 注入层 | Zygote 注入、Xposed | Zygisk Next、NeoZygisk、ReZygisk、Vector | 模块形态，不进 ROM |
| 内核层 | 挂载、路径、uname、SELinux | SUSFS、Hybrid-Mount、NoMount、PathMask | 需要内核支持，不能只改 ROM |
| 应用可见性层 | `pm list packages`、`/sdcard/Android/data` | HMA-OSS、FuseFixer | 模块形态，不进 ROM |
| 检测 / 验收层 | 复现检测项 | 春秋检测、Ruru、Native Detector、ApplistDetector | 工具，不进 ROM |

---

## 3. 项目清单（2026-12-08 实测）

星数与最近推送来自 `api.github.com`；许可证以仓库声明为准。标“—”表示仓库未声明或已不可访问。

### 3.1 应用可见性

| 项目 | 许可证 | Stars | 最近推送 | 说明 |
|------|--------|-------|----------|------|
| [HMA-OSS](https://github.com/frknkrc44/HMA-OSS) | AGPL-3.0 | 4483 | 2026-12-08 | 原 HMA 的 OSS 续作；Zygisk 版 / Xposed 版双形态；国产应用应用列表检测的事实标准 |
| [Hide-My-Applist](https://github.com/Dr-TSNG/Hide-My-Applist)（原版） | — | 5732 | 2026-08-01 | 已闭源，只保留更新通道；**不要基于它开发** |
| [FuseFixer](https://github.com/5ec1cff/FuseFixer) | — | 528 | 2026-04-14 | 修 `/sdcard/Android/data` 目录枚举与零宽字符绕过通道 |
| [ApplistDetector](https://github.com/Dr-TSNG/ApplistDetector) | Apache-2.0 | 1128 | 2023-10-31 | 检测用样例，已停更，参考价值有限 |

### 3.2 密钥 / 证明

| 项目 | 许可证 | Stars | 最近推送 | 说明 |
|------|--------|-------|----------|------|
| [TEESimulator-RS](https://github.com/Enginex0/TEESimulator-RS) | GPL-3.0 | 2111 | 2026-07-11 | TrickyStore 之后最主流的密钥模块；TEE 损坏设备用证书链生成模式 |
| [OhMyKeymint](https://github.com/qwq233/OhMyKeymint) | NOASSERTION | 849 | 2026-12-05 | 行为更接近 AOSP，IO 开销可能更低，更新更勤 |
| [PlayIntegrityFork](https://github.com/osm0sis/PlayIntegrityFork) | — | 4761 | 2026-12-05 | PIF 主线；chiteroman 原库已删 |
| [FS-Enhancer-Extreme](https://github.com/XtrLumen/FS-Enhancer-Extreme) | GPL-3.0 | 684 | 2026-09-05 | 解锁状态 / vbmeta 等检测点增强 |
| [TrickyStore](https://github.com/5ec1cff/TrickyStore) | — | 6546 | 2025-11-30 | **停更，不推荐**；春秋文档明确“不推荐原版” |

### 3.3 注入框架

| 项目 | 许可证 | Stars | 最近推送 | 说明 |
|------|--------|-------|----------|------|
| [Zygisk Next](https://github.com/Dr-TSNG/ZygiskNext) | — | 11372 | 2026-11-08 | 复杂对抗场景首选；需关掉管理器自带 Zygisk |
| [Vector](https://github.com/JingMatrix/Vector) | GPL-3.0 | 13508 | 2026-12-07 | 原 LSPosed-JingMatrix，改名 Vector；现以 Zygisk 模块形态安装 |
| [NeoZygisk](https://github.com/JingMatrix/NeoZygisk) | GPL-3.0 | 2705 | 2026-11-10 | ptrace 注入替代 |
| [ReZygisk](https://github.com/PerformanC/ReZygisk) | — | 4214 | 2026-12-07 | 透明实现替代 |

### 3.4 内核 / 挂载 / SELinux

| 项目 | 许可证 | Stars | 最近推送 | 说明 |
|------|--------|-------|----------|------|
| [SUSFS](https://gitlab.com/simonpunk/susfs4ksu) | — | — | — | 上游迁 GitLab；`github.com/simonpunk/susfs4ksu` 已 404 |
| [susfs4ksu-module](https://github.com/sidex15/susfs4ksu-module) | AGPL-3.0 | 2836 | 2026-11-22 | SUSFS 的 KernelSU 附加隐藏服务 |
| [susfs4ksu-for-lkm](https://github.com/inforcqb/susfs4ksu-for-lkm) | GPL-2.0 | 512 | 2026-12-08 | SUSFS 的 LKM 移植，GKI/CFI 设备可用 |
| [KernelSU](https://github.com/tiann/KernelSU) | GPL-2.0 | 21555 | 2026-12-08 | 内核 root 主线 |
| [KernelSU-Next](https://github.com/KernelSU-Next/KernelSU-Next) | — | 5115 | 2026-12-06 | 社区活跃分支 |
| [SukiSU-Nova](https://github.com/SukiSU-Nova/SukiSU-Nova) | — | 7723 | 2026-11-17 | 原 SukiSU-Ultra，国内社区常用 |
| [APatch](https://github.com/bmax121/APatch) | GPL-3.0 | 8294 | 2026-12-04 | KernelPatch 路线 |
| [Hybrid-Mount](https://github.com/Hybrid-Mount/meta-hybrid_mount) | GPL-3.0 | 1925 | 2026-12-06 | 元模块，规避 magic mount 检测 |
| [NoMount](https://github.com/maxsteeel/nomount) | GPL-3.0 | 809 | 2026-12-07 | VFS 路径重定向 |
| [LKM-PathMask](https://github.com/Andrea-lyz/LKM-PathMask) | — | 347 | 2026-11-24 | 内核 LKM 路径隐藏 |

### 3.5 ROM 内置实现

| ROM | 入口 | 核实方式 |
|-----|------|----------|
| [Neoteric OS](https://github.com/Neoteric-OS/android_frameworks_base)（`bka`） | `core/java/com/android/internal/util/neoteric/HideDeveloperStatusUtils.java`、`HideAppListUtils.java` | 两个文件 raw 请求均 200；本地 `reference/feature-mirrors/neoteric-os/` 有快照与 PROVENANCE |
| [PixelOS](https://github.com/PixelOS-AOSP/android_frameworks_base)（`sixteen-qpr2`） | `core/java/com/android/internal/util/custom/KeyboxImitationHooks.java`、`KeyProviderManager.java` | 两个文件 raw 请求均 200；2026-02 提交，代码来自 TrickyStore |
| Paranoid Android (AOSPA) | `HideDeveloperStatusUtils` 版权方（2023–2025） | 文件头版权声明 |

Neoteric 的 `HideAppListUtils` 判据：`Settings.Secure.HIDE_APPLIST` 存逗号分隔包名；`shouldHideAppList()` 在 `ComputerEngine.shouldFilterApplication()` 中生效，调用者、系统 / root / shell、默认桌面均豁免。详见施工计划。

### 3.6 检测 / 验收工具

| 项目 | Stars | 最近推送 | 说明 |
|------|-------|----------|------|
| [春秋检测项解决方案](https://github.com/mingzun09/Chunqiu-Detector-Problem-solution) | — | 4.6.2（2026-10-21） | 中文社区最完整的“检测项 → 解法”库；CC BY-SA 4.0 |
| [Ruru](https://github.com/byxiaorun/Ruru) | 844 | 2026-08-19 | Root / Xposed 检测样例 |
| [Native Detector](https://github.com/reveny/Android-Native-Root-Detector) | 1440 | 2026-04-11 | Native 层 root 检测 |
| [DirtySepolicy](https://github.com/LSPosed/DirtySepolicy) | 490 | 2026-05-29 | SELinux 策略一致性检测 PoC，不是隐藏模块 |

---

## 4. 中国应用特有的检测面

来源：春秋官方解决方案 4.6.2 + 本次 cerro 真机结果。欧美教程基本不覆盖以下项。

| 检测面 | 具体方式 | 对应层 |
|--------|----------|--------|
| 应用列表 | `pm list packages` + `/sdcard/Android/data/<包名>` 双通道；85 个风险包名；零宽字符归一化 | 应用可见性 |
| 开发者选项 / ADB | `adb_enabled`、`development_settings_enabled`、`adb_wifi_enabled` | ROM / 框架 |
| 无障碍服务 | 枚举已注册无障碍服务 | 应用可见性 |
| 微信指纹支付 | 查 `com.tencent.soter.soterserver` 与服务点属性，四象限判定 | 内核 / 路径 |
| 双开 / 多开 / 容器 | `/proc/self/cgroup` 必须匹配 `^0::/uid_\d+/pid_\d+$` | 进程 |
| 属性区空洞 | `resetprop` 改写后 `/dev/__properties__/` 出现 `prop_area` 空洞 | 属性 |
| 挂载间隙 | 挂载组 ID 不连续、mountinfo 漂移、magic mount | 内核 |
| AVC / raw selinuxfs | `auditd` 出现 `tcontext=u:r:ksu:s0`；app_zygote 直接读写 `/sys/fs/selinux/access` | 内核 / SELinux |
| KSU / APatch 侧信道 | 懒分配页是否被映射、`newfstatat : statx` 耗时比 > 1.2 | 内核 |
| 本地残留 | `/data/local/tmp` 元数据、`/sdcard/MT2`、Encore 调度模块 | 文件系统 |

---

## 5. 已失效 / 不要再引用

| 项目 | 现状 |
|------|------|
| TrickyStore 原版 | 停更（2025-11-30），春秋文档明确不推荐 |
| AlwaysStrong | `github.com/evoker0/AlwaysStrong` 现 404，只剩第三方镜像；博客仍在推荐，引用前必须核实 |
| chiteroman/PlayIntegrityFix | 删库；用 osm0sis 的 PlayIntegrityFork |
| HMA 原版 | 闭源 |
| simonpunk/susfs4ksu（GitHub） | 404，已迁 GitLab |
| ApplistDetector | 2023-10 停更 |

---

## 6. 对 AuroraAOSP 的选型建议

1. **ROM 内置**：只做 Neoteric 路线（`HideDeveloperStatus` 已移植，`HideAppListUtils` 待移植）。这是唯一能进编译树、且与“类原生 ROM”定位一致的部分。
2. **模块层不预装**：HMA-OSS 是 AGPL-3.0，SUSFS 需要内核支持；ROM 预装会把许可证义务和内核维护成本一起带进来。用户按需自装。
3. **密钥层保持“用户导入”**：AGENTS 禁止预置 keybox 私钥；现有 `keybox_data` + `KeyAttestationSettingsActivity` 入口不动。
4. **内核层不强行上 SUSFS**：cerro 内核当前是 KernelSU（未见 SUSFS 配置），加 SUSFS 属于内核改造，另立任务评估。
5. **检测验收**：装春秋检测 + Ruru + Native Detector，按“启用 / 关闭 / 失败 / 恢复”逐项记录，单次单机不算通过。

---

## 7. 许可证与合规

- HMA-OSS 为 AGPL-3.0；若将来预装或链接其代码，必须评估 AGPL 义务。当前结论是“不预装、只推荐”。
- FuseFixer、LKM-PathMask、DirtySepolicy、ZN-AuditPatch 等未声明许可证，**只能参考思路，不能拷代码**。
- 春秋解决方案文档为 CC BY-SA 4.0，转载 / 改编需署名并以相同许可发布。
- 这些项目的用途是环境研究与兼容；本项目不预置私钥、不伪装真实硬件品牌 / 型号 / 出厂指纹（见 [AGENTS.md](../../AGENTS.md)）。

---

## 8. 相关文档

- 施工计划：[20261208-env-hide-plan.md](20261208-env-hide-plan.md)
- 已有隐藏实现：[20261122-neoteric-hide-developer-status.md](20261122-neoteric-hide-developer-status.md)
- 历史决策：[20261003-switch-to-bka-hide.md](20261003-switch-to-bka-hide.md)、[20261122-uwu-neoteric-aospa-hide-compare.md](20261122-uwu-neoteric-aospa-hide-compare.md)
- 已退役：[20261115-per-app-rom-hide-plan.md](20261115-per-app-rom-hide-plan.md)
- 排障：[../TROUBLESHOOTING.md](../TROUBLESHOOTING.md)
