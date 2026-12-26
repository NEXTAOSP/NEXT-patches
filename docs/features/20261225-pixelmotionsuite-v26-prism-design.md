# PixelMotionSuite v2.6 全量内置、Prism 深度自定义化与系统入口设计

| 项 | 内容 |
|----|------|
| 状态 | **M1 已完成并编通**（`AuroraPrismStudio`、`Launcher3QuickStep`、`Settings`/`Powerhub` 均零报错通过，补丁已归档至 `patches/nextaosp/pixel-motion-prism/`；真机未验收）；M2–M5 待实施 |
| 日期 | 2026-12-25 |
| 目标基线 | `source-voltageos/`（NEXTAOSP 6.4 / VoltageOS 17 / Android 17 / API 37） |
| 上游参考 | `PoweredBySaintDiana/PixelMotionSuite` **v2.6**（commit `2b80581432f8af9ed84dfc97a20f8bbc8779187d`，2026-12-10；本地参考源 `reference/upstreams/pixelmotionsuite/` 当前为 v2.3.16，实施前同步至 v2.6） |
| 开源许可 | 原创逻辑 Apache-2.0；第三方归属保留：`Cheese-nya/aod-wallpaper`（MIT）、`Kyant0/Capsule` G2 连续圆角算法（Apache-2.0）、AOSP Android 10/11 矢量与交互参考（Apache-2.0） |
| 关联文档 | [20261122-pixel-motion-suite.md](20261122-pixel-motion-suite.md)、[20261204-pixel-motion-suite-prism-integration.md](20261204-pixel-motion-suite-prism-integration.md)、[20261206-volume-panel-and-power-menu-prism.md](20261206-volume-panel-and-power-menu-prism.md)、[20261224-nextaosp-incomplete-features.md](20261224-nextaosp-incomplete-features.md) |

---

## 1. 目标、原则与边界

本设计将 **PixelMotionSuite v2.6** 的全部用户可见功能与可调节能力**去 Xposed 化、源码级内置**到 NEXTAOSP，并接入 **Prism Engine** 实现底层参数化与主题包驱动，同时将原版全部配置页面以原生 Compose 形式整合进 **Prism Studio**，并在系统各相关功能页面挂载一键直达入口。

### 核心设计原则

1. **去 Hook、去 Smali、纯源码实现**：
   - 不交付 LSPosed 模块 APK，不依赖 `XSharedPreferences`、R8 混淆匿名类或 Root 杀进程重启。
   - 上游 v2.5 中以 Smali 抽包方式移植的 4 项经典视觉（返回手势箭头、状态栏图标、单行锁屏时钟、助手边角提示），在 NEXTAOSP 中一律以干净的 Kotlin/Java AOSP 源码重写（仅保留算法、几何与矢量规范，遵守 Apache-2.0）。
2. **Prism 深度自定义化（超越原版“只有开关”）**：
   - 原版多数能力只暴露一个开关或单一整数；内置后全部下沉为 Prism 声明式原语（曲线、时长、弹簧刚度/阻尼、分部位 Capsule 圆角半径、手势条几何、音量条偏移/长度、AOD 超时/遮罩/亮度下限等）。
   - 任何 `.prism` 主题包均可通过 `system/*.json` 声明自己的手感与几何，同时保留用户随时覆写、关闭或一键还原原生 AOSP/VoltageOS 行为的控制权。
3. **单一数据源与渐进式披露（Progressive Disclosure）**：
   - 外层设置卡片与原版 PixelMotionSuite 保持同等直观（简单开关 / 预设档位 / 单滑块），点击展开或进入二级页再提供完整 Prism 物理曲线与几何微调。
   - **裁决优先级**：`safe_mode.flag` 熔断 > 用户显式覆写（`FORCE_OFF` / `FORCE_ON` / 自定义数值） > 活动 `.prism` 主题包 `/data/system/prism/active/*.json` > PixelMotionSuite 内置默认 > AOSP/VoltageOS 库存行为。
4. **严格区分“主题视觉通道”与“独立系统工具”**：
   - 视觉、动效、几何与交互全部纳入 Prism 通道，支持随 `.prism` 主题包导入导出与热重载。
   - **网络模式 QS 磁贴** 属于蜂窝通信工具，内置为系统 `QSTileService`（不随主题切换丢失 SIM 策略）；**Google 基站定位修复** 原版强绑定特定 GMS 版本号（`26.46.32` / `26.48.31`），不作为 Prism 主题项，单列为可选框架策略（默认不阻塞本计划主干）。

---

## 2. PixelMotionSuite v2.6 全量功能与可修改项清单

原版 v2.6 包含 **5 个主配置页 + 1 个原生应用排序页**、**14 个子系统**、**23 个开关/数值控制项**。下表逐项盘点其原版键名、默认值、系统行为、NEXTAOSP 当前状态及内置处置方式：

### 2.1 「桌面动画」页（`page-motion` — 15 项）

