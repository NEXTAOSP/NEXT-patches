# PixelMotionSuite 完整内置与 Prism 引擎底层深度接入设计方案

| 项 | 内容 |
|----|------|
| 日期 | 2026-12-04 |
| 目标基线 | AuroraAOSP（`uwu_cerro-cp2a` / Android 17 / API 37） |
| 上游参考 | `reference/upstreams/pixelmotionsuite` @ `a44acb2`（v2.3.16，Apache-2.0；AOD 部分含 `Cheese-nya/aod-wallpaper` MIT） |
| 关联文档 | [20261122-pixel-motion-suite.md](20261122-pixel-motion-suite.md)、[20261122-pixel-motion-suite-motion-checklist.md](20261122-pixel-motion-suite-motion-checklist.md)、[20261203-prism-system-channels.md](20261203-prism-system-channels.md)、[20261203-prism-lockscreen-glass-depth.md](20261203-prism-lockscreen-glass-depth.md) |
| GOAL 文件 | [docs/GOAL-20261204-pixel-motion-prism.md](../GOAL-20261204-pixel-motion-prism.md) |
| 状态口径 | 设计定稿，按 GOAL 分阶段实施；未真机验收项一律标「未验收」 |

---

## 1. 设计目标与 Prism 引擎初衷

PixelMotionSuite 原版是一个面向 Pixel Launcher 907 的 LSPosed 模块，包含四大子系统：
1. **桌面动效（Motion）**：应用开合曲线与分段时序、第 16ms 起步推进、回桌弹簧锚定与过冲收束、15° 斜抛回桌判定、自适应图标前后景分离弹簧、桌面元素错落下沉、翻页超调回弹。
2. **多任务 Dock（Recents Dock）**：Overview 独立应用栏（竖屏底栏 / 横屏右侧）、入场过冲曲线、任务卡片防遮挡拟合、小窗启动桥、应用选择与推荐融合。
3. **全屏息屏壁纸（Ambient AOD Wallpaper）**：系统 AOD 保持壁纸显示、非 ambient 转发、十秒黑屏超时（含黑屏抬手重建窗口）、可选深色遮罩、面板亮度下限提升（含电源键开场窗口）。
4. **启动页图标分层（Splash Layers）**：桌面/底栏/抽屉冷启动时提取 `AdaptiveIconDrawable` 背景主色与前景层，通过签名级跨进程通道交给 WM Shell 绘制分层启动页。

### 为什么要按 Prism 引擎的初衷做“最底层可高度自定义”？

Prism 引擎的核心哲学是 **“主题包不止换皮，而是声明式地定义系统交互与物理气质（Be yourself）”**。
如果只是把 PixelMotionSuite 搬进 ROM 再在 Prism 里挂一个 `enabled: true/false` 开关，那只是把一个固定风格写死在系统里，违背了 Prism 的初衷。

因此，本次内置遵循三条架构原则：
1. **引擎原语化（Primitive-first）**：将 PixelMotionSuite 四大模块内部所有硬编码常量（曲线控制点、分段时长、弹簧刚度与阻尼、过冲收束阈值、斜抛角度、错落下沉幅度、翻页张力、Dock 停靠几何与入场曲线、AOD 超时与亮度/遮罩、启动页背景模式与前景缩放）全部下沉为**可声明、可热重载的底层运动与行为原语**。
2. **曲线可编程（Programmable Curves）**：除了内置预设（`pixel_a10`、`pixel_a11`、`stock`、`linear`、`snappy`、`bouncy`）和参数化曲线（`cubicBezier`、`piecewiseBezier`、`spring`），还支持复用 Prism `MotionVm` 语法的表达式（如 `"1 - pow(1 - t, 3)"` 或 `"spring(200, 0.8, 0, 1)"`），让不同主题包（如 MD3 Expressive、Win10 Metro、iOS/ColorOS 风格）在**同一套底层物理引擎**上呈现截然不同的手感，无需维护多套互斥的硬编码补丁。
3. **零依赖消费 + 安全降级 + 优先级清晰**：
   - 消费端（Launcher3、SystemUI、WM Shell、Framework）**不直接链接 `:prism-runtime`**，遵循现有 `PrismSystemTheme` / `PrismLauncherIcons` 模式，直接读取 `/data/system/prism/active/motion.json`，配合 `generation.txt` 节流缓存与本地二次数值 clamp。
   - 任何损坏 JSON、越界参数、缺失文件或 `safe_mode.flag` 均静默降级，绝不阻塞主线程或导致 SystemUI / Launcher 崩溃循环。
   - **配置优先级**：`safe_mode.flag` 熔断 > 用户显式总关/手选锁定 > 活动 `.prism` 主题包 `system/motion.json` > PixelMotionSuite 内置默认 > AOSP 库存行为。

