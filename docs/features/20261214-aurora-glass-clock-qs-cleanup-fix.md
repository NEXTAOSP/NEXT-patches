# AuroraAOSP 液态玻璃、时钟动画、Prism QS 与设置清理完整修复设计文档

> 日期：2026-12-14  
> 涉及仓库：`frameworks/base`、`frameworks/native`、`packages/apps/Launcher3`、`packages/apps/uwuSettingsExt`、`packages/apps/Settings`、`vendor/auroraos`、`device/nubia/cerro`

---

## 一、Prism QS 主题引擎交互与亮度条 Bug 修复

### 根因
1. **空回调按钮无响应**（`QSFragmentCompose.kt:819-820, 983`）：
   - `PrismQuickQuickSettingsHost` 传入 `onExpandRequest = {}`、`onOpenSettings = {}`。
   - `PrismQuickSettingsHost` 传入 `onCollapseRequest = {}`。
2. **ColorOS 竖向亮度/音量条拖拽只反应一下就被打断**（`PrismQsThemeEngine.kt:1407-1430, 1492-1520` + `QSFragmentCompose.kt:910, 1446-1456`）：
   - 竖向滑块位于 `Column(Modifier.verticalScroll(scrollState))` 与 `FrameLayoutTouchPassthrough` 内；上滑超过 `touchSlop` 且 `!canScrollQs.forward()` 时 `FrameLayoutTouchPassthrough.onInterceptTouchEvent` 抢走事件收起 QS，向 Compose 派发 `ACTION_CANCEL`，导致 `onDragStart` 触发一次后立即取消。
   - 外层 `verticalScroll` 也会竞争竖向拖拽。
3. **Prism 亮度条触发 `showingMirror` 却未 `drawInOverlay()` 且不支持点击跳值**（`PrismQsThemeEngine.kt:825-848, 1407-1430`）：
   - `onDragStart` 调用 `viewModel.setIsDragging(true)` 导致整个 QS 面板淡出且挂载 `gesturesDisabled()`，但滑块自身没有 `Modifier.drawInOverlay()`，导致滑块跟着淡出。

### 修复方案
1. 在 `QSFragmentCompose.kt` 中把 `onExpandRequest` / `onCollapseRequest` 接到 `viewModel.collapseExpandAccessibilityAction?.run()`，把 `onOpenSettings` 接到 `viewModel.footerActionsViewModel.settings` 的 `onClick(Expandable.fromView(hostView))`。
2. 在 `PrismQsThemeEngine.kt` 的 `MetroBrightnessBar`、`ColorOSVerticalBrightnessSlider`、`ColorOSVerticalVolumeSlider` 中：
   - 触摸 `ACTION_DOWN` 时通过 `pointerInteropFilter` 调用 `hostView.parent?.requestDisallowInterceptTouchEvent(true)`（抬起/取消时恢复 `false`），防止 `FrameLayoutTouchPassthrough` 和外层 `verticalScroll` 抢走触摸。
   - 改用 `awaitEachGesture` 同时支持**单点直接跳值**与**连续拖拽**（消费 `PointerEventPass.Initial`/`Main` 事件，避免被外层滚动容器拦截）。
   - 为 `MetroBrightnessBar` 和 `ColorOSVerticalBrightnessSlider` 加上 `.then(if (viewModel.showMirror) Modifier.drawInOverlay() else Modifier)`（或在 ColorOS 内嵌滑块场景保持可见），确保拖拽时不自我淡出。

---

## 二、清理 AuroraAOSP 专属功能弃用设置项与旧版按键映射

### 清理范围
1. **删除旧版按键映射 v1（`org.auroraaosp.keymapper`）**：
   - 删除整个目录 `source/vendor/auroraos/keymapper/`（共 13 个文件，含 `Android.bp`、`keymapper.mk`、`MainActivity.java`、`FeedbackService.java`、`AlertSliderTileService.java` 等）。
   - 从 `source/device/nubia/cerro/aurora_cerro.mk` 移除 `$(call inherit-product, vendor/auroraos/keymapper/keymapper.mk)`。
   - **保留新版按键映射 v2**：`AuroraKeyMapper.java`、`AuroraKeyFeedback*`、`Settings` 中的 `AuroraKeyMapperSettings` 等全部保留不动。