| # | 分组 | 原版功能项 | 原版 Key / 类型 | 原版默认与范围 | 原版行为摘要 | NEXTAOSP 现状 | 内置方案与归属通道 |
|---|---|---|---|---|---|---|---|
| 1 | 桌面动画 | 应用开关动画 | `motion_icon_transition` (bool) | 默认开 | A10 450ms 分区打开时序（下/近中 dx 250/dy 450ms，上区 dx 360/dy 200ms，缩放 450ms，裁切圆角 375ms，第 16ms 起步推进）；回桌弹簧锚定、二维初速方向保持、15° 斜抛回桌判定、自适应图标前后景分离弹簧 | `system.motion.v1` 契约已有；Launcher3 消费端未迁 | 扩展并接入 `system.motion.v1`（`opening` + `homeLanding`） |
| 2 | 桌面动画 | 应用内容随窗口缩放 *(v2.4)* | `motion_open_content_scale` (bool) | 默认开 | 修改打开动画初始正方形源裁切区，热启动时真实应用内容随窗口放大而非小区域裁切展开（系统启动页保持原样） | 未接入 | 扩充 `system.motion.v1` → `opening.openContentScale` |
| 3 | 桌面动画 | 启动页图标分层 *(v2.4)* | `motion_splash_layers` (bool) | 默认开 | 冷启动普通图标时取背景主色铺满系统启动页、中央仅画前景；专属启动图/品牌图/快照不接管 | `PrismSplashLayers` 已有精简实现（仅按 `ActivityInfo` 取层），缺主色算法与 Launcher 联动 | 升级 `PrismSplashLayers` + `system.motion.v1` → `splashLayers` |
| 4 | 桌面动画 | 桌面元素错落下沉 | `motion_workspace_dip` (bool) | 默认开 | 开关应用时图标/小组件按行错落上移/下沉；回到底栏时底栏增强下沉 `max(base×1.8, base×1.35+10dp)`；横向翻页立即打断归位 | 契约已有，Launcher3 消费端未迁 | 接入 `system.motion.v1` → `workspaceShift` |
| 5 | 桌面动画 | 最低下沉强度 *(v2.5)* | `motion_workspace_min_dp` (int 滑块) | `22 dp`（`0–60 dp`） | 调整轻抛回桌时的基础下沉距离；快速上抛仍按速度公式 `60dp×(0.2+0.9×\|v\|/22)` 叠加 | 未接入 | 扩充 `system.motion.v1` → `workspaceShift.minDipDp` + 速度系数 |
| 6 | 桌面动画 | 安卓 11 壁纸缩放 *(v2.5)* | `motion_wallpaper_zoom` (bool) | 默认开 | 恢复 A11 打开应用 450ms 壁纸缩小退后与回桌跟手放大行程，保留背景模糊 | Launcher3 仅有 `pref_allow_wallpaper_zooming` 开关，缺 450ms 打开动画 | 扩充 `system.motion.v1` → `wallpaperZoom`（并与 `pref_allow_wallpaper_zooming` 联动提示） |
| 7 | 桌面动画 | 翻页超出回弹 | `motion_page_recoil` (bool) | 默认开 | 桌面横向翻页末尾越界回弹 | 契约已有，Launcher3 消费端未迁 | 接入 `system.motion.v1` → `pageRecoil` |
| 8 | 经典交互 | 安卓 10 返回手势箭头 *(v2.5)* | `system_classic_back_arrow` (bool) | 默认开 | A10 细线返回箭头、跟手变角与弹簧收缩动效 | 未接入 | 新增 `system.navigation.v1` → `backArrow` |
| 9 | 经典交互 | 安卓 10 状态栏图标 *(v2.5)* | `system_classic_status_icons` (bool) | 默认开 | 覆盖状态栏/锁屏/下拉的 Wi-Fi、移动信号、状态图标和竖向电池，保持深浅反色与电量策略 | 未接入 | 新增 `system.status_icons.v1` |
| 10 | 经典交互 | 安卓 10 手势导航条 *(v2.5)* | `system_classic_navigation` (bool) | 默认开 | 小白条 `72dp × 2dp`、距底 `6dp`、绘制窗口 `16dp`；导航栏物理占位压至 `1px` 减少底部黑边 | 未接入（现有 Launcher3 仅防烧屏开关） | 新增 `system.navigation.v1` → `gesturePill` |
| 11 | 磁贴图标 | 安卓 11 磁贴图标 *(v2.5)* | `system_classic_tile_icons` (bool) | 默认关 | 35 个 A11 矢量图标替换 Wi-Fi/蓝牙/手电筒等 QS 磁贴图案，保留系统布局与动画 | 未接入 | 扩充 `system.qs_panel.v1` → `tileIconPack` |
| 12 | 系统外观 | 统一系统圆角 *(v2.5/2.6)* | `system_classic_rounding` (bool) | 默认开 | 使用 **Kyant Capsule G2 平滑圆角** 覆盖通知、通知图标、QS 磁贴、亮度滑块、系统对话框、音量面板、多任务卡片与桌面图标 | 未接入（目前仅各自独立普通圆角） | 新增 `system.corners.v1`（全局 Capsule G2 几何引擎） |
| 13 | 系统外观 | 系统圆角半径 *(v2.6)* | `system_corner_radius_dp` (int) | `8 dp`（`0` 为直角） | 控制通知、磁贴、滑块、音量面板、对话框、多任务缩略图半径 | 未接入 | 归入 `system.corners.v1`（支持统一半径 + 分部位独立覆写） |
| 14 | 系统外观 | 桌面图标圆角半径 *(v2.6)* | `launcher_icon_radius_dp` (int) | 默认跟随系统圆角，`0` 为直角 | 控制桌面、Dock、抽屉图标形状及底部搜索栏圆角 | 未接入 | 归入 `system.corners.v1` → `launcherIconRadiusDp` + `searchBarRadiusDp` |
| 15 | 系统外观 | 固定谷歌蓝配色 *(v2.5)* | `system_google_blue_theme` (bool) | 默认开 | 谷歌蓝强调色 + 浅色纯白底 / 深色中性黑灰底，关闭壁纸动态取色 | Prism 已有 `followSystemColors` 与固定色板机制 | 内置为 Prism 官方预设色板 `Google Blue Classic` + 一键开关 |
| 16 | 系统外观 | 竖屏音量条位置与长度 *(v2.5)* | `system_portrait_volume_offset_dp` / `system_portrait_volume_length_dp` (int) | 偏移 `0 dp`（负上正下），长度 `254 dp` | 调整竖屏音量面板纵向位置与滑块长度，横屏保持原生 | `system.volume_panel.v1` 已有，缺此两项几何参数 | 扩充 `system.volume_panel.v1` → `portraitOffsetDp` / `portraitLengthDp` |

### 2.2 「多任务」页（`page-recents` — 4 项）

| # | 原版功能项 | 原版 Key / 类型 | 原版默认 | 原版行为摘要 | NEXTAOSP 现状 | 内置方案与归属通道 |
|---|---|---|---|---|---|---|
| 17 | 多任务 Dock | `recents_overview_dock` (bool) | 默认开 | Overview 独立应用栏（竖屏底栏含搜索栏，正反横屏固定画面右侧居中）；图标 450ms 飞行 + 15ms 随机错峰过冲；多任务卡片 450ms 入场（270ms 伸展 + 180ms 回弹）；锁屏/不可见暂停刷新 | `system.motion.v1` 契约已有，Launcher3 未迁 | 扩充并接入 `system.motion.v1` → `recentsDock` |
| 18 | 从 Dock 启动小窗 | `recents_float_launch` (bool) | 默认开 | 点击多任务 Dock 应用以自由窗口启动 | 契约已有 `floatLaunchEnabled`，待对接现有小窗栈（LMOFreeform / 原生 Freeform） | 接入 `DockFreeformLauncher`（优先 LMOFreeform / `WINDOWING_MODE_FREEFORM`，不支持则降级普通启动） |
| 19 | 使用自选应用顺序 | `recents_custom_apps` (bool) | 默认关 | 替代系统预测推荐，按用户列表展示并每 2 秒轮换 | 未接入 | 归入用户级配置（`Settings.Secure` / Launcher 偏好，不随 `.prism` 主题包覆盖用户私密应用列表） |
| 20 | 选择应用与排序 | `AppPickerActivity` | 二级页 | 多选应用并拖拽/上下调整 Dock 展示顺序 | 未接入 | 在 Prism Studio `MotionStudioActivity` 内置原生 Compose 应用排序页 |