---

## 2. Prism 引擎契约设计：`system.motion.v1`

### 2.1 能力注册与暂存契约

| 层 | 文件 | 改动 |
|----|------|------|
| 契约定义 | `prism-runtime/.../SystemContracts.kt` | 新增 `SystemCapabilities.MOTION = "system.motion.v1"`，加入 `SystemCapabilities.ALL` 与 `SYSTEM_DOCUMENTS += "motion"`；`PrismSystemTheme` 新增 `val motion: SystemMotionSpec? = null` |
| 打包校验 | `prism-runtime/.../PackIo.kt` | `SYSTEM_DOC_PATH` 正则加入 `motion`（匹配 `system/motion.json`） |
| 严格校验 | `prism-runtime/.../SystemContracts.kt` (`compileSystemTheme`) | 逐段校验物理参数合法范围；若声明了 `MotionProgram` 表达式，在打包/加载期预编译验证语法与指令数上限（≤ 64），非法直接拒绝 |
| 暂存桥接 | `prism-system-bridge/.../PrismSystemBridge.kt` | 在 `stageSystemAssets()` 中将 `sys.motion` 序列化写入 `/data/system/prism/active/motion.json`（world-readable，随 `generation.txt` 原子切换，触发 `org.prismengine.action.THEME_CHANGED`） |
| 示范主题 | `prism-studio/themes/md3-expressive/`、`win10-metro/` | 补齐 `system/motion.json` 示范配置（MD3E 用 Pixel A10 弹性曲线，Win10 Metro 用干脆高速曲线与零过冲），用于编译与真机热切换验证 |

### 2.2 `system/motion.json` 完整 Schema（`SystemMotionSpec`）

所有字段均带合理默认值，主题包可只声明需要覆盖的子段：

