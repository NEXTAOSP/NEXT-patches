# NEXTAOSP 未完成与未接入功能清单

| 项 | 内容 |
|----|------|
| 日期 | 2026-12-24（2026-12-25 更新 P1/P4/M1/B4 进展） |
| 核对基线 | `source-voltageos/`（VoltageOS 6.4 / Android 17，NEXTAOSP） |
| 最新构建 | 2026-12-23 的 `nextaosp-6.4-waffle-20261223-0227-OFFICIAL.zip`、`nextaosp-6.4-cerro-20261223-0335-OFFICIAL.zip` |
| 用途 | 后续移植、补齐、验收的缺口总表；同时收录“完全没有接”和“接了一半”的能力 |
| 功能索引 | [README.md](README.md) |
| 旧开关表 | 仅作历史索引：[aurora-patch-toggles.md](../aurora-patch-toggles.md)、[plasma-patch-toggles.md](../plasma-patch-toggles.md) |

> 这不是验收报告。本文只登记**当前版本可确认的功能或构建缺口**；单纯的“已接入、待真机回归”不在这里重复登记，除非已有某个功能分支明确缺失。

结论速览：

- **PixelMotionSuite（P1）**：v2.6 **M1–M5 源码均已完整接入 `source-voltageos/`**（M1 契约/Studio/18 处入口已编通；M2 Launcher3 动效/Recents Dock/8×8×8 主色 SplashLayers、M3 Capsule G2 圆角/竖屏音量条/谷歌蓝经典配色、M4 A10 手势条与返回箭头/状态栏与 A11 磁贴图标覆层/原生 `NetworkModeTile`、M5 经典锁屏时钟与内联摘要/助手边角/AOD 全参数化均已落地并归档至 `patches/nextaosp/pixel-motion-prism/`、登记 `SERIES`），**待编译验证与真机验收**。
- **OLED 防烧屏、热失控保护与设置 Compose/Prism 兼容层**：均已迁移接入 `source-voltageos/`（含 `OledBurnInCare`、`ThermalRunawayGuard`、`SettingsLib/Spa` 补齐 `SearchScaffold`/`Footer`、`PrismTopLevelHomepageHost` 4-Tab FreeFlow 首页 + `PrismPreferenceScreenBridge` 传统 XML 页桥接），补丁已归档至 `patches/nextaosp/{oled-burnin-care,thermal-runaway-guard,settings-compose-prism}/` 并登记 `SERIES`，**待编译验证与真机验收**。
- **ZeroTier 与 AuroraBackup（P4 / M1）**：系统级 ZeroTier（`aurora_zerotier_system` + `aurora_zt_retention` + 新版 `AuroraProxy` 合并 ZeroTier/账户恢复）与升级版 `AuroraBackup`（支持 `.vbak` 应用/系统数据归档）均已在 `waffle` 编通，待真机验收；NectarLink/KDEConnect 仍未迁。
- 当前 `vendor/auroraos` 已纳入 `prism-engine`、`prism-studio`、`proxy`、`autobackup`（外层仓库已回写同步消除 B4 漂移）；其余旧套件仍只在仓库里（M2–M11、L）。
- 自动 `SERIES` 仅登记 18 个补丁，其余未进；KeyMapper v2 仍缺独立补丁组；若干新增本地目录不在 repo manifest（B）。

## 0. 口径与状态

- “当前系统”指 `source-voltageos/` 的代码，以及上表两个 2026-12-23 的 OTA 产物。
- “已有”指本仓库、`reference/` 或当前源码树中能定位到实现、模块或产品片段。
- “没弄全”包括：一个能力的部分消费端已经进入系统、另一部分没有进入（例如 PixelMotionSuite）。
- 旧 uwuAOSP 文档中的“已接入”只代表旧基线；迁移到 Voltage17 必须重新核对，不能直接当作当前状态。

| 标记 | 含义 |
|------|------|
| **P** | 部分接入：当前系统已有用户可见的一部分，其余分支缺失 |
| **M** | 已有但未接入：仓库里有模块/源码/产品片段，当前构建未编入 |
| **L** | 旧 uwu/Aurora 功能待迁移或待逐项复核 |
| **B** | 构建、重放或源码同步链缺口 |

