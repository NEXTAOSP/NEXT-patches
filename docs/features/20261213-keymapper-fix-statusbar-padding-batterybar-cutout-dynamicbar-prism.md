# KeyMapper 反馈卡住修复 + 状态栏边距/隐私占位 + Evolution X 顶部电量条 / 镜头环 / 动态栏（Prism 引擎深度集成）

- **日期**：2026-12-13
- **目标基线**：AuroraAOSP（上游 uwuAOSP 17.0.184，Android 17）
- **状态**：设计完成，进入实施与编译验证

---

## 1. 任务总览与范围

1. **修复 KeyMapper v2 物理按键视觉反馈卡住问题**
   - 根因定位在 `AuroraKeyFeedbackOverlay.kt` 与 `AuroraKeyMapper.java` 的事件状态机。
2. **状态栏左右上边距调节（crDroid 17.0）+ 隐私指示器占位调节**
   - 在 `PhoneStatusBarView` / `PhoneStatusBarViewController` 接入 `statusbar_extra_padding_start` / `statusbar_extra_padding_top` / `statusbar_extra_padding_end`（dp）。
   - 在 `StatusBarContentInsetsProviderImpl` 接入 `statusbar_privacy_dot_padding_dp`（`-1` 为系统默认 `ongoing_appops_dot_min_padding`，`0..32` dp 自定义隐私圆点预留占位，支持清零消除右侧空隙），实时失效缓存并刷新布局。
3. **完整移植 Evolution X（`cnb` / Android 17）顶部电量指示条（BatteryBar）**
   - 移植 `com.android.systemui.android.batterybar.*`（`BatteryBar`、`BatteryBarController`、`Prefs`），接入 `status_bar.xml` 与 `HomeStatusBarViewBinder.kt`。
   - 接入 Prism 引擎 `battery_bar.json` 通道，支持随 Prism 主题自动配色/粗细/样式/呼吸光效与高度自定义覆盖。
4. **完整移植 Evolution X（`cnb` / Android 17）镜头环（CutoutProgress）**
   - 移植 `com.android.systemui.cutoutprogress.*` 全部 13 个文件（下载进度环、常驻电量环、充电脉冲、音乐播放进度环、专辑取色、背景环、发光、完成闪光、计数徽章、X/Y/半径手动校准），通过 `CutoutProgressModule` 接入 `SystemUIModule`。
   - 接入 Prism 引擎 `cutout_ring.json` 通道，支持 Prism 主题配色、线宽、发光半径、不透明度与开关覆盖。
5. **完整移植 Evolution X（`cnb` / Android 17）动态栏（AxDynamicBar）**
   - 移植 `com.android.systemui.axdynamicbar.*` 全部 63 个文件与 `AxDynamicBarKeyguardChipSection.kt`，通过 `AxDynamicBarModule`、`SystemUICoreStartableModule`（`AxDynamicBarManager` + `AxDynamicBarChipsRefiner`）、`StatusBarRoot.kt`、`DefaultKeyguardBlueprint.kt` 完整接入。
   - 移除 Axion 专有依赖（`AxBlurSurfaceDefaults`/`axBlurBackground`/`AxComposeView`/`MediaViewController`/`WallpaperDepthUtils`/`ScrimUtils`），将毛玻璃/卡片样式直接接入 **Prism 引擎 Liquid Glass（`PrismLiquidGlass` / `PrismGlassConfig`）** 与 `dynamic_bar.json` 通道（新增 `CARD_STYLE_PRISM_GLASS = 3` 样式及 Prism 触感联动）。
6. **统一设置入口（`uwuSettingsExt`）与 Prism Studio 控制面板**
   - 在 `AuroraSettingsActivity` 新增「状态栏与灵动交互」分组，提供 4 个完整 Compose 设置页：
     - 状态栏边距与隐私占位（`StatusBarLayoutSettingsActivity`）
     - 顶部电量指示条（`BatteryBarSettingsActivity`）
     - 镜头环（`CutoutRingSettingsActivity`）
     - 动态栏（`DynamicBarSettingsActivity` + 歌词子设置）
   - 在 `prism-engine`（`SystemContracts.kt`）、`prism-studio`（`PrismSystemBridge.kt`、`StudioModel.kt`、`StudioActivity.kt`）新增 `batteryBar`、`cutoutRing`、`dynamicBar` 三个系统主题通道及 `SystemGlassSpec.dynamicBar` 液态玻璃开关。