### 2.3 「锁屏息屏」页（`page-aod` — 5 项）

| # | 分组 | 原版功能项 | 原版 Key / 类型 | 原版默认 | 原版行为摘要 | NEXTAOSP 现状 | 内置方案与归属通道 |
|---|---|---|---|---|---|---|---|
| 21 | 锁屏时钟 | 启用旧版锁屏时钟 *(v2.5)* | `system_classic_lockscreen_clock` (bool) | 默认开 | A10/11 白色单行居中时钟（44dp 数字 + 5px 半透明阴影，无通知居中在屏高 36%，时钟与日期间距 12dp），日期下方内联显示早晚天气预报与蓝牙耳机名/电量 | `system.lockscreen.v1` 契约已有，SystemUI 消费端未完全接入 | 扩充 `system.lockscreen.v1` → `classicClock` |
| 22 | 助手边角 | 安卓 10 助手边角提示 *(v2.5)* | `system_classic_assist_corners` (bool) | 默认开 | 亮屏锁屏与桌面左右下角弧形提示条 + 四段回弹动画；桌面随导航条反色；进应用/抽屉/多任务/下拉/息屏隐藏；尊重系统“滑动呼出助理”总开关 | 未接入 | 归入 `system.navigation.v1` → `assistCorners` |
| 23 | 息屏壁纸 | 全屏息屏壁纸 | `aod_restore_earth` (bool) | 默认关 | 开启时联动系统 AOD；电源键息屏或黑屏抬手进入可见 AOD 显示锁屏壁纸，默认 10 秒后进入黑屏 Doze，提前亮屏取消计时 | `PrismAodWallpaperController` + `powerhub_prism.xml` 已部分接入 | 与 `system.motion.v1` → `ambientAod` 全面对齐并开放自定义超时/抬手 |
| 24 | 息屏壁纸 | 深色壁纸遮罩 | `aod_visibility` (bool) | 默认开 | 叠加 `mBehindAlpha = 0.8984375`（约 90% 黑色遮罩），关闭不额外压暗 | 已有开关，透明度尚未在 Prism Studio 暴露滑块 | 归入 `system.motion.v1` → `ambientAod.scrimAlpha`（0.0–1.0 连续可调） |
| 25 | 息屏壁纸 | 提高息屏面板亮度 | `aod_wallpaper_gain` (bool) | 默认开 | 在可见 Doze 及电源键开场窗口将内屏亮度请求下限拉升至 `0.025`，不降低原本更高的请求 | 已有开关，下限值未参数化 | 归入 `system.motion.v1` → `ambientAod.brightnessFloor`（0.0–0.15 可调） |

### 2.4 「网络定位」页与辅助能力（`page-network` / `ScopeRestarter`）

| # | 原版功能项 | 原版机制 | NEXTAOSP 处置 |
|---|---|---|---|
| 26 | 网络模式磁贴 *(v2.5)* | 整合 PixelNetworkTile 1.1.0：小磁贴图标直接绘出 `2G/3G/4G/4G+/5G/5G+`，点击/长按选 SIM 与制式，连 Wi-Fi 时仍可见蜂窝制式 | **内置为 SystemUI 原生 `NetworkModeTileService`**（在 `SystemUI` 注册，支持长按跳转网络设置，不归入 Prism 主题包以免切主题丢失蜂窝配置） |
| 27 | 网络定位仅使用基站 *(v2.5)* | 整合 GoogleLocationGuard 1.1.0：Hook 特定版本 GMS 过滤 Wi-Fi 定位结果 | **不纳入 Prism 视觉主题**；因其强绑定 GMS 闭源二进制版本，先记为可选框架级增强（若后续需要，在 `LocationManagerService` / 独立安全设置中按非 Hook 方案实现） |
| 28 | 页面内重启按钮 *(v2.5)* | `ScopeRestarter` 申请 Root 发送 `TERM` 杀进程 | 内置后 90% 以上参数走 `/data/system/prism/active/*.json` + `org.prismengine.action.THEME_CHANGED` **免重启热重载**；仅少数涉及图标缓存/资源表的改动在 Prism Studio 顶部提供特权签名级「软重载桌面 / 系统界面」按钮（无需 Root） |

---

## 3. Prism Engine Schema 扩展规范

基于 `source-voltageos/vendor/auroraos/prism-engine/prism-runtime/src/main/kotlin/org/prismengine/runtime/SystemContracts.kt` 现有契约进行增量扩展，保持向后兼容（所有新增字段均带默认值，旧 `.prism` 包可零修改正常加载）。

### 3.1 能力与暂存文件总表

| 能力 ID (`SystemCapabilities`) | 主题包路径 | 运行时暂存文件 (`/data/system/prism/active/`) | 状态 |
|---|---|---|---|
| `system.motion.v1` | `system/motion.json` | `motion.json` | **已有，扩充字段** |
| `system.corners.v1` | `system/corners.json` | `corners.json` | **新增** |
| `system.navigation.v1` | `system/navigation.json` | `navigation.json` | **新增** |
| `system.status_icons.v1` | `system/status_icons.json` | `status_icons.json` | **新增** |
| `system.volume_panel.v1` | `system/volume_panel.json` | `volume_panel.json` | **已有，扩充字段** |
| `system.lockscreen.v1` | `system/lockscreen.json` | `lockscreen.json` | **已有，扩充字段** |
| `system.qs_panel.v1` | `system/qs_panel.json` | `qs_panel.json` | **已有，扩充字段** |