核对时当前镜像中已经存在的 NEXTAOSP/Prism 模块包括：`AuroraPrismStudio`、`AuroraProxy`（新透明代理/防火墙控制中心）、`AxSandbox`、`NextDailyQa`、`CatShare`、`Starmoment`、`Note`、`FeatherBrowser`；KeyMapper v2 则位于 Settings/框架/SystemUI 源码中。它们是后文“未接入”判断的对照，不在缺口之列。

## 1. 部分接入（P）

### P1. PixelMotionSuite

当前已经进入系统的部分（2026-12-25 更新）：

- **v2.6 全量设计文档**：已定稿 [20261225-pixelmotionsuite-v26-prism-design.md](20261225-pixelmotionsuite-v26-prism-design.md)。
- **M1（契约 + Prism Studio 工坊 + 全系统入口）已接入并编通**：
  - `SystemContracts.kt` / `PackIo.kt` / `PrismSystemBridge.kt` 已扩充 `system.motion.v1` / `volume_panel` / `qs_panel` / `lockscreen`，并新增 `system.corners.v1`、`system.navigation.v1`、`system.status_icons.v1`。
  - `AuroraPrismStudio` 已内置 `MotionStudioActivity`（含原生 Compose `DockAppOrderScreen`）、`AppearanceStudioActivity`，并扩展 `LockscreenStudioActivity`（经典时钟/助手边角/AOD）与 `QsStudioActivity`（A11 磁贴图标）。
  - `Launcher3`、`Settings`、`Powerhub` 共 18 处 Prism Studio 入口已挂接（含完整 `targetPackage` + `targetClass`）并归档至 `patches/nextaosp/pixel-motion-prism/`。
- **全屏 AOD 壁纸**：`PrismAodWallpaperController`、`WallpaperManagerService` 的 ambient 转发、Doze/Scrim 接入、Powerhub 与 Lockscreen Studio 双向开关已编通 `SystemUI.apk`。
- **启动页分层**：`PrismSplashLayers` 已挂在 `SplashscreenContentDrawer` 上并编通 `SystemUI.apk`（待 M2 升级为 Launcher 联动主色取层版）。

缺失的部分（M2–M5 消费端，待分阶段实施）：

- **M2（Launcher3 动效 + 多任务 Dock + 启动页分层升级）**：`OpeningTiming`、`OpeningContent`、`HomeFling`、`PixelWorkspaceShift`（含 `0–60dp` 下沉滑块）、A11 450ms 壁纸缩放、`PixelPageRecoil`、`RecentsDockHost`（竖底横右居中/15ms 错峰/卡片 270+180ms/小窗启动/自选排序）尚未接入 `Launcher3QuickStep`。
- **M3（Capsule G2 平滑圆角 + 竖屏音量条 + 谷歌蓝配色）**：共享 `PrismCapsulePath`、竖屏音量条偏移/长度消费端与谷歌蓝经典色板切换逻辑尚未接入。
- **M4（经典导航/状态栏/A11 磁贴图标 + 网络模式磁贴）**：`navigation.json`、`status_icons.json`、`qs_panel.tiles.iconStyle` 消费端与 SystemUI 原生 `NetworkModeTile` 尚未接入。
- **M5（经典锁屏时钟与摘要 + 助手边角 + AOD 全参数化）**：`ClassicLockClockSpec`、`AssistCornersSpec` 消费端与 `PrismAodWallpaperController` 全参数联动尚未接入。
- 旧的 `scripts/apply-aurora-pixel-motion.sh` 仍默认指向 `$ROOT/source`，M2 实施时需按 `source-voltageos/` 与当前 Prism 契约重写。

依据：[PixelMotionSuite v2.6 设计](20261225-pixelmotionsuite-v26-prism-design.md)、[PixelMotionSuite 总览](20261122-pixel-motion-suite.md)、[旧 Prism 接入设计](20261204-pixel-motion-suite-prism-integration.md)。

### P2. Prism 系统通道覆盖不完整

按当前源码的消费端核对：

