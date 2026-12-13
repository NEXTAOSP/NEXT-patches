# GOAL：PixelMotionSuite 完整内置 + Prism 引擎 `system.motion.v1` 底层可自定义接入

> 日期：2026-12-04  
> 项目：AuroraAOSP（`uwu_cerro-cp2a` / Android 17 / API 37）  
> 详细设计：[docs/features/20261204-pixel-motion-suite-prism-integration.md](features/20261204-pixel-motion-suite-prism-integration.md)  
> 状态口径：未真机验收的一律标「未验收」，不宣称真机可用；默认不 commit；禁止热推 `Settings.apk`。

---

## 目标 1：Prism 引擎底层能力 `system.motion.v1`（Runtime + Bridge + 示范主题）

1. **`prism-runtime`**（`source/external/aurora-prism-engine` 与 `vendor/auroraos/prism-engine` 保持一致）：
   - `SystemContracts.kt` 新增 `SystemCapabilities.MOTION = "system.motion.v1"`，加入 `ALL` 与 `SYSTEM_DOCUMENTS += "motion"`；
   - 新增可高度自定义的 `SystemMotionSpec`（覆盖 `opening`、`homeLanding`、`workspaceShift`、`pageRecoil`、`recentsDock`、`ambientAod`、`splashLayers`）及 `MotionCurveSpec`（支持 `preset` / `cubic` / `piecewise` / Prism `MotionProgram` 表达式）；
   - `compileSystemTheme` 对所有物理数值范围与 `MotionProgram` 表达式做严格校验；
   - `PackIo.kt` 放行 `system/motion.json`。
2. **`prism-system-bridge`**（`source/external/aurora-prism-studio` 与 `vendor/auroraos/prism-studio` 保持一致）：
   - `PrismSystemBridge.kt` 暂存 `sys.motion` 到 `/data/system/prism/active/motion.json`（world-readable，随 `generation.txt` 原子切换）；
   - `md3-expressive` 与 `win10-metro` 示范主题补齐 `system/motion.json`（呈现差异化动效气质）。

**验收**：`aurora_prism_runtime`、`aurora_prism_core`、`AuroraPrismStudio` 编译通过；`SystemContracts` 校验覆盖正常与非法用例。

---

## 目标 2：桌面动效（Motion）底层参数化并接入 `PrismMotionConfig`

1. Launcher3 新增 `com.android.launcher3.pixelmotion.PrismMotionConfig`（读取 `/data/system/prism/active/motion.json`，含 `safe_mode.flag` 退避、`generation.txt` 节流、轻量 `MotionVm` 表达式与分段贝塞尔求值器、所有参数二次 clamp）。
2. 将 `MotionCurve`、`OpeningTiming`、`OpeningStart`、`PixelOpening`、`PixelHomeLanding`、`PixelHomeSpringController`、`HomeFling`、`A10ForegroundSpring`、`LandingForegroundSpring`、`PixelIconLayers`、`PixelWorkspaceShift`、`PixelPageRecoil` 全部改为从 `PrismMotionConfig` 动态取参（无主题包时 100% 保持 PixelMotionSuite 2.3.16 默认值；用户关闭开关时 100% 走库存逻辑）。
3. 同步更新 `vendor/auroraos/launcher3/pixelmotion/` 真相源与主机单测。

**验收**：`Launcher3QuickStep` 编译通过；DEX 命中 `PrismMotionConfig` 与表达式求值器；主机单测通过。

---

## 目标 3：多任务 Dock（Recents Dock）完整原生移植 + Prism 控制

1. 在 Launcher3 新增 `com.android.launcher3.pixelmotion.recents.*`：
   - `DockEdge`（竖屏底栏 / 横屏右侧映射 + Prism `edgeMode`）、`DockEntryCurve`（支持 Prism 自定义过冲与曲线）、`ShelfGeometry`（任务卡片防遮挡拟合）、`DockSelectionStore` + `DockSuggestions`（固定应用 + 预测应用融合）、`OverviewDockView` + `RecentsDockHost`（独立应用栏 UI 与动画）、`DockFreeformLauncher`（原生小窗启动，不支持时安全降级）。
2. 挂入 `RecentsView` 与 Overview 布局/手势链路，全部参数由 `PrismMotionConfig.recentsDock()` 与用户开关驱动。

**验收**：`Launcher3QuickStep` 编译通过；DEX 命中 `RecentsDockHost`、`OverviewDockView`、`DockFreeformLauncher`。

---

## 目标 4：全屏息屏壁纸（Ambient AOD Wallpaper）完整原生移植 + Prism 控制

1. `PrismSystemTheme.kt` 新增 `motion()` / `ambientAod()` 读取器（读 `/data/system/prism/active/motion.json` 的 `ambientAod` 段）。
2. Framework `WallpaperManagerService.setInAmbientMode` 接入全屏 AOD 壁纸非 ambient 转发（按当前用户隔离，支持用户开关与主题包控制）。
3. SystemUI 新增 `PrismAodWallpaperController.kt`，接入 `DozeParameters`、`ScrimState.AOD`、`DozeService`/`DozeMachine`：
   - 可配置超时黑屏（默认 10s，支持黑屏抬手 `pickup` 重建窗口）；
   - 可配置深色遮罩（默认 `0.8984375`）；
   - 可配置面板亮度下限（默认 `0.025f`，含电源键开场窗口）。

**验收**：`services` 与 `SystemUI` 编译通过；产品 DEX 命中 `PrismAodWallpaperController` 及 `WallpaperManagerService` 挂点。

---

## 目标 5：启动页图标分层（Splash Layers）完整原生移植 + Prism 控制

1. Launcher3 新增 `com.android.launcher3.pixelmotion.splash.*`（`SplashPolicy`、`HomeSplashSender`），在冷启动普通应用图标时提取前景与背景主色，经签名权限 `CONTROL_REMOTE_APP_TRANSITION_ANIMATIONS` 定向发往 SystemUI。
2. WM Shell 新增 `com.android.wm.shell.startingsurface.PrismSplashLayers`，接入 `SplashscreenContentDrawer`：按 `launchCookie` + `component` 匹配并按 Prism `splashLayers` 配置（背景模式/自定义色/前景缩放/有效期）绘制分层启动页；未命中或非普通启动页立即回退原生。

**验收**：`Launcher3QuickStep` 与 `SystemUI` 编译通过；产品 DEX 命中 `HomeSplashSender`、`PrismSplashLayers`。

---

## 目标 6：设置入口 + 补丁集重放 + 联合编译与文档收口

1. 补齐 Launcher 设置页开关与 `uwuSettingsExt`（Compose）全屏息屏壁纸设置入口，明确「用户手选 > 主题包 > 默认」优先级。
2. 同步更新可重放补丁集（`patches/uwu/prism-engine/`、`patches/uwu/prism-motion/`、`vendor/auroraos/launcher3/pixelmotion/`）与 `scripts/apply-*`，校验 `git apply --check --reverse`。
3. 后台联合编译 `aurora_prism_runtime aurora_prism_core AuroraPrismStudio Launcher3QuickStep SystemUI services uwuSettingsExt`，逐一核对最终产品 DEX，回填详细验证记录与真机待验收清单到文档。

---

## 执行顺序

`目标 1` → `目标 2` → `目标 3` → `目标 4` → `目标 5` → `目标 6`
