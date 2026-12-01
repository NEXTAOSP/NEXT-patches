# uwu / Neoteric / aospa-shadedark 隐藏与证明对照

| 项 | 内容 |
|----|------|
| 状态 | 对照已记录；HideDeveloper 接入见同日功能页 |
| 日期 | 2026-11-22 |
| 基线 | uwuAOSP **17.0.182**（`config/sources.json` → `manifest/17.0.182.xml`） |
| 核对 HEAD | `frameworks/base` `e993ce8fe2a1b184512a4e62142a87c4cba7075f`；`uwuSettingsExt` `6e8e0d3a2c9197649308fb6e01fc03485603417f`；`bionic` `ff3bb041547924ac1a7504e4b3bd3ea18169ca2f` |
| 参考 | Neoteric-OS `android_frameworks_base@bka`（核对时 tip `162ef173…`）；aospa-shadedark `calcite`（tip `f497fb80…`） |

证据边界：公开 `source/` 与 GitHub 公开分支；不含闭源预装、内核/Zygisk、真机检测器结论。

## 1. 能力表

| 能力 | 当前 uwu 17.0.182 | Neoteric `bka` | aospa-shadedark `calcite` |
|------|-------------------|----------------|---------------------------|
| HideDeveloperStatus | 本轮按 Neoteric 补齐（见功能页） | 有 | 有 |
| HideAppList | 无 | 有 | 无 |
| libc `custom_rom_hide` | 无（Aurora 旧方案已退役） | 无 | 无 |
| PropImitation（GMS/Photos/Netflix/ARCore） | 有 | 有 + **游戏机型表** | shadedark util **无** |
| Keybox | 有（整链生成） | 有（叶子改写） | 官方 AOSPA 有史；shadedark 本树 util 未见 Prop/Keybox |
| `RomHidePolicy`（藏 lineage 包前缀） | 当前 source 无；仅另份镜像 | 无 | 无 |

## 2. uwu 多什么 / 少什么 / 不一样

**环境隐藏：** 相对 Neoteric/shadedark，uwu 原先 **缺少** HideDeveloper；相对 Neoteric 还缺 HideAppList 与游戏机型表。公开树 **没有** 多出一套对方没有的 libc/环境视图隐藏。

**Keybox/PIF 同族（不是环境隐藏）：** uwu 实现更成体系——`KeyboxChainGenerator` 整链生成、Java + keystore2 双路径、`AttestationService` + `KEYBOX_EXCLUDED_PACKAGES`、远程/导入 PIF、无 Keybox 时证链阻断、GMS 任务栈绕过、Spoofing UI 在 uwuSettingsExt。Neoteric 为 `onGetKeyEntry` 改叶子证/TEE 标签 + 可选随机 `VBOOT_*`。

**未进编译树、勿算 uwu 已有：** `vendor/auroraos/bka-hide`、旧 libc rom-hide、另一份镜像的 `RomHidePolicy`；`patches/uwu/custom-rom-hide/` 已 superseded。

## 3. Keybox/PIF 写法利弊

| | Neoteric 叶子改写 | uwu 整链生成 + 服务策略 |
|--|--|--|
| 做法 | TEE 先出证 → 剥 tag 704/705/706/718/719 → keybox 重签叶子 | 有 challenge 时软件生成密钥与证明链再 import；keystore2 问 AttestationService |
| 利 | 改动面相对小；私钥可仍走 keystore 路径 | 不依赖「可改」的真实叶子；排除名单/双路径/远程 PIF 一体；vbmeta digest 可读真实值 |
| 弊 | 依赖真实 attestation 叶子；ASN.1 脆；与整链生成时序不同；随机 VBOOT 可能与 vbmeta 不一致 | 路径重、失败点多；软件密钥特征异于真 TEE；无 keybox 时硬阻断可能误伤 |

**产品决策：** 环境隐藏跟 Neoteric（HideDeveloper）；**Keybox/PIF 保留 uwu**，不回退叶子改写。

## 4. 相关文档

- HideDeveloper 接入：[20261122-neoteric-hide-developer-status.md](20261122-neoteric-hide-developer-status.md)
- 已退役方案：[20261115-per-app-rom-hide-plan.md](20261115-per-app-rom-hide-plan.md)
- 历史三家调研：[20261003-romhide-peers-sunos-neotric-pixelos.md](20261003-romhide-peers-sunos-neotric-pixelos.md)
- 源码布局：[../SOURCE-LAYOUT.md](../SOURCE-LAYOUT.md)