2. **删除已弃用/死代码/重复设置项**：
   - 删除 `Settings` 显示设置中已失效的 `aurora_qs_glass`（`display_settings.xml`、`AuroraTogglePreferenceController.java`、`aurora_strings.xml` 中英文）及死代码 `AuroraShadeGlass.kt`。
   - 删除 `uwuSettingsExt` 中遗留的 `.orig-20261204` 备份文件（`InterfaceSettingsActivity.kt.orig-20261204`、`LockscreenWeatherSettingsActivity.kt.orig-20261204`）。
   - 清理 `AuroraSettingsActivity.kt` 中重复/过时入口：将「锁屏时钟样式」指向完整的 `LockscreenClockPreviewActivity`（不再指向简陋的 `PrismClockPickerActivity`），确保「锁屏编辑」能正常进入 `LockscreenEditorActivity`。
   - 清理 `InterfaceSettingsActivity.kt` 中与 `AuroraSettingsActivity.kt` 重复的音量面板/电源菜单入口。
   - 清理 `KeyAttestationSettingsActivity.kt` 中与 `AuroraSpoofHubActivity.kt` 重复的隐藏开发者模式/HideAppList 区块，以及 `SettingsExtActivity.kt` 无用 import。

---

## 三、液态玻璃全链路修复（触发、QS 动态裁切、通知尖刺、时钟与开关）

### 1. 触发逻辑 Bug（通知要动一下、音量要滑一下、搜索框/抽屉不显示）
- **核心根因 A（`BackgroundBlurDrawable.java:131-147, 229-251`）**：
  - `BackgroundBlurDrawable.updatePath()` 在 `getAlpha() == 0 || !isVisible()` 时把 `mRectPath` 置空；但 `setAlpha()` 和 `setVisible()` 均**没有**调用 `updatePath()`！
  - `PrismQsElementGlass.kt` 与 `PrismNotificationGlass` 初始化为 `alpha=0, visible=false`，首次绘制时按 `setCornerRadius -> setBounds -> setAlpha -> setVisible -> draw` 的顺序调用，导致 `mRectPath` 仍为空，`draw()` 第一行 `if (mRectPath.isEmpty()) return;` 直接跳过 `drawRenderNode`，直到下次滚动/滑动重新触发 `setBounds` 才显示；而不可滑动的搜索框则永远不显示。
  - 次要原因：在 `draw` 内从隐藏变为可见时，当帧 `Aggregator.OnPreDrawListener` 已执行完毕，需要 `postInvalidateOnAnimation()` 触发下一帧让 `Aggregator` 上报新 `blurRegion`。
- **核心根因 B（Launcher3 应用抽屉搜索框 `AppsSearchContainerLayout`）**：
  - `SearchBarUI.kt:45` 传 `crossWindow = false` 走 `View.setBackdropRenderEffect`，只能采样 Launcher 自身扁平画布而采不到壁纸。
- **修复方案**：
  - 修复 `BackgroundBlurDrawable.java`：`setVisible()` 与 `setAlpha()` 状态变化时调用 `updatePath()`；同时修复 `updatePath()` 中 `mTmpRadii` 写反 BL/BR 的顺序（应为 `TL, TR, BR, BL`）。
  - 在 `PrismQsElementGlass.kt`（`prismSurfaceGlass` 与 `PrismNotificationGlass.drawCardOverlay`）中先设 `alpha` 和 `setVisible(true, false)` 再设 `setCornerRadius` 和 `setBounds`，首次从隐藏→可见时调用 `hostView.postInvalidateOnAnimation()`。
  - 在 `Launcher3` `PrismKyantGlass.kt` 中同样先设 `alpha = 255` / `setVisible(true, false)` 再设圆角和 bounds，并在 `SearchBarUI.kt` 中让 `AppsSearchContainerLayout` 也使用 `crossWindow = true`（Region Glass）。
  - 在 `frameworks/base/data/etc/com.android.launcher3.xml` 中显式补充 `android.permission.READ_FRAME_BUFFER`。

### 2. 通知液态玻璃圆角尖刺 Bug
- **根因**：
  1. `gradSdRoundedRect` 中 `step(cornerCoord.y, cornerCoord.x)` 在 45° 对角线发生 90° 梯度跳变，小圆角（如分组通知 4dp）下 `gradRadius < refractionHeight` 时在角内拉出尖刺。
  2. `SkiaRenderEngine.cpp:1236` 只把 `region.cornerRadiusTLX` 传给 shader（`u[4]`），但分组通知上下圆角不对称（如上 24dp、下 4dp），导致 4dp 角按 24dp 计算 SDF 产生高亮尖刺。
  3. `NotificationBackgroundView.onDraw` 传给 `PrismNotificationGlass.drawCardOverlay` 的 `bounds` 未按 `clipTop`/`clipBottomAmount` 裁剪。
- **修复方案**：
  1. 将 `PrismQsElementGlass.kt`（`PRISM_REGION_GLASS_SHADER`、`KYANT_HIGHLIGHT_BORDER_SHADER`）和 `PrismKyantGlass.kt` 的 `gradSdRoundedRect` 中 `step()` 改为基于 `smoothstep` 的平滑过渡，避免 45° 跳变。
  2. `SkiaRenderEngine.cpp` 把 4 个角半径 `(TL, TR, BR, BL)` 写入 160B v2 uniform buffer 的保留位 `u[36..39]`，`PRISM_REGION_GLASS_SHADER` 按象限选择对应角半径计算 SDF 与梯度（兼容旧 0 值回退到 `u[4]`）。
  3. `NotificationBackgroundView.java` 按 `clipTop` 与 `actualHeight - clipBottomAmount` 裁剪传入 `PrismNotificationGlass.drawCardOverlay` 的 bounds 和对应角半径。