*(同步更新 `PackIo.kt` 的 `SYSTEM_DOC_PATH` 正则、`SystemCapabilities.ALL`、`SYSTEM_DOCUMENTS`、`PrismSystemTheme` 字段及 `PrismSystemBridge.kt` 的 `readActive*` / `writeActive*` / `stageSystemAssets()`。)*

### 3.2 扩充已有契约字段

#### (1) `system.motion.v1`（`SystemMotionSpec` 增量字段）

```kotlin
// 1. SystemOpeningMotionSpec 追加：
val openContentScaleEnabled: Boolean = true,      // 应用内容随窗口缩放
val openContentSourceSquare: Boolean = true,      // 初始正方形源裁切区

// 2. SystemWorkspaceShiftSpec 追加：
val minDipDp: Float = 22f,                        // 0..60 dp，轻抛最低下沉强度
val maxVelocityDipDp: Float = 60f,                // 0..120 dp，高速满幅下沉
val hotseatBoostMultiplier: Float = 1.8f,         // 1.0..2.5，回到底栏额外下沉倍率
val hotseatMinExtraDp: Float = 10f,               // 0..32 dp，底栏最低附加位移
val interruptOnPageDrag: Boolean = true,          // 横向翻页立即打断归位

// 3. 新增子段 SystemWallpaperZoomSpec：
@Serializable
data class SystemWallpaperZoomSpec(
    val enabled: Boolean = true,
    val openingDurationMs: Int = 450,             // 100..1000 ms
    val zoomScale: Float = 1.0f,                  // 0.5..1.5（相对系统原生景深幅度）
    val curve: MotionCurveSpec = MotionCurveSpec(type = "cubic", x1 = 0.2f, y1 = 0f, x2 = 0f, y2 = 1f),
)

// 4. SystemRecentsDockSpec 追加：
val dockFlightMs: Int = 450,                      // 150..900 ms，图标与搜索栏飞行时长
val dockIconStaggerMs: Int = 15,                  // 0..60 ms，随机错峰起步间隔
val cardEntryTotalMs: Int = 450,                  // 150..900 ms，多任务卡片入场总时长
val cardExtendRatio: Float = 0.6f,                // 0.3..0.85（默认 270/450 = 0.6，伸展/回弹比）
val shuffleEntranceOrder: Boolean = true,         // 图标入场随机顺序

// 5. SystemMotionSpec 追加：
val wallpaperZoom: SystemWallpaperZoomSpec = SystemWallpaperZoomSpec(),
```

#### (2) `system.volume_panel.v1`（`SystemVolumePanelSpec` 增量字段）

```kotlin
val portraitOffsetDp: Int = 0,                    // -300..300 dp，负值上移，正值下移
val portraitLengthDp: Int = 254,                  // 120..420 dp，竖屏滑块长度
```

#### (3) `system.qs_panel.v1`（`SystemQsPanelSpec` 增量字段）

```kotlin
/** `stock` | `classic_a11` | `custom_pack` */
val tileIconStyle: String = "stock",
```

#### (4) `system.lockscreen.v1`（`LockScreenClockSpec` 增量字段）

```kotlin
@Serializable
data class ClassicLockscreenClockSpec(
    val enabled: Boolean = false,
    val fontSizeDp: Float = 44f,                  // 28..72 dp
    val centerYFraction: Float = 0.36f,           // 0.18..0.55，无通知时垂直居中位置
    val dateSpacingDp: Float = 12f,               // 0..32 dp
    val shadowRadiusPx: Float = 5f,               // 0..16 px
    val shadowAlpha: Float = 0.45f,               // 0..1
    val inlineWeatherSummary: Boolean = true,     // 日期下方内联早晚天气主句
    val inlineHeadsetBattery: Boolean = true,     // 日期下方内联蓝牙耳机名与电量
)
// LockScreenClockSpec 追加：
val classic: ClassicLockscreenClockSpec = ClassicLockscreenClockSpec(),
```

### 3.3 新增三大 Prism 契约

#### (1) `system.corners.v1`（`SystemCornersSpec` — Capsule G2 平滑圆角）

```kotlin
@Serializable
data class SystemCornersSpec(
    val enabled: Boolean = false,
    /** `capsule_g2` (Kyant 连续曲率) | `circular` (原生圆弧) | `squircle` */
    val profile: String = "capsule_g2",
    /** 全局默认系统圆角半径（0..64 dp，0 = 直角，PixelMotionSuite 默认 8）。 */
    val systemRadiusDp: Int = 8,
    /** 桌面/Dock/抽屉图标圆角半径；null 表示跟随 systemRadiusDp。 */
    val launcherIconRadiusDp: Int? = null,
    /** 桌面底部搜索栏圆角半径；null 表示跟随 launcherIconRadiusDp。 */
    val searchBarRadiusDp: Int? = null,
    /** 以下分部位覆写；null 表示跟随 systemRadiusDp，实现高度自定义。 */
    val notificationRadiusDp: Int? = null,
    val qsTileRadiusDp: Int? = null,
    val sliderRadiusDp: Int? = null,
    val dialogRadiusDp: Int? = null,
    val recentsCardRadiusDp: Int? = null,
    /** Capsule G2 曲率延伸系数（0.2..0.8，默认 0.5286651）。 */
    val capsuleExtension: Float = 0.5286651f,
)
```

#### (2) `system.navigation.v1`（`SystemNavigationSpec` — 手势条、返回箭头与助手边角）

```kotlin
@Serializable
data class GesturePillSpec(
    /** `stock` | `classic_a10` | `custom` */
    val style: String = "stock",
    val widthDp: Float = 72f,                     // 36..160 dp
    val heightDp: Float = 2f,                     // 1..6 dp
    val bottomMarginDp: Float = 6f,               // 2..20 dp
    val drawWindowHeightDp: Float = 16f,          // 8..32 dp
    val minimalInset1px: Boolean = false,         // 导航栏物理占位 1px（减少底部黑边）
)

@Serializable
data class BackArrowSpec(
    /** `stock` | `classic_a10` | `custom` */
    val style: String = "stock",
    val strokeWidthDp: Float = 2.5f,              // 1.0..5.0 dp
    val arrowLengthDp: Float = 18f,               // 10..32 dp
    val springStiffness: Float = 1500f,           // 200..3000
    val springDamping: Float = 0.75f,             // 0.3..1.2
    val customColor: String? = null,
)

@Serializable
data class AssistCornersSpec(
    val enabled: Boolean = false,
    val showOnLockscreen: Boolean = true,
    val showOnHome: Boolean = true,
    val arcLengthDp: Float = 44f,                 // 20..80 dp
    val strokeWidthDp: Float = 3f,                // 1.5..6 dp
    val animDurationMs: Int = 360,                // 120..800 ms
)

@Serializable
data class SystemNavigationSpec(
    val gesturePill: GesturePillSpec = GesturePillSpec(),
    val backArrow: BackArrowSpec = BackArrowSpec(),
    val assistCorners: AssistCornersSpec = AssistCornersSpec(),
)
```

