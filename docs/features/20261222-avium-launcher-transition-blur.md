# 桌面过渡全层级背景模糊（AviumUI 方案重做）

Date: 2026-12-22
Target: `source-voltageos/packages/apps/Launcher3`
Upstream Reference: `AviumUI/android_packages_apps_Launcher3` (`8ab7c1e7`)
Status: 源码移植完成，待编译与真机验收

---

## 1. 改造动机
VoltageOS 原生携带的 `addScrimLayer` 启动模糊方案存在三个明显问题：
1. **压黑过重**：`addScrimLayer()` 在暗色模式下叠加了 `MAX_SCRIM_ALPHA_DARK = 0.8f` 的纯黑遮罩，模糊层次被黑色遮罩压死。
2. **双重全屏模糊开销**：`getBackgroundAnimator()` 未暂停 `DepthController` 的窗口模糊，动画期间可能产生双重全屏 Kawase 模糊计算。
3. **缺少节流与 Cancel 清理**：模糊半径随进度每帧线性更新，且未在 `onAnimationCancel` / `onActivityDestroyed` 统一归零半径、隐藏、移除并释放 `SurfaceControl`。

本次完全弃用 VoltageOS 的 `addScrimLayer` 黑遮罩方案，按 AviumUI 官方实现重做启动与退出过渡背景模糊，并通过桌面设置开关控制。

---

## 2. 设计与改动范围

### 2.1 开关与文案（无第三方属性泄漏）
- 复用并改造桌面设置「杂项」页中的既有开关 `pref_blur_background_at_app_launch`（`LauncherPrefs.BLUR_BACKGROUND_AT_APP_LAUNCH` / `Utilities.blurBackgroundAtAppLaunch(context)`，默认 `true`，不引入 `persist.avium.*` 系统属性，避免 SELinux 与第三方 ROM 标识泄漏）。
- 补齐英文与简体中文文案：
  - EN (`res/values/voltage_strings.xml`)：`Launcher transition blur` / `Enable full-layer background blur effect for launcher transitions such as app launch and exit`
  - ZH-CN (`res/values-zh-rCN/voltage_strings.xml`)：`桌面过渡模糊` / `为应用启动和退出等桌面过渡启用全层级背景模糊效果`

### 2.2 应用/小部件启动动画（`QuickstepTransitionManager.java`）
- **彻底移除 VoltageOS `addScrimLayer` 黑遮罩链路**：移除 `MAX_SCRIM_ALPHA_DARK` / `MAX_SCRIM_ALPHA_LIGHT`、`mMaxBlurRadius`、`mIsAppLaunchBlurEnabled`、`addScrimLayer()`、`getScrimAlpha()`、`resetScrim()` 及 `getOpeningWindowAnimators` / `getOpeningWindowAnimatorsForWidget` 中的 `scrimLayer`、`mBlurRadius`、`mBlurScrimAlpha` 更新。
- **按 AviumUI 完整接入 `getBackgroundBlurAnimator()` 与 `cleanupAppLaunchBlurLayer()`**：
  - 在 `getOpeningWindowAnimators` 与 `getOpeningWindowAnimatorsForWidget` 中：
    - 开关开启时播放 `getBackgroundBlurAnimator()`；
    - 开关关闭时回退 `getBackgroundAnimator()`（不触发全层级启动模糊）。
  - `getBackgroundBlurAnimator()`：
    - 仅在 `launcherState != OVERVIEW && BlurUtils.supportsBlursOnWindows()` 时创建单层纯透明 `EffectLayer`（`"Blur Layer"`，`setAlpha(1f)`，无黑色遮罩）。
    - 立即调用 `mLauncher.getDepthController().pauseBlursOnWindows(true)` 与 `setEarlyWakeup(true)`，避免与 `DepthController` 双重模糊。
    - 最大模糊半径 `maxBlurRadiusPx = 45`，使用 `mOpeningInterpolator`，跳过 `ALL_APPS` 状态，且对 `Math.abs(targetBlur - prev) < 2` 做节流。
    - 在 `onAnimationEnd`、`onAnimationCancel` 以及 `onActivityDestroyed()` 中统一执行 `cleanupAppLaunchBlurLayer()`（`setBackgroundBlurRadius(0)` → `hide` → `remove` → `release` → 恢复 `setEarlyWakeup(false)` 与 `pauseBlursOnWindows(false)`）。

### 2.3 退出回桌面动画（`ScalingWorkspaceRevealAnim.kt`）
- 新增 `lastAppliedBlurRadius: Int = -1`。
- `addBlurLayer()` 直接受 `Utilities.blurBackgroundAtAppLaunch(launcher.applicationContext)` 控制（不再受 `Flags.blurredHomeAnimation()` 限制），并在创建模糊层时开启 `(launcher as? QuickstepLauncher)?.depthController?.setEarlyWakeup(true)`。
- `removeBlurLayer()` 同步关闭 `setEarlyWakeup(false)` 并重置 `lastAppliedBlurRadius = -1`。
- `applyBlur()` 接入与 AviumUI 一致的 `coerceAtLeast(0)` 及 `< 2px` 节流逻辑。

---

## 3. 验证计划
- 核对 `Launcher3` `git diff` 无未清理的 `scrimLayer` / `appLaunchBlur` 残留与语法错误。
- 编译 `Launcher3QuickStep` / `NexusLauncherRelease`（以产品配置目标为准）并真机验证：
  1. 开关开启：启动应用、启动桌面小部件、手势返回桌面均呈现无压黑的通透背景模糊，无闪烁或残留模糊层。
  2. 开关关闭：不出现过渡模糊，恢复默认桌面动画。
  3. 动画中途打断（快速连续打开/返回）：`cleanupAppLaunchBlurLayer()` 正常清理，不出现卡糊或 `earlyWakeup` 泄漏。