```json
{
  "preset": "pixel_a10",
  "opening": {
    "enabled": true,
    "a10TotalMs": 450,
    "fallbackDurationScale": 1.27,
    "lowerOrNearCenter": { "dxMs": 250, "dyMs": 450, "iconFadeDelayMs": 25, "iconFadeMs": 50 },
    "upper": { "dxMs": 360, "dyMs": 200, "iconFadeDelayMs": 25, "iconFadeMs": 40 },
    "scaleMs": 450,
    "cropRadiusMs": 375,
    "startAdvanceMs": 16,
    "positionCurve": { "type": "cubic", "x1": 0.2, "y1": 0.0, "x2": 0.0, "y2": 1.0 },
    "scaleCurve": { "type": "preset", "name": "a10_exaggerated" },
    "cropCurve": { "type": "preset", "name": "a10_exaggerated" }
  },
  "homeLanding": {
    "enabled": true,
    "stiffness": 200.0,
    "dampingRatio": 0.8,
    "settleDampingRatio": 1.0,
    "forceTopTracking": true,
    "redirectFling": true,
    "diagonalMinAngleDeg": 15.0,
    "iconLayerSpring": {
      "enabled": true,
      "openingStiffness": 180.0,
      "openingDamping": 0.65,
      "landingStiffness": 220.0,
      "landingDamping": 0.72
    }
  },
  "workspaceShift": {
    "enabled": true,
    "dipDistanceDp": 24.0,
    "staggerMs": 18,
    "durationMs": 320,
    "curve": { "type": "cubic", "x1": 0.2, "y1": 0.0, "x2": 0.0, "y2": 1.0 }
  },
  "pageRecoil": {
    "enabled": true,
    "overshootTension": 1.0,
    "maxOvershootFraction": 0.12,
    "settleDurationMs": 260
  },
  "recentsDock": {
    "enabled": true,
    "edgeMode": "auto",
    "maxIcons": 5,
    "iconSizeDp": 52,
    "cornerRadiusDp": 28,
    "entryOvershoot": 1.2,
    "entryCurve": { "type": "preset", "name": "a10_overview_overshoot" },
    "fitTaskAboveShelf": true,
    "cardScale": 1.0,
    "floatLaunchEnabled": true,
    "useGlass": true
  },
  "ambientAod": {
    "enabled": false,
    "timeoutMs": 10000,
    "scrimAlpha": 0.8984375,
    "brightnessFloor": 0.025,
    "pickupToAod": true
  },
  "splashLayers": {
    "enabled": true,
    "backgroundMode": "dominant",
    "customBackgroundColor": null,
    "foregroundScale": 1.0,
    "lifetimeMs": 1200
  }
}
```

#### `MotionCurveSpec` 统一曲线原语

支持四种模式，消费端统一编译为 `Interpolator`（或 `PrismMotionEvaluator`）：
- `preset`：`stock` / `linear` / `a10_exaggerated` / `a11_exaggerated` / `a11_aggressive` / `a10_overview_overshoot` / `snappy` / `bouncy`
- `cubic`：`x1`, `y1`, `x2`, `y2`（标准三次贝塞尔，x 夹在 `0..1`，y 夹在 `-2..3` 允许过冲）
- `piecewise`：两段三次贝塞尔 + 分割点 `(splitX, splitY)`（完整表达 Android 10 / 11 两段式夸张曲线）
- `expression`：Prism `MotionVm` 表达式字符串（输入 `t ∈ [0,1]`，编译期校验语法与 64 指令上限，运行期零分配栈求值）

#### 安全夹取范围（Runtime 与消费端双重校验）

| 参数 | 合法范围 | 超界处理 |
|------|----------|----------|
| `a10TotalMs` / `scaleMs` / `cropRadiusMs` / `dxMs` / `dyMs` | `80..1200` ms | 打包报错；消费端 clamp |
| `fallbackDurationScale` | `0.4..2.5` | 打包报错；消费端 clamp |
| `startAdvanceMs` | `0..64` ms | 打包报错；消费端 clamp |
| `stiffness` | `50..2000` | 打包报错；消费端 clamp |
| `dampingRatio` / `settleDampingRatio` | `0.2..2.0` | 打包报错；消费端 clamp |
| `diagonalMinAngleDeg` | `5..60`° | 打包报错；消费端 clamp |
| `dipDistanceDp` | `0..96` dp | 打包报错；消费端 clamp |
| `entryOvershoot` | `0..3.0` | 打包报错；消费端 clamp |
| `timeoutMs` (AOD) | `0`（不熄屏）或 `3000..60000` ms | 打包报错；消费端 clamp |
| `scrimAlpha` (AOD) | `0.0..1.0` | 打包报错；消费端 clamp |
| `brightnessFloor` (AOD) | `0.0..0.15` | 打包报错；消费端 clamp |
| `foregroundScale` (Splash) | `0.5..1.5` | 打包报错；消费端 clamp |

---

## 3. 四大子系统落点与改造方式

### 3.1 模块一：桌面动效（Motion）—— 参数化升级