#### (3) `system.status_icons.v1`（`SystemStatusIconsSpec` — 状态栏与竖向电池）

```kotlin
@Serializable
data class SystemStatusIconsSpec(
    /** `stock` | `classic_a10` | `custom_pack` */
    val style: String = "stock",
    val applyWifi: Boolean = true,
    val applySignal: Boolean = true,
    val applySystemStatus: Boolean = true,
    /** `stock` | `classic_a10_vertical` | `circle` */
    val batteryStyle: String = "stock",
    val iconScale: Float = 1.0f,                  // 0.8..1.25
)
```

### 3.4 固定配色预设（无需新通道）

在 Prism Studio 与 `prism-runtime` 内置色板预设中新增 **`Google Blue Classic`**（`paletteMode = FIXED`，主强调色 `#1A73E8`，浅色底 `#FFFFFF`，深色底 `#121212` / `#1E1E1E` 中性灰黑），并联动 `Settings.Secure.prism_follow_system_colors = 0`；关闭后恢复 `prism_follow_system_colors = 1` 与 Monet 动态取色。

### 3.5 热重载 vs 软重载矩阵

| 通道 / 项 | 生效方式 | 说明 |
|---|---|---|
| `motion.json`（开合/下沉/壁纸缩放/回弹/Dock 曲线/AOD/Splash） | **实时热重载** | 监听 `THEME_CHANGED` + `generation.txt` 500ms 节流缓存 |
| `volume_panel.json`（位置与长度） | **实时热重载** | 下次按音量键重建滑块布局即生效 |
| `navigation.json`（返回箭头/助手边角/手势条尺寸） | **实时热重载** | `minimalInset1px` 切换时仅需通知 `NavigationBarView` 重新下发 inset |
| `corners.json`（通知/QS/音量/多任务/对话框） | **实时热重载**（已打开对话框重开生效）；**桌面图标圆角需刷新 Launcher 图标缓存** | 图标形状变更时由 `PrismSystemBridge` 发广播触发 Launcher `IconCache.clear()`，无需杀进程 |
| `status_icons.json` / `qs_panel.tileIconStyle` / `lockscreen.clock.classic` | **实时或软重载 SystemUI 图标视图** | 仅在系统视图未刷新时提示一键软重载 |

---
---

## 4. Prism Studio 页面架构设计（完整内置原版配置页）

沿用 Prism Studio 现有的 **独立子工坊 Activity + 隐式 Intent Action 深链** 模式（与 `LockscreenStudioActivity`、`UdfpsStudioActivity`、`QsStudioActivity` 保持统一），采用 Compose M3E 与 **渐进式披露** 布局：

- **外层卡片**：严格对应原版 PixelMotionSuite v2.6 的全部开关、滑块与预设，开箱即用。
- **内层「Prism 高级调参」**：点击卡片或展开按钮后，开放底层物理曲线（预设 / 三次贝塞尔 / 分段贝塞尔 / MotionVm 表达式）、弹簧刚度阻尼、分部位圆角与几何尺寸。
- **单一数据源同步**：所有改动通过 `PrismSystemBridge.writeActive*()` 原子写入 `/data/system/prism/active/*.json`，并同步更新对应的 `Settings.Secure` 用户覆写键与主题包草稿状态（可直接「导出为 `.prism` 主题包」）。

### 4.1 `StudioActivity` 首页入口扩展

在 `StudioActivity.kt` 的 `active` 集合中，现有 3 张 Banner 卡片（锁屏画廊 / 指纹图标工坊 / 控制中心工坊）下方新增 2 张 Banner 卡片：

1. **动效与多任务工坊 · Motion Studio**（`org.nextaosp.action.MOTION_STUDIO`）
   - 摘要：桌面开合曲线、内容缩放、壁纸景深、错落下沉、启动页分层与多任务 Dock
2. **外观与交互工坊 · Appearance Studio**（`org.nextaosp.action.APPEARANCE_STUDIO`）
   - 摘要：Capsule G2 平滑圆角、图标形状、谷歌蓝经典配色、音量条几何、手势条与状态栏图标

### 4.2 新增 `MotionStudioActivity`（承接原版「桌面动画」+「多任务」+「选择应用与排序」）

- **Intent Action**：`org.nextaosp.action.MOTION_STUDIO`（另注册别名 `org.nextaosp.action.RECENTS_DOCK_STUDIO`）
- **Extra 参数**：`tab` = `"motion"` | `"recents"` | `"dock_picker"`
- **Tab 1：桌面与窗口动效（`motion`）**
  - **预设条**：一键切换 `Pixel A10 经典` / `Pixel A11` / `干脆高速 (Snappy)` / `弹跳 (Bouncy)` / `AOSP 原生 (Stock)` / `自定义`。
  - **应用开关动画卡片**：总开关；展开可调 `a10TotalMs`、`startAdvanceMs`、下/上区 `dx/dy` 时长、位置/缩放/裁切曲线编辑器、回桌弹簧刚度/阻尼、15° 斜抛判定角、前后景分层弹簧。
  - **应用内容随窗口缩放卡片**：独立开关 + 初始正方形源裁切开关。
  - **启动页图标分层卡片**：总开关；展开可调背景模式（主色 / 纯色 / 自定义色）、前景缩放比例（`0.5–1.5×`）、图层缓存有效期。
  - **桌面元素错落下沉卡片**：总开关 + 外层直出「最低下沉强度」滑块（`0–60 dp`，默认 `22 dp`，含「恢复默认 22 dp」按钮）；展开可调高速上限、底栏倍率、翻页打断开关。
  - **安卓 11 壁纸缩放卡片**：总开关（自动检测并提示 Launcher3「允许壁纸缩放」状态）；展开可调打开时长、缩放幅度、曲线。
  - **翻页超出回弹卡片**：总开关；展开可调超调张力、最大超调比例、归位时长。