---

## 2. 详细根因分析与设计

### 2.1 KeyMapper 按键反馈卡住根因与修复

**现有代码证据**：
- `AuroraKeyMapper.java` 在短按/双击/三击规则触发时，先于 `ACTION_UP` 发送 `"up"` 反馈（L336），随后再调用 `triggerRule()` 发送 `"trigger"` 反馈（L369/L375/L383/L438）。
- `AuroraKeyFeedbackOverlay.kt` 收到 `"trigger"` / `"repeat"` 时调用 `view.pulseTrigger(pos, config)`，将弹簧目标设为 `1.22f`，随后 `postDelayed(autoHideRunnable, AUTO_RELEASE_MS)`。
- **致命缺陷 1**：`autoHideRunnable` 指向 `detachIfIdle()`，只检查 `view.isIdle`（`progress <= 0.005f && !springAnim.isRunning`），**从未调用 `view.releaseOut(config)`**。当 `progress` 停在 `1.22f` 时，`isIdle` 恒为 `false`，导致 `detachIfIdle()` 无限自我重新调度，视觉凸起/液态玻璃永久卡在屏幕上。
- **致命缺陷 2**：`"down"` 阶段没有任何兜底超时释放（若息屏/跨键切换/广播丢失导致 `"up"` 未达，同样永久卡死）。
- **致命缺陷 3**：`showPreview()` 使用匿名 lambda `postDelayed`，连按预览时旧 lambda 无法取消，造成闪烁或误释放。

**修复方案**：
1. 在 `AuroraKeyFeedbackOverlay.kt` 中拆分两个明确的 `Runnable`：
   - `autoReleaseRunnable`：强制调用 `view.releaseOut(lastConfig)` 并随后调度 `autoHideRunnable`。
   - `autoHideRunnable`：若 `view.isIdle` 则 `detachImmediate()`；否则最多重试有限次数（或弹簧结束监听器 `addEndListener` 在目标为 `0f` 结束时直接置零并 `detachImmediate()`）。
2. 状态机维护 `isKeyHeld` 标志：
   - `"down"`：`isKeyHeld = true`，取消旧回调，`pressIn(1.0f)`，同时设置 `MAX_HOLD_SAFETY_MS = 3500L` 的兜底 `autoReleaseRunnable`（防止丢 `"up"` 永久卡死）。
   - `"trigger"` / `"repeat"`：`pulseTrigger(1.22f)`，若 `!isKeyHeld`（短按/双击/三击/测试规则在 `"up"` 后到达），立即调度 `TRIGGER_RELEASE_MS = 220L` 后的 `autoReleaseRunnable`；若 `isKeyHeld`（长按/连发），调度 `HOLD_PULSE_SETTLE_MS = 220L` 后回落到 `1.0f`（保持按住态）并刷新 `MAX_HOLD_SAFETY_MS` 兜底。
   - `"up"`：`isKeyHeld = false`，立即取消 `autoReleaseRunnable`，调用 `releaseOut(config)`，并在弹簧结束后或 `DETACH_DELAY_MS` 后自动 detach（强制收尾防卡死）。
   - `showPreview()` 使用具名 `previewReleaseRunnable`，可被重复点击安全取消。
3. 在 `AuroraKeyMapper.java` 中：
   - 切键取消 `cancelLongOnly()` / `cancelSingleKeyState()` 或收到 `event.isCanceled()` 时补发 `"up"` 反馈，避免状态残留。

### 2.2 状态栏左右上边距（crDroid）+ 隐私指示器占位

- **Settings Keys**（`Settings.System`）：
  - `statusbar_extra_padding_start`（int，dp，默认 `0`，范围 `-12..32`）
  - `statusbar_extra_padding_top`（int，dp，默认 `0`，范围 `-8..24`）
  - `statusbar_extra_padding_end`（int，dp，默认 `0`，范围 `-12..32`）
  - `statusbar_privacy_dot_padding_dp`（int，dp，默认 `-1` = 系统默认，范围 `-1..32`，`0` 表示取消隐私指示器占位留白）