### 3. QS 液态玻璃动态裁切与底部瓷砖未隐藏 Bug
- **根因**：
  1. `QSFragmentCompose.kt` 未提供 `LocalSystemUiGlassOccluder`，无法感知通知面板背景动态位置。
  2. 通知面板背景的真实动态位置与显隐由 `QuickSettingsControllerImpl.applyClippingImmediately()` → `mQs.setFancyClipping(leftInset, clipTop, rightInset, clipBottom, radius, visible, fullWidth)` 驱动（面板背景隐藏或分栏时 `visible = false` 或 `clipBottom <= clipTop`）。`FrameLayoutTouchPassthrough.dispatchDraw` 的 `canvas.clipOutPath` 只能裁 Compose 像素，裁不到 `BackgroundBlurDrawable` 的 `RenderNode` 窗口坐标。
  3. `CollapsableQuickSettingsSTL` 的 `QuickSettings` 和 `QuickQuickSettings` 均设置了 `alwaysCompose = true`，未按当前场景分别门控 `LocalSystemUiGlassVisible`，导致折叠状态下底部展开态 QS 瓷砖的 `BackgroundBlurDrawable` 既没被隐藏也没被裁切。
- **修复方案**：
  1. 将 `FrameLayoutTouchPassthrough.clipData` 与 `qsVisible` 同步到 `QSFragmentCompose` 的 Compose `mutableStateOf` 状态。
  2. 在 `QSFragmentCompose.Content()` 中提供动态 `LocalSystemUiGlassOccluder`：根据 `clipData`（`clipEnabled` + `clipParams`）及 `containerView` 在窗口中的实时位置计算遮挡矩形；当通知面板背景隐藏（`!clipEnabled || clipParams.bottom <= clipParams.top`）时返回 `null`。
  3. 在 `CollapsableQuickSettingsSTL` 中分别为 `QuickQuickSettings` 和 `QuickSettings` 场景提供精确门控的 `LocalSystemUiGlassVisible`（折叠态只允许 QQS 场景显示玻璃，展开态隐藏 QQS 场景玻璃，并联动 `qsVisible`），彻底消除底部瓷砖液态玻璃透出。

### 4. 时钟液态玻璃与多入口开关同步
- **根因**：
  1. `ClockEventController.kt:162` 在 view 尚未 attach 时调用 `PrismGlassSupport.attachToClock`，`PrismClockGlyphGlass.renderView` 因 `!isAttachedToWindow` 直接返回；attach 后未重挂。
  2. `PrismGlassStartable.kt` 未注册 `ContentObserver` 监听 `lock_screen_clock_liquid_glass` 与 `prism_glass_json`。
  3. `LockscreenClockPreviewActivity` 仅写 `lock_screen_clock_liquid_glass` 未同步 `prism_glass_json.lock` 也未广播。
- **修复方案**：
  1. 在 `ClockEventController.kt` 的 `onViewAttachedToWindow` 中重调 `PrismGlassSupport.attachToClock`，并在 `PrismClockGlyphGlass.renderView` 对未 attach 的 view 挂一次性 `OnAttachStateChangeListener`。
  2. 在 `PrismGlassStartable.kt` 注册 `Settings.Secure` 的 `ContentObserver` 监听 `lock_screen_clock_liquid_glass` 与 `prism_glass_json`，变化时自动 reload 并 `refreshClockGlass()`。
  3. 在 `LockscreenClockPreviewActivity` 与 `LockscreenEditorActivity` 中统一时钟液态玻璃开关逻辑：读写同时同步 `lock_screen_clock_liquid_glass` 与 `prism_glass_json.lock`（通过 `org.auroraaosp.action.SET_PRISM_GLASS` + `SET_CLOCK_GLASS` + `THEME_CHANGED`），与 PrismStudio 双向一致。

---

## 四、时钟隐藏层级重做与状态栏双向飞行动画

### 已知限制（按用户要求记录，暂不修复）
- **AOSP 原生时钟暂不支持锁屏↔桌面/状态栏连贯飞行动画**：AOSP 原生时钟插件视图结构异构且由独立 ClockProvider 托管，当前暂不适配，仅保留在文档记录中。