- **Tab 2：多任务与 Dock（`recents`）**
  - **多任务 Dock 卡片**：总开关；展开可调停靠边（自动 / 底部 / 右侧）、最大图标数、图标尺寸、胶囊圆角、液态玻璃开关、入场过冲倍率、飞行时长（450ms）、错峰间隔（15ms）、多任务卡片伸展/回弹比例（270/180ms）。
  - **从 Dock 启动小窗卡片**：独立开关（自动标注当前小窗后端：LMOFreeform / 原生自由窗口）。
  - **应用建议与自选排序卡片**：
    - 「使用自选应用顺序」开关（用户级偏好，独立于 `.prism` 主题包）。
    - 「选择应用与排序」按钮 → 打开原生 Compose **`DockAppOrderSheet` / 二级页**（替代原版 `AppPickerActivity`）：支持搜索应用、勾选/取消、拖拽或上移/下移排序、清空恢复系统推荐，实时写入共享存储供 Launcher3 读取。

### 4.3 新增 `AppearanceStudioActivity`（承接原版「系统外观」+「经典手势/返回/状态栏」）

- **Intent Action**：`org.nextaosp.action.APPEARANCE_STUDIO`
- **Extra 参数**：`section` = `"corners"` | `"palette"` | `"volume"` | `"navigation"` | `"status_icons"`（打开时自动滚动并高亮目标分区）
- **分区 1：平滑圆角与图标形状（`corners`）**
  - 实时几何预览卡片（直观展示 Capsule G2 vs 普通圆弧对比）。
  - 外层：统一系统圆角总开关 + 曲线类型（`Capsule G2` / `标准圆弧` / `超椭圆`）+「系统圆角半径（dp）」整数输入/滑块（默认 `8 dp`，`0` 直角）+「桌面图标圆角半径（dp）」独立输入/滑块（含底部搜索栏联动提示）。
  - 展开高级项：分别覆写通知卡片、QS 磁贴、亮度/音量滑块、系统对话框、多任务缩略图、桌面搜索栏圆角与 `capsuleExtension` 平滑系数。
- **分区 2：固定配色与动态取色（`palette`）**
  - 外层：「固定谷歌蓝配色」一键开关（切换至 `Google Blue Classic` 色板，浅白深黑灰）；关闭恢复壁纸 Monet 动态取色。
  - 展开：跳转 Prism 主色板自定义任意强调色与浅/深底色。
- **分区 3：竖屏音量条位置与长度（`volume`）**
  - 实时竖屏比例示意条。
  - 外层：「纵向偏移（dp）」整数输入/步进（默认 `0 dp`，负上正下）+「滑块长度（dp）」整数输入/滑块（默认 `254 dp`）+ 恢复默认按钮。
  - 底部快捷联动现有音量面板样式/液态玻璃/圆角设置（复用 `SystemVolumePanelSpec`，避免多套入口打架）。
- **分区 4：手势导航条与返回箭头（`navigation`）**
  - 「安卓 10 手势导航条」总开关 +「1 像素最小底部占位（消除应用底边黑条）」开关；展开可调宽（72dp）/ 高（2dp）/ 距底（6dp）/ 窗口高（16dp）。
  - 「安卓 10 返回手势箭头」总开关；展开可调线宽、箭头长度、跟手变角弹簧刚度/阻尼与自定义颜色。
- **分区 5：状态栏经典图标（`status_icons`）**
  - 「安卓 10 状态栏图标」总开关；展开可分项开关 Wi-Fi / 移动信号 / 状态图标、切换电池样式（原生 / A10 竖向 / 圆形）及缩放比例。

### 4.4 扩展已有 `LockscreenStudioActivity`（承接原版「锁屏与息屏」）

- **Intent Action**：复用 `org.auroraaosp.action.LOCKSCREEN_STUDIO`，新增 Extra `section` = `"clock"` | `"assist"` | `"aod"`
- 新增三个分组卡片：
  1. **经典锁屏时钟与内联摘要（`clock`）**：开关「启用安卓 10/11 白色单行时钟」+ 内联早晚天气预报开关 + 内联蓝牙耳机电量开关；展开可调字号（44dp）、无通知纵坐标（36%）、时钟日期间距（12dp）、阴影半径与透明度。
  2. **助手边角提示（`assist`）**：开关「安卓 10 助手边角提示」（分别控制锁屏/桌面显示）；展开可调弧长、线宽、四段回弹时长，并展示当前默认数字助理状态。
  3. **全屏息屏壁纸（`aod`）**：开关「全屏息屏壁纸」（联动系统 AOD）+「深色壁纸遮罩」开关与透明度滑块（默认 90%）+「提高息屏面板亮度」开关与亮度下限滑块（默认 `0.025`）+ 熄屏超时滑块（`0 = 不自动熄屏` 或 `3–60 s`，默认 `10 s`）+「黑屏抬手重建息屏窗口」开关。

### 4.5 扩展已有 `QsStudioActivity`（承接原版「磁贴图标」）

- **Intent Action**：复用 `org.auroraaosp.action.QS_STUDIO`，新增 Extra `section` = `"tile_icons"`
- 在现有图标与磁贴外观分页新增「磁贴图标集」卡片：`系统默认` / `安卓 11 经典矢量（35 枚）` / `跟随当前 Prism 主题包`，不改变当前 MistOS / RisingOS 面板布局。

---

## 5. 系统功能入口映射表（多入口一键直达）

所有外部入口均使用隐式 Action（并指定 `org.prismengine.studio` 包名回退保护），点击直达 Prism Studio 对应工坊及对应分区，且在目标页内可一键返回原系统设置：

