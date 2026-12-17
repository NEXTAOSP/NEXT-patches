# 严格按原版 PenguinOS 重做锁屏/桌面时钟判定与连贯解锁动画

## 1. 背景与目标

此前在时钟链路上叠加了液态玻璃（Hyper-Light / Region Glass）、状态栏双向飞行（`StatusBarFlight` / `PrismClockReturnFlight`）与密码页二段飞行（`StatusBarToHomeFlight`），导致：
- 时钟液态玻璃自移除 Kyant0 管线后未稳定生效，且在 `CosFluidClockFace`、`ClockStyle`、`CosClockView`、`LockscreenClockWidget` 中引入了复杂的隐藏/接管与遮罩状态；
- 解锁、锁屏、切页、长按与抽屉等场景出现时钟消失、缩小、重影与 Z-order 异常。

按用户明确指示，本次**剥离时钟链路上的全部液态玻璃与回状态栏飞行代码**，严格对齐上游原版 PenguinOS（`reference/upstreams/penguin`）的判定逻辑、渲染逻辑、跨进程交接协议与弹簧飞行动画，确保稳定、干净、零回归；液态玻璃与状态栏飞行留待后续单独规划。

## 2. 上游对照与改造清单

### 2.1 SystemUI（`source/frameworks/base/packages/SystemUI`）
1. **`src/com/android/systemui/keyguard/ui/composable/clock/CosFluidClock.kt`**
   - 完整还原为 `reference/upstreams/penguin/systemui/src/com/android/systemui/keyguard/ui/composable/clock/CosFluidClock.kt`（367 行原版实现）。
   - 仅保留 AuroraAOSP 必要的两处适配：
     - 接口包名 `com.android.systemui.prism.LockscreenClockFace`；
     - 开关来源接入 `PrismFluidClockConfig.params().enabled`（默认开启，替代 PenguinOS 的 `CosFeatures.isOn(context, CosFeature.Clock)`）。
   - 移除全部 `PrismGlassSupport` 液态玻璃渲染与 `PrismClockReturnFlight` 状态栏飞回/快照发布逻辑。
2. **`src/com/android/systemui/keyguard/ui/preview/HomeClockRenderer.kt`**
   - 还原为 `reference/upstreams/penguin/frameworks-base/packages/SystemUI/src/com/android/systemui/keyguard/ui/preview/HomeClockRenderer.kt`（331 行原版实现）。
3. **`src/com/android/systemui/keyguard/ui/view/InWindowLauncherUnlockAnimationManager.kt`**
   - 还原 `prepareLauncher()`、`handoff()`、`handOff()`、`restoreClock()` 为 `reference/upstreams/penguin` 原版逻辑：
     - 仅当 `handoff()` 实际拿到可见锁屏时钟矩形时才传 `true, handoff.bounds, handoff.fontHeight`；
     - 移除 `FONT_HEIGHT_FROM_STATUS_BAR`（`-2`）、`PrismClockReturnFlight` 广播与 `PrismGlassSupport.isHiddenByGlass` 判断。
4. **`src/com/android/systemui/keyguard/KeyguardUnlockAnimationController.kt`**
   - 移除非桌面解锁分支中的 `CosFluidClockFace.consumeLatestSnapshot()` + `PrismClockReturnFlight.startUnlockToStatusBarFlight(...)` 调用，恢复原版分支逻辑。
5. **`src/com/android/systemui/clocks/ClockStyle.kt`**
   - 移除 `PrismGlassSupport.attachToClock` / `detach` / `isHiddenByGlass` 与 `PrismClockReturnFlight.start` / `cancel` 调用，恢复 94 款自定义时钟原生渲染与交接。
6. **`src/com/android/systemui/prism/PrismClockReturnFlight.kt`**
   - 移除对已删静态方法 `CosFluidClockFace.consumeLatestStretch()` 的引用（保留文件本身以兼容 `PrismGlassStartable` / `PhoneStatusBarViewController` 编译，不再被时钟路径触发）。

### 2.2 Launcher3（`source/packages/apps/Launcher3`）
1. **`src/com/android/launcher3/cos/CosClockView.kt`**
   - 还原为 `reference/upstreams/penguin/launcher3/src/com/android/launcher3/cos/CosClockView.kt`（182 行原版实现），仅保留 `CosClock.isEnabled(context)` / `invalidateConfig()` 读取 Aurora 配置（默认开启）。
   - 移除全部 `PrismLauncherClockGlass` 液态玻璃渲染与 `onPreDraw` 快照发布。
2. **`src/com/android/launcher3/cos/LockscreenClockWidget.kt`**
   - 还原为 `reference/upstreams/penguin/launcher3/src/com/android/launcher3/cos/LockscreenClockWidget.kt`（201 行原版实现），移除全部 `PrismLauncherClockGlass` 逻辑。
3. **`quickstep/src/com/android/quickstep/cos/CosClockUnlock.kt`**
   - 还原为 `reference/upstreams/penguin/launcher3/quickstep/src/com/android/quickstep/cos/CosClockUnlock.kt`（329 行原版实现）：仅保留原版 `FluidFlight` 与 `BitmapFlight`，彻底移除 `StatusBarFlight`、`StatusBarToHomeFlight`、Blur-Bridge 及 `PrismLauncherClockGlass`。
4. **`quickstep/src/com/android/quickstep/cos/CosClockPlacer.kt`**
   - 还原为 `reference/upstreams/penguin/launcher3/quickstep/src/com/android/quickstep/cos/CosClockPlacer.kt`（158 行原版逻辑），仅保留 `org.prismengine.action.THEME_CHANGED` 热重载监听以匹配 `CosClock.isEnabled(launcher)`。
5. **`quickstep/src/com/android/launcher3/uioverrides/QuickstepLauncher.java`**
   - 移除 `onPause` 中对已删 `clearClockState()` 的调用，保持与原版 PenguinOS `QuickstepLauncher.java` 一致（仅在 `onResume` / `onPageEndTransition` 调用 `dispatchClockState()`）。

## 3. 验证计划
- 增量编译 `SystemUI` 与 `Launcher3QuickStep`，确认退出码 `0`、无编译错误。
- 后续按用户需要编译完整 OTA 或刷入验证。