- **SystemUI 实现**：
  - `PhoneStatusBarView.java`：新增 `setExtraStatusBarPaddingDp(int startDp, int topDp, int endDp)`，在 `updatePaddings()` 中将额外 dp 转为 px 并叠加到 `status_bar_contents`（含 `max(0, ...)` 防负溢出异常）与 `notification_lights_out`。
  - `PhoneStatusBarViewController.kt`：注入 `TunerService` 并监听上述 3 个 `system:` 键，实时下发至 `PhoneStatusBarView`。
  - `StatusBarContentInsetsProvider.kt`（`StatusBarContentInsetsProviderImpl`）：监听 `Settings.System.statusbar_privacy_dot_padding_dp`（通过 `ContentObserver` 注册于 `start()` 并在 `stop()` 注销）。当值 `>= 0` 时，用 `dpToPx(overrideDp)` 替代 `R.dimen.ongoing_appops_dot_min_padding`（若值为 `0` 则 `dotWidth` 也降为 `0` 以释放完整宽度，但隐私圆点本身出现时仍可在屏幕边缘正常渲染），并在变化时 `clearCachedInsets()` 立即触发布局刷新。

### 2.3 Evolution X 顶部电量指示条（BatteryBar）+ Prism 集成

- **上游来源**：`Evolution-X/frameworks_base` (`cnb`) `packages/SystemUI/src/com/android/systemui/android/batterybar/`（`BatteryBar.java`、`BatteryBarController.java`、`Prefs.java`）。
- **接入点**：
  - `packages/SystemUI/res/values/aurora_batterybar_attrs.xml`（`BatteryBarController` `viewLocation` attr）
  - `packages/SystemUI/res/layout/status_bar.xml`（顶部 `BatteryBarController`，`viewLocation="1"`）
  - `HomeStatusBarViewBinder.kt`（在可见性联动处同步 `batteryBar.adjustVisibility(vis)`）
  - `core/java/android/provider/Settings.java`：注册全部 `STATUSBAR_BATTERY_BAR*` 常量（另加 `STATUSBAR_BATTERY_BAR_USE_GRADIENT_COLOR`、`STATUSBAR_BATTERY_BAR_LOW_COLOR`、`STATUSBAR_BATTERY_BAR_HIGH_COLOR`、`STATUSBAR_BATTERY_BAR_ANIMATE_COLOR`、`STATUSBAR_BATTERY_BAR_PRISM_SYNC`）。
- **Prism 集成**：
  - `PrismSystemTheme.BatteryBar` 读取 `/data/system/prism/active/battery_bar.json`（`enabled`, `thicknessDp`, `style`, `blendColor`, `useGradient`, `color`, `chargingColor`, `lowColor`, `highColor`, `animate`, `glowAlpha`）。
  - 当开启 Prism 联动（`statusbar_battery_bar_prism_sync=1`，默认开启）且 Prism 快照存在 `battery_bar.json` 时，自动应用 Prism 主题的配色/渐变/粗细/发光，用户随时可关闭联动独立调节。

### 2.4 Evolution X 镜头环（CutoutProgress）+ Prism 集成

- **上游来源**：`Evolution-X/frameworks_base` (`cnb`) `packages/SystemUI/src/com/android/systemui/cutoutprogress/`（全部 13 个 Java 文件）。
- **接入点**：
  - `SystemUIModule.java` 引入 `CutoutProgressModule.class`。
  - `CutoutProgressSettings.java` 全部使用 `Settings.Secure` 字符串键（如 `cutout_progress_enabled`、`cutout_progress_ring_color`、`cutout_progress_music_enabled`、`cutout_progress_battery_indicator_enabled`、`cutout_progress_charging_ring_enabled` 等），无需额外框架 API 变更。
- **Prism 集成**：
  - `PrismSystemTheme.CutoutRing` 读取 `/data/system/prism/active/cutout_ring.json`（`enabled`, `colorMode`, `ringColor`, `bgRingColor`, `glowEnabled`, `glowRadiusDp`, `strokeWidthDp`, `opacity`, `musicRingEnabled`, `batteryRingEnabled`）。
  - 在 `CutoutProgressSettings.java` 新增 `cutout_progress_prism_sync`（默认 `1`），当 Prism 主题定义了 `cutout_ring.json` 时，颜色/线宽/发光/不透明度动态叠加 Prism 参数。

### 2.5 Evolution X 动态栏（AxDynamicBar）+ Prism 液态玻璃集成