| 系统功能位置 | 具体文件（相对 `source-voltageos/`） | 新增入口标题 | 跳转目标 Action + Extra |
|---|---|---|---|
| **Launcher3 桌面总设置** | `packages/apps/Launcher3/res/xml/launcher_preferences.xml` | 桌面动效与多任务（Prism） | `org.nextaosp.action.MOTION_STUDIO` (`tab=motion`) |
| **Launcher3 主屏幕设置** | `packages/apps/Launcher3/res/xml/launcher_home_screen_preferences.xml` | 开合动效、下沉与壁纸缩放 | `org.nextaosp.action.MOTION_STUDIO` (`tab=motion`) |
| **Launcher3 图标设置** | `packages/apps/Launcher3/res/xml/launcher_icons_preferences.xml` | 图标平滑圆角与形状（Capsule） | `org.nextaosp.action.APPEARANCE_STUDIO` (`section=corners`) |
| **Launcher3 最近任务设置** | `packages/apps/Launcher3/res/xml/launcher_recents_preferences.xml` | 多任务 Dock 与应用排序 | `org.nextaosp.action.MOTION_STUDIO` (`tab=recents`) |
| **系统设置 → 显示** | `packages/apps/Settings/res/xml/display_settings.xml` | 系统圆角、配色与动效（Prism） | `org.nextaosp.action.APPEARANCE_STUDIO` (`section=corners`) |
| **系统设置 → 声音与振动** | `packages/apps/Settings/res/xml/sound_settings.xml` | 竖屏音量条位置与外观 | `org.nextaosp.action.APPEARANCE_STUDIO` (`section=volume`) |
| **系统设置 → 系统 → 手势导航** | `packages/apps/Settings/res/xml/gesture_navigation_settings.xml` | 手势导航条与返回箭头样式 | `org.nextaosp.action.APPEARANCE_STUDIO` (`section=navigation`) |
| **系统设置 → 锁屏与息屏** | `packages/apps/Settings/res/xml/security_lockscreen_settings.xml` | 经典锁屏时钟、助手边角与全屏息屏壁纸 | `org.auroraaosp.action.LOCKSCREEN_STUDIO` (`section=aod`) |
| **系统设置 → 默认数字助理** | `packages/apps/Settings/res/xml/manage_assist.xml` | 助手边角提示（Prism） | `org.auroraaosp.action.LOCKSCREEN_STUDIO` (`section=assist`) |
| **Powerhub → Prism 引擎页** | `packages/apps/Powerhub/res/xml/powerhub_prism.xml` | 新增「动效与多任务工坊」「外观与圆角工坊」入口；现有「全屏息屏壁纸」「音量面板」区块增加“高级调参”直达 | `MOTION_STUDIO` / `APPEARANCE_STUDIO` / `LOCKSCREEN_STUDIO` |
| **Powerhub → 主题 / 界面** | `packages/apps/Powerhub/res/xml/powerhub_theme.xml` | 平滑圆角与经典配色 | `org.nextaosp.action.APPEARANCE_STUDIO` (`section=corners`) |
| **Powerhub → 状态栏** | `packages/apps/Powerhub/res/xml/powerhub_statusbar.xml` | 状态栏经典图标与电池样式 | `org.nextaosp.action.APPEARANCE_STUDIO` (`section=status_icons`) |
| **Powerhub → 快捷设置** | `packages/apps/Powerhub/res/xml/powerhub_monet_qs.xml` | 磁贴图标风格（含 A11 经典） | `org.auroraaosp.action.QS_STUDIO` (`section=tile_icons`) |
| **Powerhub → 锁屏** | `packages/apps/Powerhub/res/xml/powerhub_lockscreen.xml` | 锁屏经典时钟、助手边角与息屏壁纸 | `org.auroraaosp.action.LOCKSCREEN_STUDIO` (`section=clock`) |
| **控制中心（QS 编辑）** | `frameworks/base/packages/SystemUI/`（`NetworkModeTileService`） | 「网络模式」磁贴（2G/3G/4G/4G+/5G/5G+） | 长按直达 `Settings.ACTION_NETWORK_OPERATOR_SETTINGS` / SIM 设置 |

---

## 6. AOSP 源码落点与兼容性/互斥规则

### 6.1 源码落点总览

| 子系统 | 源码路径（相对 `source-voltageos/`） | 关键实现 |
|---|---|---|
| **Prism 契约与桥接** | `vendor/auroraos/prism-engine/prism-runtime/`、`vendor/auroraos/prism-studio/prism-system-bridge/` | `SystemContracts.kt`、`PackIo.kt`、`PrismSystemBridge.kt` |
| **Prism Studio UI** | `vendor/auroraos/prism-studio/prism-studio/` | `MotionStudioActivity.kt`、`AppearanceStudioActivity.kt`、扩展 `LockscreenStudioActivity.kt` / `QsStudioActivity.kt` / `StudioActivity.kt` |
| **桌面动效与多任务 Dock** | `packages/apps/Launcher3/`（配合 `vendor/auroraos/launcher3/pixelmotion/`） | `PrismMotionConfig.java`（含 `MotionExpressionEvaluator`）、`OpeningTiming`、`OpeningContent`、`PixelHomeLanding`、`HomeFling`、`PixelWorkspaceShift`、`WallpaperZoomController`、`PixelPageRecoil`、`RecentsDockHost`、`DockIconEntrance`、`CardEntryPhase`、`DockFreeformLauncher`、`LauncherIconCorners` |
| **启动页分层** | `packages/apps/Launcher3/` + `frameworks/base/libs/WindowManager/Shell/.../startingsurface/` | `HomeSplashSender` + 升级 `PrismSplashLayers.java`（背景 8×8×8 量化主色 + 居中前景） |
| **Capsule G2 平滑圆角** | `frameworks/base/packages/SystemUI/` + `frameworks/base/core/java/android/graphics/drawable/`（或 SystemUI 共享工具类） | 共享 `PrismCapsulePath.kt`（Kyant G2 算法）供通知、通知图标、QS 磁贴、滑块、音量面板、SystemUI 对话框、多任务缩略图与桌面图标统一调用 |
| **竖屏音量条位置与长度** | `frameworks/base/packages/SystemUI/src/com/android/systemui/volume/` | 读取 `volume_panel.json` 的 `portraitOffsetDp` / `portraitLengthDp` 应用到竖屏 `VolumeDialogImpl` / Prism 音量面板窗口 |
| **手势条 / 返回箭头 / 助手边角** | `frameworks/base/packages/SystemUI/src/com/android/systemui/navigationbar/` & `assist/` | 读取 `navigation.json`；重写干净的 `ClassicBackEdgePanel`、`ClassicNavigationPill`、`PrismAssistCornerOverlay` |
| **状态栏图标 / A11 磁贴图标** | `frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/` & `qs/tiles/` | 读取 `status_icons.json` 与 `qs_panel.json` 的 `tileIconStyle`；内置 Apache-2.0 矢量资源 |
| **经典锁屏时钟 + 摘要 / 全屏 AOD 壁纸** | `frameworks/base/packages/SystemUI/src/com/android/systemui/prism/`、`keyguard/`、`doze/` + `services/.../WallpaperManagerService.java` | 扩展现有 `PrismAodWallpaperController.kt` 支持全参数化；新增 `PrismClassicLockscreenClock.kt` 与内联天气/蓝牙摘要绑定 |
| **网络模式磁贴** | `frameworks/base/packages/SystemUI/src/com/android/systemui/qs/tiles/NetworkModeTile.java` | 读取 `TelephonyManager` / `SubscriptionManager` 显示实时制式并弹窗切换允许网络模式 |