| 通道 | 当前消费者 | 状态 |
|------|------------|------|
| `system.icons.v1` | `PrismIconRegistry` / `ResourcesImpl` | 已接 |
| `system.audio.v1` | `PrismAudioEffects` / `SoundEffectsHelper` | 已接 |
| `system.haptics.v1` | `PrismHaptics` / 滑块触感 | 已接 |
| `system.qs_header.v1` | `PrismQsHeader` / `ShadeHeaderController` | 已接 |
| `system.udfps.v1` | `PrismUdfpsRenderer` / `UdfpsIconDrawable` | 已接 |
| 音量面板 / 电源菜单 / glass | SystemUI 对应消费端 | 已接 |
| `system.lockscreen.v1` | 当前树未找到消费端 | 未接（Prism 文档仍标“已可用”，需同步修正） |
| `system.motion.v1` | 仅 `ambientAod`、`splashLayers` | 部分，见 P1 |
| `system.wallpaper.v1` | 无框架侧消费者 | 未接 |
| `system.font.v1` | 无全局字体消费者 | 未接 |
| `system.choreography.v1` | 仅 Prism 自研应用 | 部分，见 P3 |

依据：[Prism 系统通道规范](../prism/theme-dev/06-system-channels.md)、[Prism 引擎缺口与路线](../prism/engine-dev/06-roadmap-and-open-gaps.md)。

### P3. Prism Choreography（规则化非线性动效编排）

- Phase 1 已完成：Prism 自研应用内部的编排引擎、弹簧、匹配器、布局投影和 `system.choreography.v1` 契约。
- **Phase 2（Settings / 跨 Activity 桥接）和 Phase 3（WM Shell 窗口与 Launcher 图标联动）仍是规划项**，当前不能覆盖系统页面过渡、窗口最小化/恢复和桌面图标变形。
- 设计和分期状态见 [Prism Choreography](20261220-prism-choreography-engine.md)。

### P4. ZeroTier 账户与 Aurora 互联

- **2026-12-25 更新（ZeroTier 主干已接入并编通 `waffle`）**：`frameworks/base` 已接入 `ZeroTierRouteBridge`；`vendor/aurora-interconnect/zerotier/` 下 `aurora_zerotier_system`、`aurora_zt_retention` 及 SELinux 策略均已编通；新版 `AuroraProxy.apk` 已合入 **ZeroTier 组网** 与 **账户恢复** 页并补齐 VPN 直连白名单与预授权，且源码已回写至 `vendor/nextaosp/proxy/`。**待真机验收**（且设备树接线目前仅在 `waffle`，`cerro` 尚未接入）。
- **仍缺失**：AuroraInterconnect 的 NectarLink 与 AuroraKDEConnect 仍未迁入当前源码树。

依据：[ZeroTier 账户服务](20261211-zerotier-account-server.md)、[当前代理实现](../../source-voltageos/vendor/auroraos/proxy/Android.bp)、[旧代理实现中的账户目录](../../vendor/auroraos/proxy/app/src/main/kotlin/org/auroraaosp/proxy/account)。

## 2. 已有但未接入（M）