- **上游来源**：`Evolution-X/frameworks_base` (`cnb`) `packages/SystemUI/src/com/android/systemui/axdynamicbar/`（63 个 Kotlin 文件）+ `AxDynamicBarKeyguardChipSection.kt`。
- **上游依赖替换与清理**：
  - `IslandContentTokens.kt`：将 `com.android.axion.blur.axBlurBackground` 替换为 Aurora 原生 `Modifier.islandBlur(...)`，在 Android 17 上结合 `PrismGlassConfig`（实时读取 Prism 液态玻璃的模糊半径、色调、饱和度、高光描边、光角）与 Compose/RenderEffect 渲染。
  - `IslandCardStyle.kt`：在原有 3 种卡片样式（`0=磨砂`, `1=通知栏色调`, `2=纯黑`）基础上新增 **`3=Prism 液态玻璃 (CARD_STYLE_PRISM_GLASS)`**，渲染 Prism 光学高光边框、折射渐变色调与模糊底板，并在 `PrismSystemTheme.dynamicBar()` 激活时自动适配。
  - `AxDynamicBarKeyguardChipSection.kt`：将 `AxComposeView` 替换为标准 `androidx.compose.ui.platform.ComposeView`；移除不存在的 `MediaViewController` / `WallpaperDepthUtils` / `ScrimUtils` 调用（改用标准 `StatusBarStateController`）；在 `KeyguardIndicationController.java` 补齐 `setSuppressIndication(boolean)`。
  - `NotificationIslandManager.kt`：将 `ScrimUtils` 替换为注入的 `StatusBarStateController`。
  - `Settings.java`：注册全部 `AX_DYNAMIC_BAR_*` 与 `SHADE_COLOR_STYLE` 常量。
  - 资源补齐：引入 `aurora_dynamicbar_strings.xml`（含中英文）、`aurora_dynamicbar_dimens.xml`、`aurora_dynamicbar_ids.xml`、`dynamic_island_earbud.xml`、`dynamic_island_earbuds_case.xml`。
- **接入点**：
  - `SystemUIModule.java` 引入 `AxDynamicBarModule.class`
  - `SystemUICoreStartableModule.kt` 绑定 `AxDynamicBarManager` 与 `AxDynamicBarChipsRefiner`
  - `StatusBarRoot.kt` 接入 `AxDynamicBarChip` 与 `AxDynamicBarIslandHost`
  - `DefaultKeyguardBlueprint.kt` 注入 `AxDynamicBarKeyguardChipSection`

### 2.6 Prism 引擎 & Studio 同步

同步更新 `vendor/auroraos/prism-engine/`、`source/external/aurora-prism-engine/`、`vendor/auroraos/prism-studio/`、`source/external/aurora-prism-studio/`：
- `SystemContracts.kt`：新增 `SystemBatteryBarSpec`、`SystemCutoutRingSpec`、`SystemDynamicBarSpec`，`SystemGlassSpec` 新增 `dynamicBar: Boolean = true` 与 `dynamicBarOverride: GlassSurfaceOverride? = null`。
- `PrismSystemBridge.kt`：发布/读取 `battery_bar.json`、`cutout_ring.json`、`dynamic_bar.json`。
- `StudioModel.kt` / `StudioActivity.kt`：在 Prism Studio 界面暴露上述三个模块与动态栏液态玻璃实时调节控件。

---

## 3. 验证计划

1. **增量编译验证**：
   - `m framework-minus-apex services SystemUI uwuSettingsExt AuroraPrismStudio`（独立后台构建，遵循主机内存与并发约束）。
2. **代码与产物核查**：
   - 核对退出码为 0、产物 APK/JAR 时间戳更新、关键类与资源打入 APK。
   - 检查无 `uwuAOSP`/`EvolutionX` 品牌泄漏到用户可见文案。
3. **真机验收**（待设备连接并刷入完整分区镜像后执行）：
   - KeyMapper 短按/长按/双击/三击/预览反复触发，验证反馈每次都能自然回弹消失、永不卡住。
   - 状态栏左右上边距 & 隐私指示器占位实时生效。
   - 顶部电量指示条、镜头环、动态栏（含锁屏胶囊、媒体/通知/充电/计时器展开卡片）及 Prism 主题/液态玻璃联动实机验收。