### 6.2 共存与防冲突规则

1. **与 `pref_allow_wallpaper_zooming`（Launcher3 现有开关）**：开启 `motion.wallpaperZoom` 时自动尊重系统壁纸缩放允许位；若用户关闭了 Launcher3 原生壁纸缩放，Studio 页内给出明确提示并提供一键开启。
2. **与 ColorOS 开合弹簧**：`system.motion.v1` 统一接管开合时序后，不再并存两套硬编码弹簧补丁；可通过 `preset` 切换风格。
3. **与 Prism Liquid Glass v2 / MistOS & RisingOS QS**：Capsule G2 平滑圆角与 AGSL 液态玻璃裁剪路径共用同一个 `PrismCapsulePath`，避免玻璃折射边角与原生圆角错位重影；A11 磁贴图标只替换图标矢量，不破坏 MistOS/RisingOS 网格布局。
4. **与现有 `powerhub_prism.xml` 音量/AOD 开关**：保持现有 `Settings.Secure` 键（`aurora_aod_wallpaper_*`、`aurora_volume_panel_*`）双向同步到 `/data/system/prism/active/*.json`，确保从 Powerhub、系统设置、Prism Studio 任意一处修改都完全一致。
5. **降级与安全模式**：检测到 `/data/system/prism/safe_mode.flag` 时所有新增消费端立即回退原生 AOSP/VoltageOS 渲染与交互，绝不卡死 SystemUI 或 Launcher3。

---

## 7. 分阶段实施路线与验收门禁

每阶段完成代码编写、补丁归档、单模块编译与 `selinux_policy` 门禁后再进入下一阶段：

| 阶段 | 交付范围 | 编译与验证门禁 |
|---|---|---|
| **M1：契约 + Bridge + Prism Studio 全量页面 + 系统入口** | 扩展 `SystemContracts.kt` / `PackIo.kt` / `PrismSystemBridge.kt`；实现 `MotionStudioActivity`、`AppearanceStudioActivity`、`DockAppOrderSheet` 及 `LockscreenStudioActivity`/`QsStudioActivity`/`StudioActivity` 扩展；挂好 Launcher3 / Settings / Powerhub 全部直达入口 | `m AuroraPrismStudio Launcher3QuickStep Settings Powerhub` 全部 0 报错；JSON 序列化与越界校验测试通过 |
| **M2：Launcher3 动效 + 多任务 Dock + 启动页分层** | 升级并接入 `pixelmotion`（v2.6 全量：开合/内容缩放/16ms 起步/回桌弹簧/15° 斜抛/错落下沉/壁纸缩放/翻页回弹）；接入 `RecentsDockHost`（竖屏底栏/横屏右侧/随机错峰/卡片 270+180ms/小窗启动/自选排序）；升级 `PrismSplashLayers` | `m Launcher3QuickStep SystemUI` 0 报错；热切换 `motion.json` 预设与关闭开关恢复原生 |
| **M3：Capsule G2 平滑圆角 + 竖屏音量条 + 经典配色** | 实现共享 `PrismCapsulePath` 并接入通知/图标/QS 磁贴/滑块/对话框/多任务/桌面图标与搜索栏；音量面板接入 `portraitOffsetDp`/`portraitLengthDp`；内置 `Google Blue Classic` 预设色板 | `m SystemUI Launcher3QuickStep AuroraPrismStudio` 0 报错；验证圆角 `0 dp`（直角）与 `8/24 dp` 与液态玻璃无错位 |
| **M4：手势条 / 返回箭头 / 状态栏图标 / A11 磁贴图标 / 网络模式磁贴** | 实现 `navigation.json`（A10 细条 + 1px 占位 + 细线返回箭头）、`status_icons.json`（A10 状态栏与竖向电池）、A11 35 枚磁贴矢量及 SystemUI 内置 `NetworkModeTile` | `m SystemUI Launcher3QuickStep` 0 报错；验证横竖屏切换与深浅色反色无闪烁 |
| **M5：经典锁屏时钟与摘要 + 助手边角 + AOD 全参数化 + 重放补丁归档** | 实现 `PrismClassicLockscreenClock`（含内联天气/蓝牙耳机电量）、`PrismAssistCornerOverlay`、全参数化 `PrismAodWallpaperController`；导出可重放补丁组至 `patches/nextaosp/pixelmotion/` 并登记进 `scripts/build-nextaosp.sh` `SERIES` | `m services SystemUI Launcher3QuickStep AuroraPrismStudio selinux_policy` 0 报错；真机按清单逐项验收（`waffle`） |

---

## 8. 搜索关键词与相关文档

- **搜索关键词**：`PixelMotionSuite`、`SystemMotionSpec`、`SystemCornersSpec`、`SystemNavigationSpec`、`SystemStatusIconsSpec`、`PrismCapsulePath`、`MotionStudioActivity`、`AppearanceStudioActivity`、`RecentsDockHost`、`PrismSplashLayers`、`PrismAodWallpaperController`、`NetworkModeTile`
- **相关文档**：
  - [20261122-pixel-motion-suite.md](20261122-pixel-motion-suite.md)（v2.3.16 早期移植记录）
  - [20261122-pixel-motion-suite-motion-checklist.md](20261122-pixel-motion-suite-motion-checklist.md)（范围 1 详细验收勾选表）
  - [20261204-pixel-motion-suite-prism-integration.md](20261204-pixel-motion-suite-prism-integration.md)（旧 uwu 基线 Prism 接入设计）
  - [20261224-nextaosp-incomplete-features.md](20261224-nextaosp-incomplete-features.md)（NEXTAOSP 缺口总表）