| ID | 能力 | 仓库里的实现/片段 | 当前系统状态 |
|----|------|-------------------|--------------|
| M1 | **AuroraBackup** | `vendor/auroraos/autobackup/{app,host}`、`product.mk`；手机 App + Go 主机备份端 | **2026-12-25 已接入并编通 `waffle`**（升级为 privileged `AuroraBackup.apk`，集成 Shinkai `.vbak` 应用/系统数据归档 + 联系人/设置快照 + SAF 目录推送，且源码已回写同步）；**待真机验收** [说明](20261210-aurora-autobackup.md) |
| M2 | **AuroraDigitalHealth** | `vendor/auroraos/digitalhealth`，含 `AuroraDigitalHealth` 与 privileged 白名单 | 未拷贝进 `source-voltageos`，未加入 `PRODUCT_PACKAGES`；文档明确未随 ROM 编过 [说明](20261124-digital-health-purpose.md) |
| M3 | **AuroraNativeComplements** | `vendor/auroraos/nativecomplements` | 当前构建没有 `AuroraNativeComplements`；文档还列有扇形菜单、迷你窗、贴边隐藏、通知/链接路由、游戏助手、Alive 场景等未移植子项 [说明](20261122-nativecomplements.md) |
| M4 | **AviumUI 套件** | `vendor/auroraos/product/avium.mk`；AviumUseful、AviumSystemUIEX、FeatureSettings、AviumLyricBarCore、AviumLockscreenEdit、AviumFreeWindow、MoonOCR、MoonWidget、DepthWallpaperHelper、AuroraThermalProfiles 等 | 当前系统只带了 Avium 来源的 `Starmoment`、`Note`（另有独立的 CatShare）；上述主体模块均未接入，且源码需要按 Voltage17 重新整理 |
| M5 | **AlphaDroid 个性化套件** | `vendor/auroraos/alphadroid`；AlphaSettings、AlphaThemePicker、AlphaVisuals、AxQuickLook、AxWallpaperEffects、主题/图标/字体 overlay 等 | 产品片段未继承；当前系统没有这些 APK/overlay。场景壁纸依赖该套件的 `WallpaperEffects`，也不能单独算已接入 |
| M6 | **Alive 壁纸与场景壁纸** | `vendor/auroraos/alive-xiaomi`（Alive 场景渲染服务）、`vendor/auroraos/wallpapers/scene-mountain`，以及旧 uwu 的 Alive/场景壁纸补丁 | 当前源码没有 `AuroraAliveXiaomi`，也没有 `aurora_alive_wallpaper_style` / 场景壁纸消费者 |
| M7 | **AuroraNothingLauncher** | `vendor/auroraos/nothing-interrupt` 与 `product/nothing_interrupt_anim.mk` | 当前使用库存 `Launcher3QuickStep`，没有 `aurora_nothing_Launcher3QuickStep`；这是整包替代桌面，需先确定与现有 Launcher 方案的取舍 |
| M8 | **Axion 锁屏组件** | 旧文档中的锁屏小组件宿主、`AxClock`、`AxQuickLook`、深度壁纸 | 当前源码查不到 `AxClock` / `AxQuickLook` / 深度壁纸模块；`system.lockscreen.v1` 也没有系统消费端（见 P2），属于整条锁屏能力未迁 |
| M9 | **Aurora 基础应用套件（aurora-apps）** | `aurora-apps/` 下 10 个系统应用方向；只有 music、calculator 做过样机，dialer Expressive 底栏在旧文档中处于构建验证阶段 | 未接入产品；当前系统仍使用 Lineage/AOSP 原生应用 [说明](20261007-aurora-basicsuite.md) |
| M10 | **默认资源与主题资源** | `vendor/auroraos/product/wallpapers/default_wallpaper.jpg`、`vendor/auroraos/product/lockscreen_store.mk` 与锁屏主题 ZIP、`vendor/auroraos/fonts` 字体 overlay、可选 `UdfpsIcons` / `UdfpsAnimations`（产品片段在 `vendor/auroraos/product/udfps.mk`，模块来自 vendor/voltage） | 当前构建未继承这些产品片段；默认壁纸仍是 AOSP PNG，锁屏主题和 Minecraft/Unifont 字体不在树内，UDFPS 图标/动画包也没有启用。自定义开机动画已经接入，不属于这项缺口 |
| M11 | **Aurora 1.0 产品片段中的其他默认项** | `vendor/auroraos/product/auroraos.mk` 中的 ADB 公钥/默认调试、ROM 隐藏排除表、Xiaomi captive portal `AuroraOsNetworkStackOverlay` 等 | 当前产品没有继承 `auroraos.mk`；是否保留其中每一项需按 NEXTAOSP 的用户构建策略逐项判断，不能整文件盲搬 |

> 说明：`vendor/auroraos` 下的 `keymapper` 独立 APK、旧 `zt-account` 产品片段和旧 Proxy 的 Mihomo 核心不能简单当作“缺模块”。KeyMapper v2 的功能已经以 Settings/框架/SystemUI 代码进入当前源码；旧 APK 不再是必需项。

## 3. 旧 uwu/Aurora 功能待迁移或复核（L）

以下功能在旧 uwuAOSP 基线有实现记录，当前 `source-voltageos/` 抽查未见对应实现或旧开关。它们不是“直接搬文件”关系，迁移前应按当前 AGENTS 要求重写完整依赖与设计文档。