**现状**：`vendor/auroraos/launcher3/pixelmotion/src/com/android/launcher3/pixelmotion/` 已有 14 个类并已通过 `apply_pixel_motion.py` 接入 `source/packages/apps/Launcher3/`，已编译通过。

**改造清单**：
1. **新增 `PrismMotionConfig.java`**（Launcher3 侧读取器）：
   - 读取 `/data/system/prism/active/motion.json`，检测 `safe_mode.flag` 与 `generation.txt`（500ms 节流），支持 `THEME_CHANGED` 即时失效刷新。
   - 内置轻量 `MotionExpressionEvaluator`（实现 Prism `MotionVm` 子集：`+ - * / pow exp sin cos abs min max clamp smoothstep cubicBezier`），无任何外部依赖。
   - 解析 `MotionCurveSpec` 为缓存的 `Interpolator` 实例，避免每帧分配对象。
2. **新增 `PixelMotionPrefs.java` 优先级裁决**：
   - 每个子项支持三态：`FOLLOW_THEME`（默认，跟随 Prism 主题包或内置默认）、`FORCE_ON`、`FORCE_OFF`。
   - 原有开关布尔值兼容保留；当用户显式关闭时，主题包不可强制打开。
3. **底层参数化接入**：
   - `MotionCurve.java`：保留原有预设常量，新增基于 `PrismMotionConfig.CurveSpec` 的工厂方法。
   - `OpeningTiming.java` / `PixelOpening.java` / `OpeningStart.java`：从 `PrismMotionConfig.opening()` 读取总时长、上下区 dx/dy/fade 时长、起步推进毫秒数、位置/缩放/裁切曲线。
   - `PixelHomeLanding.java` / `PixelHomeSpringController.java` / `HomeFling.java` / `A10ForegroundSpring.java` / `LandingForegroundSpring.java` / `PixelIconLayers.java`：读取弹簧刚度、阻尼、二次收束阻尼、TOP 锚定开关、斜抛角度阈值、前后景分离弹簧参数。
   - `PixelWorkspaceShift.java`：读取下沉距离、错落延迟、时长与曲线。
   - `PixelPageRecoil.java`：读取超调张力、最大超调比例与回弹时长。

### 3.2 模块二：多任务 Dock（Recents Dock）—— 完整原生移植

**上游参考**：`reference/upstreams/pixelmotionsuite/pixel-suite/src/dev/pixelmotion/a10/recents/`（20 个文件）。

**AuroraAOSP 源码落点**（均在 `source/packages/apps/Launcher3/` 与 `vendor/auroraos/launcher3/pixelmotion/`）：
- 新增包 `com.android.launcher3.pixelmotion.recents`：
  - `RecentsDockConfig.java`：桥接 `PrismMotionConfig.recentsDock()` 与用户偏好。
  - `DockEdge.java`：根据 `RecentsView` 旋转方向将画面底部（竖屏）或画面右侧（正/反横屏）映射到宿主容器坐标；支持 Prism `edgeMode`（`auto`/`bottom`/`right`）。
  - `DockEntryCurve.java`：支持默认 A10 Overview 过冲曲线、Prism `entryOvershoot` 调参以及自定义 `MotionCurveSpec`。
  - `ShelfGeometry.java`：将多任务卡片拟合在 Dock 搁架之上，不拉伸缩略图或实时 Surface。
  - `DockSelectionStore.java` + `DockSuggestions.java`：持久化用户固定应用列表与 Launcher 预测应用融合（原生 `SharedPreferences` + `PredictionRowView`/热座推荐，不依赖 XSharedPreferences 或 `ContentProvider` 跨进程 hack）。
  - `OverviewDockView.java` + `RecentsDockHost.java`：独立 Overview 应用栏视图（圆角胶囊背景，可选跟随 `system.glass.v1` 半透明/模糊风格，自适应图标渲染、点击缩放反馈、入场/退场尾段动画）。
  - `DockFreeformLauncher.java`：替代原 `NativeWindowBridge`（去除对外部 `dev.nativecomplements.module` 的依赖），使用系统签名级 `ActivityOptions.setLaunchWindowingMode(WINDOWING_MODE_FREEFORM)` + 合理居中边界启动小窗；若设备不支持自由窗口则静默降级为普通启动。
