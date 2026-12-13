# GOAL：全系统统一 Kyant0 液态玻璃 + 锁屏字形玻璃 + 仿 ColorOS 连贯时钟动画

> 日期：2026-12-05
> 设备：nubia NX721J / Z60 Ultra（`cerro`，`320243913409`，Android 17 / `uwu_cerro-cp2a-userdebug`）
> 设计文档：[20261205-unified-liquid-glass-and-cos-clock.md](features/20261205-unified-liquid-glass-and-cos-clock.md)
> 纪律：先写文档后实施；改动必须落盘可重放补丁；独立后台编译；禁止热推 `Settings.apk`；默认不 commit；未真机验收不宣称完成。

---

## 目标 1：RenderEngine 底层修复与字形遮罩玻璃支持

- [ ] 修复 `source/frameworks/native/libs/renderengine/skia/SkiaRenderEngine.cpp`：
  - 同层 `backgroundBlurRadius > 0` + `postProcessTarget == SampleTarget::Behind` 时，将已模糊的画布快照作为 `postProcessEffect` 输入，解决模糊被 `SkBlendMode::kSrc` 吞掉的问题。
  - 支持带 `buffer`（字形 Alpha 遮罩）的层搭配 2-child `SAMPLE_BEHIND` shader（`inLayer` + `inMask`），以 `kSrcOver` 输出纯字形玻璃并跳过常规 buffer 覆盖绘制。

## 目标 2：Prism 契约扩展与实时热重载通道

- [ ] 扩展 `SystemGlassSpec`（`system.glass.v1`）：全局光学参数（`enabled`、`refraction`、`refractionHeightDp`、`depthEffect`、`blurRadiusDp`、`edgeHighlight`、`chromatic`、`saturation`、`lightAngleDeg`、`cornerRadiusDp`、`tint`）+ 分作用域开关与覆写（`qs`、`lock`、`launcherSearch`、`recentsDock`、`prismUi`），向后兼容旧 `glass.json`。
- [ ] 扩展 `SystemMotionSpec`（`system.motion.v1`）：新增 `fluidClock` 段（`enabled`、`useFluidDigits`、`followHandFactor`、`clockResponse`、`clockDamping`、`iconResponse`、`iconBounce`、`fadeEnd`、`largeStretch`、`smallStretch`、`homeStretch`、`glassDigits`）。
- [ ] `PrismSystemBridge` 增加原子写入与广播热重载 `glass.json` / `motion.json` 能力。

## 目标 3：全系统统一 Kyant0 真液态玻璃（零假边框、零背板）

- [ ] SystemUI `PrismLiquidGlass.kt`：
  - 彻底删除锁屏圆角矩形背板（`resolveLockClockGlassBounds`），改为纯**字形液态玻璃** `PrismClockGlyphGlass`（`BufferStateLayer` + 双输入 Kyant0 AGSL shader，字外完全透明）。
  - QS 面板消费完整 Kyant0 扩展参数并依赖目标 1 的模糊链路。
  - 移除遗留 `AuroraShadeGlass` 分叉，统一收口到 `PrismLiquidGlass`。
- [ ] Launcher3 新增共享 `PrismKyantGlass.kt`（Kyant0 AGSL + `RenderEffect.createChainEffect(..., blur)`，读 Prism `glass.json` 热重载）：
  - 替换 `SearchBarUI.kt` 的私自简化版 `LiquidSearchGlass` 与 `aurora_qs_glass` 开关。
  - 替换 `OverviewDockView.java` 的“半透明底 + 1dp 边框”假玻璃。
- [ ] Prism Core `RecipeSurface.kt`：`NovaFloatingCapsuleBar` 接入 Kyant0 真液态玻璃（作用域 `prismUi`，读 Prism `glass.json`，低版本/关闭安全降级）。

## 目标 4：完整移植 PenguinOS 仿 ColorOS 连贯时钟动画（Prism 高自由度控制）

- [ ] 移植 `FluidDigits.kt` 至 SystemUI Shared。
- [ ] 移植 `LockscreenClockFace.kt`、`CosFluidClock.kt`、`HomeClockRenderer.kt` 至 SystemUI，接入 `ClockRegionElementProvider`、`LockscreenContent`、`FromLockscreenToGoneTransition`、`SceneContainerTransitions`、`InWindowLauncherUnlockAnimationManager`、`KeyguardUnlockAnimationController`、`CustomizationProvider` 与 Dagger 模块。
- [ ] 所有动画物理参数与开关改为由 Prism `motion.json` (`fluidClock`) 驱动并热重载；与 `PrismClockGlyphGlass` 联动实现流体字形玻璃。
- [ ] 移植 Launcher3 侧 `CosClockView.kt`、`LockscreenClockWidget.kt`、`CosClockUnlock.kt`（改用标准 AndroidX `SpringAnimation` + Prism 物理参数）、`CosClockPlacer.kt`，接入 `QuickstepLauncher` 与 `LauncherModelModule`。

## 目标 5：Prism Studio 实时调参页面

- [ ] 在 `StudioActivity.kt` / `StudioModel.kt` 新增“液态玻璃”与“连贯时钟动画”实时调参分区（开关、分区域控制、滑块、预设、恢复默认），通过 `PrismSystemBridge` 实时生效。

## 目标 6：重放补丁 + 分区编译 + 真机完整验收

- [ ] 同步全部重放补丁至 `patches/uwu/` 并通过 `git apply --check --reverse` 校验。
- [ ] 在独立后台进程统一编译：`librenderengine` / `surfaceflinger`、`SystemUI`、产品 Launcher APK、`AuroraPrismStudio`，核对退出码 0 与最终产物符号/DEX。
- [ ] 在 `cerro` 真机备份原文件后部署并逐项验收：
  1. 锁屏时钟纯字形液态玻璃（有模糊+折射+高光，无背板）与关闭恢复；
  2. QS 液态玻璃后方模糊 + 折射；
  3. Launcher 搜索栏、最近任务 Dock、Studio 胶囊统一 Kyant0 液态玻璃；
  4. 仿 ColorOS 锁屏上滑连贯形变 + 解锁飞入桌面时钟（开/关与防卡死）；
  5. Prism Studio 滑块实时热重载；
  6. logcat 零崩溃、回填截图与实测证据到特性文档。