| 领域 | 旧功能示例 | 当前状态 |
|------|------------|----------|
| 桌面 | AppJump、Avium 边缘下滑应用索引、大文件夹、Axion 文件夹拖拽缩放、ColorOS 开合弹簧/文件夹弹簧/内容放大/全应用预测式返回、Lunaris/Rising 整包桌面、防烧屏开关、通知气泡、Axion PC Mode、Nothing 打断动画、PixelMotion 桌面动效 | 未进入当前 Launcher3；PixelMotion 的 AOD/Splash 例外见 P1 |
| QS / SystemUI | InfinityX QS 面板预设、EvolutionX 双 shade / QS parity、EvoX 竖滑条、Rising 电源菜单、QS 液态玻璃、QS 下拉 squish、截图带壳预览、网络活动隐藏、NFC 提示音 | 现树没有对应旧开关或组件；VoltageOS 原生 QS 不能等同于这些旧功能 |
| Framework / Settings | 应用分身、应用降级、Oled burn-in care、display optics、热失控保护、场景壁纸、Alive 壁纸、独立截图壳、AppJump 等 | 当前树未见对应实现（KeyMapper v2 与实体键映射已单独接入，不在本行缺口内） |
| cerro 设备专项 | 旧 `devices/nubia/cerro` 下的 A16 相机 blobs/bootstrap、QDCM 阴影校准、OP12 性能/温控对齐、GApps 分区预留、local flash、相机 cpuset 等 | 当前 source 的 cerro 设备树是另一份 lineage-24.0 树，旧工作区副本不能直接覆盖；需要对照当前该设备实际 vendor 逐项确认 |
| Recovery | AuroraLynx / Skyward 的相关能力 | 当前 OTA 已带 AuroraLynx recovery 构建，但 waffle 真机启动、解密、网络、分区操作等尚未验收；不是“未编入”问题，需按 [waffle bring-up](20261220-oneplus12-waffle-voltage-bringup.md) 验收 |

旧条目的全量索引仍见 [功能文档索引](README.md)，但其中“已接入”多数对应旧 uwu 基线；在本清单中只能作为待复核来源。

## 4. 构建、重放与源码同步（B）

### B1. 补丁未登记到自动重放序列

`scripts/build-nextaosp.sh` 的 `SERIES` 只登记了 18 个补丁文件（2026-12-25 新增 `zerotier/0001`），而 `patches/nextaosp` 中共有 65 个 `.patch`（剩余 47 个未登记，含新归档的 `pixel-motion-prism/` 3 个与 `qs/` 6 个）。以下未登记组都没有被自动重放：

- `0002-packageinstaller-silent-install-notif-fix.patch`
- `branding/`（8 个）
- `build-fixes/`（5 个）
- `daily-qa/`（3 个）
- `hide-applist-xposed/`（2 个，`scripts/apply-nextaosp-hide-applist-xposed.sh`，依赖已提交的 HideAppList 基础）
- `ksu-grant/`（2 个）
- `pixel-motion-prism/`（3 个，M1 全系统入口）
- `proxy-firewall/`（1 个）
- `proxy-install-auto/`（2 个）
- `qs/`（6 个，Mist/Rising QS 与媒体着色器）
- `udfps-prism/`（4 个）
- `voltage-carryover/`（4 个）
- `vpn-transparent-proxy/`（4 个）
- `waffle/`（2 个）

这些组中有一部分已通过独立 apply 脚本或手工改动进入当前源码，但 `build-nextaosp.sh` 只警告“不会应用”，不会阻止构建，也不会保证新基线可重放。见 [脚本第 159 行](../../scripts/build-nextaosp.sh)。

### B2. KeyMapper v2 没有对应的 `patches/nextaosp` 补丁组

当前源码已有 `AuroraKeyMapper`、`AuroraKeyFeedback` 和 Settings 页面，`patches/nextaosp` 里却没有 KeyMapper 补丁组，`SERIES` 也不登记它。当前树可编译不等于可从一个干净的 VoltageOS 基线重复构建。

### B3. 部分已接入模块不在 repo manifest 中

当前 `source-voltageos` 的这些目录不在 `.repo/manifests`，也不在当前 `.repo/local_manifests` 中：