- **Launcher3 挂载点**：
  - `quickstep/src/com/android/quickstep/views/RecentsView.java`：Overview 状态变化回调中驱动 `RecentsDockHost` 挂载/进度更新/几何拟合。
  - `quickstep/src/com/android/quickstep/fallback/RecentsState.java` 或 `LauncherState.java` / `BaseActivityInterface.java`：在 `fitTaskAboveShelf` 开启时修正任务卡片安全区下边界。
  - `quickstep/src/com/android/quickstep/AbsSwipeUpHandler.java`：支持 `RotatedHomeFinish` 与 `ExitTaskbarDeferral` 语义，避免横屏/手势退场闪烁。

### 3.3 模块三：全屏息屏壁纸（Ambient AOD Wallpaper）—— 完整原生移植

**上游参考**：`reference/upstreams/pixelmotionsuite/pixel-suite/src/dev/pixelambient/aod/`（10 个文件，含 MIT 许可的 `aod-wallpaper`）。

**AuroraAOSP 源码落点**（`source/frameworks/base/`）：
1. **统一配置读取**：
   - `packages/SystemUI/src/com/android/systemui/prism/PrismSystemTheme.kt` 新增 `Motion` / `AmbientAod` 数据类与解析器（读 `/data/system/prism/active/motion.json` 的 `ambientAod` 段）。
   - `Settings.Secure` 键：
     - `aurora_aod_wallpaper_enabled`（用户开关，默认 0；显式值优先于主题包）
     - `aurora_aod_wallpaper_dim`（遮罩开关，默认 1）
     - `aurora_aod_wallpaper_gain`（面板亮度下限提升开关，默认 1）
2. **Framework 侧（`services`）**：
   - `services/core/java/com/android/server/wallpaper/WallpaperManagerService.java`：在 `setInAmbientMode()` 中，当全屏 AOD 壁纸生效且为默认内屏时，向合资格壁纸引擎转发 `inAmbientDisplay = false`，保持锁屏壁纸原画面。
   - 同时保留 `Settings.Secure` 读取与多用户隔离（仅作用于当前用户，不干扰其他用户）。
3. **SystemUI 侧**：
   - 新增 `packages/SystemUI/src/com/android/systemui/prism/PrismAodWallpaperController.kt`：
     - 统一管理 `isAodWallpaperActive()`（需系统 `doze_always_on=1` 且用户/主题启用且未与 Avium 全屏互斥）。
     - 管理可配置超时状态机（默认 10s，可由 Prism `ambientAod.timeoutMs` 自定义，0 表示不自动熄屏）：从内屏实际进入可见 Doze 起计时，到期调用 `DozeMachine.requestState(DOZE)`；提前唤醒立即取消；支持黑屏抬手（`REASON_SENSOR_PICKUP`）转为可见 AOD 并重建计时窗口。
     - 管理面板亮度下限（默认 `0.025f`，可由 Prism `ambientAod.brightnessFloor` 自定义）：在可见 DOZE/DOZE_SUSPEND 或电源键开场 ON→DOZE 窗口内抬高下限，不降低原本更高的亮度请求。
   - 挂载点：
     - `packages/SystemUI/src/com/android/systemui/statusbar/phone/DozeParameters.java`（`getDisplayNeedsBlanking` / `shouldShowLightRevealScrim` / AOD 壁纸能力判断）。
     - `packages/SystemUI/src/com/android/systemui/statusbar/phone/ScrimState.java`（`AOD` 状态根据 `scrimAlpha` 应用背板遮罩）。
     - `packages/SystemUI/src/com/android/systemui/doze/DozeService.java` & `DozeMachine.java`（接入超时与亮度下限控制器）。