### 1. 重做桌面时钟隐藏与层级逻辑
- **根因**：
  1. `PrismLauncherClockGlass.isActiveOwner()` 未检查 `layerShown`，`hideOnly()` 未清 `activeInstance`/`layerShown`，导致 `SurfaceControl` 隐藏后 `onDraw` 仍跳过 Canvas 绘制（到桌面直接消失）；长按/开抽屉时 `shouldShowHomeClockGlass()` 变 `false` 才回退 Canvas 显示。
  2. `shouldShowHomeClockGlass()` 仅检查 `launcher.isInState(NORMAL)`，但滑开抽屉全过程中 `mState` 仍是 `NORMAL`；未检查 `isInStableState(NORMAL)` 与 `allAppsController.progress >= 0.995f`，导致 `layerZ = 1` 的时钟 `SurfaceControl` 盖在应用抽屉上面。
  3. `CosClockView` / `LockscreenClockWidget` 在 `takeOver == true` 时绕过了 `shouldShowHomeClockGlass()` 检查，且 `CosClockUnlock.prepare()` 重复调用时未恢复前一次 flight 隐藏的时钟状态。
- **修复方案**：
  1. `PrismLauncherClockGlass.kt` 引入 `layerShown` 状态，`isActiveOwner()` 严格校验 `activeInstance === this && layerShown && glyphLayer?.isValid == true`；`hideOnly()` 和 `release()` 清理 `layerShown = false` 并释放 `activeInstance`。
  2. 强化 `shouldShowHomeClockGlass(view)`：要求 `isAttachedToWindow && isShown`、`stateManager.isInStableState(NORMAL)`、`allAppsController.progress >= 0.995f`、`AbstractFloatingView.getTopOpenView(launcher) == null`、`dragController?.isDragging != true`、`workspace?.isPageInTransition != true`。
  3. `CosClockView` 与 `LockscreenClockWidget` 移除 `takeOver` 绕过逻辑，修复 `CosClockView` 使用独立不透明白 `maskPaint` 和 surface 坐标系 `clipRect`，`LockscreenClockWidget` 使用 `glassActive && glass.isActiveOwner()`。
  4. `CosClockUnlock.kt` 为 `Flight` 增加 `restoreHost()`，在 `remove()` / 重复 `prepare()` 时必定恢复被隐藏的桌面时钟。

### 2. 补齐非时钟页（其他桌面页 / 应用内）锁屏↔状态栏时钟位置双向飞行动画
- **根因**：
  1. `CosClockUnlock.landingClock()` 硬编码了 `0` 页，导致在桌面第 2+ 页时仍错误命中第 0 页的屏幕外时钟，不走 `StatusBarFlight`。
  2. `QuickstepLauncher.onPause()` 和切页未清除/刷新 `CLOCK_SNAPSHOT` 与 `SmartspaceState`，导致进入应用或切页后仍残留过期桌面时钟坐标。
  3. SystemUI 未追踪状态栏左上角时钟（`R.id.clock`）实时屏幕坐标，且在**锁屏→解锁进应用**和**应用/非时钟页→锁屏**两个方向均缺少状态栏时钟位置双向飞行动画。
- **修复方案**：
  1. `CosClockUnlock.kt`：`landingClock()` 移除硬编码 `0`，仅检查当前活跃页且处于 `NORMAL` 态；`QuickstepLauncher.java` 在 `onPause()` 清理时钟快照、在切页完成时刷新 `dispatchClockState()`；`StatusBarFlight` 同时支持 `FluidDigits` 和自定义时钟位图。
  2. `PrismClockReturnFlight.kt` + `PhoneStatusBarViewController.kt`：注册状态栏 `R.id.clock` 视图弱引用并缓存其屏幕坐标（带状态栏高度/挖孔兜底计算），提供 `getStatusBarClockRect(context)` 与 `consumeReturnOrigin(context, isLauncherHomeClockVisible)`。
  3. **锁定方向（状态栏 → 锁屏）**：`CosFluidClock.kt` 与 `PrismClockReturnFlight.kt`（服务自定义 `ClockStyle`）在非时钟页锁屏时，以 `getStatusBarClockRect()` 为起点平滑放大飞入锁屏时钟位置（`scale` 下限放宽至 `0.08f`，前 20% 平滑淡入并从实色过渡到液态玻璃）。
  4. **解锁方向（锁屏 → 状态栏）**：
     - 滑动解锁时（`CosFluidClock.kt`），当 `landing() == null` 时目标姿态改为状态栏左上角 `statusBarPose()`（不再落在屏幕中部 `0.57f`）。
     - 在 `KeyguardUnlockAnimationController.kt` 解锁进入应用（`!isLauncherUnderneath()`）时，捕获当前锁屏时钟坐标与画面，调用 `PrismClockReturnFlight.startUnlockToStatusBarFlight(...)` 启动瞬态非触摸 SystemUI 浮层动画，将锁屏时钟平滑缩小飞入左上角状态栏时钟位置并淡出融合。