- `packages/apps/NextDailyQa`
- `packages/apps/CatShare`
- `prebuilts/Starmoment`
- `prebuilts/Note`
- `vendor/auroraos/proxy`
- `vendor/auroraos/autobackup`（2026-12-25 新增）
- `vendor/aurora-interconnect/zerotier`（2026-12-25 新增）

其中 `CatShare` 有自己的 `.git`，其余几个目录没有独立 `.git`（落在工作区源码树的本地拷贝中）。如果不把项目加到 manifest、NEXTAOSP 仓库或补丁链，重新 `repo sync` 后的构建可重放性需要重新确认。

### B4. 工作区仓库与当前构建树的版本漂移

- **2026-12-25 更新**：已将 `source-voltageos/vendor/auroraos/{prism-engine,prism-studio,autobackup}` 同步回外层 `vendor/auroraos/`，新版 `AuroraProxy` 已归档至 `vendor/nextaosp/proxy/`，且 M1 系统入口补丁已归档至 `patches/nextaosp/pixel-motion-prism/`。
- 仍需注意：旧 `vendor/auroraos/proxy` 仍保留历史 Mihomo/账户版参考；旧 `apply-aurora-pixel-motion.sh` 等脚本仍默认指向已不存在的 `source/`，M2 实施时需按 `source-voltageos/` 与当前 Prism 契约重写。

## 5. 明确不作为缺口处理的项目

- **旧 AuroraProxy 的 Mihomo / Go core / geo 资源**：已按 [VPN 透明代理与隐藏设计](20261222-nextaosp-vpn-transparent-proxy-and-hide-design.md) 从 ROM 中剥离，当前只保留 Apache-2.0 控制中心；不要再按旧产品片段接回。
- **`AuroraSukisu` 内置 Root**：旧开关已默认关闭，当前方向是用户自行安装 Magisk/KSU，不是待接入项。
- **`AuroraKsuLoading` 旧加载遮罩**：当前方式是 init 阶段的 `aurora_ksu_grant`；旧遮罩不应在 system_server 启动前拉起。
- **`AxThemeStore`**：旧树中的禁用项，当前不在产品范围内。
- **per-app ROM hide（`custom-rom-hide`）**：旧方案已退役，由 HideDeveloper/环境隐藏路线取代。
- **仅真机验收未签的项**：如 AOD Wallpaper、Prism 多个通道、AuroraLynx recovery 等，实现已在当前树不代表真机验收完成；验收记录应回填各自文档，不混在本清单的“未接入”里。

## 6. 建议顺序

1. 先补 B 链：让当前已接入的源码可从干净基线重放，特别是 Pixel Motion 之外的 daily-qa / udfps / voltage-carryover / ksu-grant 等补丁组，以及 KeyMapper v2 的补丁归档。
2. 补 P1 的 Launcher3 Motion（这是旧工作里最接近完成的缺口），再评估范围 2 Recents Dock；同时补 P2 的锁屏通道和 P3 的 Phase 2。PixelMotion 的 AOD/Splash 部分已有，不需要重做。
3. 接入 M1–M3（AuroraBackup、DigitalHealth、NativeComplements）这类独立模块，先编译、再逐项真机验收。
4. 再处理 M4/M5/M9 这类整套产品（Avium、AlphaDroid、aurora-apps），这些需要先按当前 Voltage17 重做依赖与设计。
5. 设备专项（cerro 旧优化）不要直接覆盖当前设备树，逐项用当前 vendor 和内核事实确认后再迁。

## 7. 核对口径示例

```bash
# 当前系统只接入了哪些 vendor/auroraos 模块
ls source-voltageos/vendor/auroraos

# 当前 OTA 中实际存在的模块
ls source-voltageos/out/target/product/waffle/system_ext/priv-app
ls source-voltageos/out/target/product/waffle/system_ext/app

# 检查 APK 中是否真的编入某个类
unzip -p source-voltageos/out/target/product/waffle/system_ext/priv-app/Launcher3QuickStep/Launcher3QuickStep.apk \
  'classes*.dex' | strings | grep PixelMotionConfig

# 检查补丁是否被 SERIES 登记
grep -n '^SERIES=' scripts/build-nextaosp.sh
```