### 3.4 模块四：启动页图标分层（Splash Layers）—— 完整原生移植

**上游参考**：`reference/upstreams/pixelmotionsuite/pixel-suite/src/dev/pixelsuite/splash/`（6 个文件）。

**AuroraAOSP 源码落点**（`Launcher3` + `frameworks/base/libs/WindowManager/Shell`）：
1. **Launcher 侧**（`com.android.launcher3.pixelmotion.splash`）：
   - `SplashPolicy.java`：颜色量化提取背景主色（8×8×8 RGB 桶加权平均）、前景可见性判断、容器合法性判定（仅桌面/底栏/抽屉/抽屉推荐普通应用，排除文件夹/小组件/跨用户）。
   - `HomeSplashSender.java`：在 `FloatingIconView.fetchIcon` 获取 `AdaptiveIconDrawable` 后，在后台线程提取 144×144 前景与背景主色；在 `QuickstepLauncher.startActivitySafely` 拿到 `ActivityOptions.getLaunchCookie()` 时，附带时间戳与目标 `ComponentName` 发送受签名权限 `android.permission.CONTROL_REMOTE_APP_TRANSITION_ANIMATIONS` 保护的定向广播给 `com.android.systemui`（原生实现，不再需要 Xposed hook `QuickstepTransitionManager$7` 匿名类，直接修改 `QuickstepTransitionManager.java` 具名逻辑）。
2. **WM Shell 侧**（`frameworks/base/libs/WindowManager/Shell/src/com/android/wm/shell/startingsurface/`）：
   - 新增 `PrismSplashLayers.java`：
     - 持有签名权限保护的接收器（仅接受 `android.permission.CONTROL_REMOTE_APP_TRANSITION_ANIMATIONS` 且包名为系统默认 Launcher 的投递）与 `LaunchLayers` 短生命周期缓存（默认 1200ms，可由 Prism `splashLayers.lifetimeMs` 配置）。
     - 读取 `/data/system/prism/active/motion.json` 的 `splashLayers` 段（支持 `backgroundMode`: `dominant` / `solid` / `custom`、`customBackgroundColor`、`foregroundScale`）。
     - 挂载进 `SplashscreenContentDrawer.java`：仅当窗口为系统普通图标启动页（无专属启动图/品牌图、非快照）时，按 `launchCookie` + `component` 取层并绘制主色背景 + 缩放后的前景图标；未命中或超时（32ms 等待上限）立即回退原生逻辑，绝不阻塞冷启动。

---

## 4. 设置入口与用户控制权

为确保用户随时可查看、覆写、关闭并恢复默认：
1. **Launcher 设置页**（`packages/apps/Launcher3/src/com/android/launcher3/settings/`）：
   - 保留并扩展「Pixel Motion / 动效与多任务」分区：应用开合动画、桌面错落下沉、翻页回弹、多任务 Dock、Dock 小窗启动、启动页图标分层，并标注“当前由 Prism 主题控制 / 用户手动覆写”。
2. **系统扩展设置页**（`packages/apps/uwuSettingsExt` Compose）：
   - 在息屏/个性化设置中提供「全屏息屏壁纸」分组：总开关、深色遮罩、面板亮度下限、超时显示，均写标准 `Settings.Secure` 键，并提示与 Prism 主题包的协同关系。

---

## 5. 完整开发流程与分阶段验收标准

严格按依赖顺序分 6 个阶段推进，每个阶段都以**可编译 + 产物验证 + 补丁可重放**为出口：

| 阶段 | 内容 | 必达验收门禁 |
|------|------|-------------|
| **Phase 1** | Prism Engine `system.motion.v1` 契约 + 校验 + `PrismSystemBridge` 暂存 + 示范主题 | `aurora_prism_runtime` / `aurora_prism_core` / `AuroraPrismStudio` 编译通过；`SystemContracts` 单测通过 |
| **Phase 2** | Launcher3 `PrismMotionConfig`（含曲线/表达式引擎）+ 桌面 Motion 14 文件全面参数化 | `Launcher3QuickStep` 编译通过；DEX 命中 `PrismMotionConfig`；主机单测通过 |
| **Phase 3** | 多任务 Dock（Recents Dock + Task Shelf + Freeform 启动）完整移植并接入 `PrismMotionConfig` | `Launcher3QuickStep` 编译通过；DEX 命中 `RecentsDockHost`/`OverviewDockView`/`DockFreeformLauncher` |
| **Phase 4** | 全屏息屏壁纸（`WallpaperManagerService` + `PrismAodWallpaperController` + Doze/Scrim）完整移植并接入 `PrismSystemTheme.motion()` | `services` + `SystemUI` 编译通过；DEX 命中 `PrismAodWallpaperController` 与 `WallpaperManagerService` 挂点 |
| **Phase 5** | 启动页图标分层（Launcher `HomeSplashSender` + WM Shell `PrismSplashLayers`）完整移植并接入 Prism 配置 | `Launcher3QuickStep` + `SystemUI`（含 WMShell）编译通过；DEX 命中 `HomeSplashSender`/`PrismSplashLayers` |
| **Phase 6** | 设置入口 + 补丁集同步（`patches/uwu/prism-engine/`、`patches/uwu/prism-motion/`、`vendor/auroraos/`）+ 最终联合编译与文档回填 | 全目标联合编译 EXIT:0；补丁 `git apply --check --reverse` 通过；文档区分已编译验证与真机待验收项 |

---

## 6. 风险与约束

1. **R8 裁剪风险**：SystemUI 与 Launcher3 均开启 R8；所有新增控制器必须挂在确定可达的执行链上，编译后必须直接检查最终产品 APK/JAR 的 DEX，不以中间 jar 为准。
2. **与 ColorOS 弹簧 / Avium AOD 共存**：Launcher 侧接入 `system.motion.v1` 后，`LAUNCHER_PIXEL_MOTION` 成为统一可编程动效引擎，与旧 `LAUNCHER_COLOROS_APP_TRANSITION_SPRING` 仍维持 apply 期互斥保护；AOD 壁纸与 Avium 时钟并行，仅在用户开启且系统 AOD 开启时生效。
3. **跨进程安全边界**：Splash Layers 广播强制要求 `android.permission.CONTROL_REMOTE_APP_TRANSITION_ANIMATIONS` 并校验发送方包名；`motion.json` 由特权 `PrismSystemBridge` 原子写入 `/data/system/prism/active/`，消费端只读并做二次数值夹取。
4. **编译资源纪律**：所有 AOSP 编译均在独立后台进程运行，按主机资源限制并发（`-j8`~`-j10`），不阻塞会话；真机未实测项严格标注「未验收」；默认不执行 `git commit`。

---

## 7. 当前落地清单与验证状态（2026-12-04）

### 7.1 已落地源码与真相源

| 层 | 路径 | 说明 |
|----|------|------|
| Prism Runtime | `source/external/aurora-prism-engine/prism-runtime/src/main/kotlin/org/prismengine/runtime/{SystemContracts.kt,PackIo.kt}`（已同步至 `vendor/auroraos/prism-engine/`） | 新增 `SystemCapabilities.MOTION = "system.motion.v1"`、`SystemMotionSpec`（7 大原语组）、`MotionCurveSpec`（含 `MotionProgram` 预编译校验）、`SYSTEM_DOC_PATH` 放行 `system/motion.json` |
| Prism Bridge & 主题 | `source/external/aurora-prism-studio/prism-system-bridge/.../PrismSystemBridge.kt`、`themes/{md3-expressive,win10-metro}/{manifest.json,system/motion.json}`（已同步至 `vendor/auroraos/prism-studio/`） | 原子暂存 `motion.json`（及 `glass.json`）至 `/data/system/prism/active/`；两套内置主题分别声明弹性与干脆两套动效气质 |
| Launcher3 Motion | `vendor/auroraos/launcher3/pixelmotion/src/com/android/launcher3/pixelmotion/PrismMotionConfig.java` + 既有 14 文件参数化（已同步至 `source/packages/apps/Launcher3/`） | 零依赖 JSON + `generation.txt` 节流读取器、轻量 `MotionVm` 表达式/分段贝塞尔求值器；全部开合/回桌/斜抛/前后景弹簧/错落下沉/翻页回弹接入 `PrismMotionConfig` |
| Launcher3 Recents Dock | `vendor/auroraos/launcher3/pixelmotion/src/com/android/launcher3/pixelmotion/recents/{DockEdge,ShelfGeometry,DockSelectionStore,DockFreeformLauncher,OverviewDockView,RecentsDockHost}.java` + `LauncherRecentsView.java` 挂点 | 竖屏底栏 / 横屏右侧、自定义过冲曲线、卡片防遮挡几何、原生 Freeform 小窗启动（不支持自动降级） |
| Launcher3 & WM Shell Splash | `.../pixelmotion/splash/{SplashPolicy,HomeSplashSender}.java`、`QuickstepLauncher.java`、`frameworks/base/libs/WindowManager/Shell/.../startingsurface/{PrismSplashLayers,SplashscreenContentDrawer}.java` | 签名权限 `CONTROL_REMOTE_APP_TRANSITION_ANIMATIONS` 跨进程传层、按 Prism `splashLayers` 配置绘制普通应用启动页主色背景与前景 |
| Framework & SystemUI AOD | `WallpaperManagerService.java`、`PrismSystemTheme.kt`、`PrismAodWallpaperController.kt`、`DozeService.java`、`DozeMachine.java`、`ScrimState.java` | 非 ambient 转发、可配置超时（含黑屏抬手 `pickup` 重建窗口）、可配置深色遮罩与面板亮度下限 |
| 设置入口 | `LauncherSettingsScreen.kt` + `Launcher3/res/values/strings.xml`；`uwuSettingsExt/src/org/uwuaosp/settingsext/aod/AodWallpaperSettingsActivity.kt` + 中英资源 + `AndroidManifest.xml` + `SettingsExtActivity.kt` | Launcher 侧 6 项开关；`uwuSettingsExt` 侧采用 Prism 语义原语（`PrismShell`/`PrismCollection`/`PrismNode`） |

### 7.2 可重放补丁集

- `patches/uwu/prism-motion/frameworks-base-prism-motion.patch`（`git apply --check --reverse` 通过）
- `patches/uwu/prism-motion/launcher3-prism-motion-hooks.patch`（`git apply --check --reverse` 通过）
- `patches/uwu/prism-motion/uwu-settings-ext-aod.patch`（`git apply --check --reverse` 通过）

### 7.3 验证状态

- **主机单测**：`vendor/auroraos/launcher3/pixelmotion/tests/run_host_tests.sh` **通过**（Launcher 701 曲线与 152 条回桌斜抛断言全绿）。
- **补丁反向校验**：三份补丁均通过 `git apply --check --reverse`。
- **AOSP 联合编译与产品 DEX 核对**：**待执行**（当前 `source/out/.lock` 正被并行构建 `uni-glass-v2c` 占用；待其释放后执行 `setsid` 独立后台编译 `aurora_prism_runtime aurora_prism_core AuroraPrismStudio Launcher3QuickStep SystemUI services uwuSettingsExt` 并逐一核对产品 DEX）。
- **真机验收**：**未验收**（需在编译与 DEX 核对通过后，在目标真机逐项验证开合曲线热切换、回桌斜抛、多任务 Dock 横竖屏与小窗、全屏息屏壁纸与超时/亮度、启动页分层以及关闭开关恢复默认）。
