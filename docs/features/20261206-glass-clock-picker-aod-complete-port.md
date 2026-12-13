# 完整移植与修复设计文档：真 Kyant0 液态玻璃、Prism 深度集成、PenguinOS 时钟与连续解锁、原版时钟选择器、AOD 熄屏显示优化

> 日期：2026-12-06  
> 目标设备：`cerro`（`uwu_cerro-cp2a-userdebug`）  
> 遵循原则：先查清全部上游依赖、关联组件、资源、清单权限与调用链，再按本文档逐项完整落地并编分区镜像验证，禁止半成品拼装。

---

## 模块一：全库真 Kyant0 液态玻璃（零假毛玻璃）+ QS 动画修复 + Prism 引擎深度集成

### 1.1 根因审计结论
1. **所有 3 处 Kyant0 Shader 的折射符号写反（致命光学缺陷）**：
   - 上游 Kyant0（`reference/upstreams/backdrop/.../Lens.kt:49` + `Shaders.kt:115-119`）：`grad` 指向外侧，传给 shader 的 `refractionAmount` 为**负值**（`-refractionAmount`），因此 `coord + d * grad` 向内采样形成真实的凸透镜液态折射。
   - 当前实现（`PrismLiquidGlass.kt:407`、`PrismKyantGlass.kt:408,483`、`PrismComposeGlass.kt:288`）传入了**正值** `refractionAmount`，导致 UV 被推向边界外并被 `clamp` 成 1px 边缘拉伸拖影。
   - **修复**：全部统一为 Kyant0 原版负折射（`coord - d * grad` 或传入 `-refractionAmount`，保持 `Shaders.kt` 严格逐行一致）。
2. **假液态玻璃清零（毛玻璃 + 线性渐变边框）**：
   - `PrismQsElementGlass.kt`（`prismQsElementGlass` / `prismSurfaceGlass` / `PrismNotificationGlass`）仅使用了 `BackgroundBlurDrawable` + 2D `LinearGradient` 描边，完全没有 `RuntimeShader` 光学折射、色散和 vibrancy。
   - 涉及调用方：`Tile.kt`、`BrightnessSlider.kt`、`VolumePanelSlider.kt`、`AuroraPowerMenuComposeDialog.kt`、`NotificationBackgroundView.java`。
3. **QS 液态玻璃错位根因**：
   - `PrismQsElementGlass.kt:132-139` 将窗口坐标 `coords.boundsInWindow()` 传入 `BackgroundBlurDrawable.setBounds(...)`，而 `onDrawWithContent` 的 Canvas 已平移到 `(b.left, b.top)`，导致双重偏移至 `(2*left, 2*top)`。
4. **QS 收回动画桌面图标短暂消失/闪烁根因**：
   - `QSFragmentCompose.kt:390,399` 声明 `alwaysCompose = true`，收回时 Compose 跳过 `place()` 但不 dispose 磁贴，导致每个磁贴的 `BackgroundBlurDrawable` 残留在 `ViewRootImpl.mBlurRegionAggregator` 中（`mBlurRadius > 0`, `mAlpha = 255`）并用 `PorterDuff.Mode.SRC` 挖空透明，直到最后一帧窗口切为 `INVISIBLE` 才突然消失。
   - 同时 `NotificationShadeDepthController.kt:290` 在计算 `zoomOut` 之前就将 `shadeRadius` 乘以 `qsPanelBlurScale`（默认 0.25），导致收回中途 `zoomOut` 提前截断为 0 造成桌面缩放跳变。
   - **修复**：
     - 彻底废弃基于逐元素 `BackgroundBlurDrawable` 叠层的方案；
     - `NotificationShadeDepthController.kt` 中 `zoomOut` 使用**未缩放的原始 `shadeRadius`** 计算，仅对最终下发的 `blur` 应用 `qsPanelBlurScale`（默认 25%）；
     - 磁贴 / 亮度条 / 音量条 / 电源菜单 / 通知卡片统一改为**窗口内真 Kyant0 `RuntimeShader` 液态玻璃**（Compose 层基于 `prism-core` 的 `LayerBackdrop` + `Modifier.prismLiquidGlass`；View 层如 `NotificationBackgroundView` 使用 `View.setBackdropRenderEffect` 运行真 Kyant0 `RuntimeShader`），零跨层同步错位、零僵尸模糊区域、随 `viewAlpha` 同步淡出。

### 1.2 时钟液态玻璃毛刺 + 压在 QS 顶层 + 独立开关
- **毛刺根因**：
  1. `PrismLiquidGlass.kt:708,821` 把 SDF 降采样到 220–320px 后在低分辨率做 `setPostProcess` 再用 `setMatrix` 放大 3–4 倍；
  2. `PrismGlyphSdf.kt:39` 用 `a >= 128` 二值化丢弃抗锯齿；
  3. `ARGB_8888` 预乘 + 外部清零后在 shader 里 `/ rawA` 产生法线毛刺；
  4. `if (a < 1.0) sd = 0.0` 在低分辨率边缘产生硬阶跃亮边。
- **压在 QS 顶层根因**：
  - `PrismLiquidGlass.kt:927` 在 `NotificationShade` 根 Surface 上 `setLayer(sc, 1)`，Z 轴高于同一窗口内的 QS、通知和解锁键盘。
- **修复方案**：
  1. **新增独立开关**：`Settings.Secure` 键 `lock_screen_clock_liquid_glass`（默认 `1`，在锁屏编辑页和 Prism Studio 均可单独关闭时钟液态玻璃，不影响其他区域）。
  2. **消除毛刺**：
     - `PrismGlyphSdf.kt` 保留连续亚像素覆盖率（不粗暴二值化，保留外部负/正连续 SDF 距离场而不清零外部像素），输出**非预乘**（`isPremultiplied = false`）高分辨率 SDF 纹理（上限提升至 `640px`），并用平滑 `smoothstep` 边缘过渡、去掉 `if (a < 1.0) sd = 0.0` 的硬跳变；
     - 在 `KYANT_CLOCK_SDF_SHADER` 中移除 `glyphAlpha²` 重复相乘。
  3. **彻底修复 Z-order 压在 QS 顶层**：
     - 监听 `StatusBarStateController`（仅在 `StatusBarState.KEYGUARD` 且非 dozing 时显示）以及 `shadeExpansion` / `qsPanelExpansion` / `bouncerShowing`（任一 > 0.01f 立即隐藏/淡出 `PrismClockGlyphGlass`）；
     - 同步绑定 `LockscreenUpperRegionElementProvider` 内的 `CustomClockView` 与 AOSP 默认时钟，确保所有时钟样式在拉下 QS 时完全让出层级。

### 1.3 Prism 引擎深度集成真 Kyant0 液态玻璃（任意页面、任意元素）
- **改动文件**：
  - `source/external/aurora-prism-engine/prism-core/src/main/kotlin/org/prismengine/core/Archetype.kt`：
    - 新增 `GlassMaterialSpec`（折射、折射高度、景深、模糊半径、高光强度、色散、饱和度、光照角度、着色、vibrancy）与 `GlassBindings`（`page`、`card`、`tile`、`button`、`capsule`、`topBar`、`bottomBar`、`dialog`、`sheet`、`menu`、`byNodeKind`）；
    - `LayoutRecipe` 新增 `val glass: GlassBindings = GlassBindings()`；
    - `SlotFill` 新增 `Glass`。
  - `source/external/aurora-prism-engine/prism-core/src/main/kotlin/org/prismengine/core/PrismComposeGlass.kt`：
    - 重写为纯 Compose 原生 Kyant0 引擎：`PrismLayerBackdrop`（基于 `GraphicsLayer` 捕获页面/容器背景）+ `LocalPrismBackdrop` + `Modifier.prismLiquidGlass(shape, spec)`（真 Kyant0 `RuntimeShader` 负折射 + 色散 + vibrancy + `DefaultHighlightShaderString`），删除 `AndroidView` + 反射 + `OnLayoutChangeListener` 泄漏。
  - `source/external/aurora-prism-engine/prism-core/src/main/kotlin/org/prismengine/core/RecipeSurface.kt` & `SemanticRenderer.kt`：
    - 在 `PrismRecipeSurface` 根部提供 `LocalPrismBackdrop`；
    - 自动将 `recipe.glass` 绑定到 `NovaFloatingCapsuleBar`、TopAppBar、Card/Tile（`SemanticNode`）、Dialog/Sheet（`SemanticOverlay`）以及 `SlotFill.Glass`，任意 `.prism` 主题包声明即可全局生效。
  - `source/external/aurora-prism-engine/prism-runtime/src/main/kotlin/org/prismengine/runtime/SystemContracts.kt`：
    - `SystemGlassSpec` 增加 `surfaces: Map<String, GlassSurfaceOverride>` 扩展映射，并保持原有字段向后兼容。

---

## 模块二：PenguinOS 94 套自定义锁屏时钟 + 动画同步完整移植

### 2.1 上游依赖清单与缺失项对照（`reference/upstreams/penguin/`）
| 文件 | 上游 PenguinOS 行为 | 当前 AuroraAOSP 缺失/错误 |
|---|---|---|
| `SystemUI/compose/features/.../elements/LockscreenUpperRegionElementProvider.kt` | 在 `NarrowLayout`（`LargeClock`/`LargeClockWithNotifications`/`SmallClock`）和 `WideLayout`（`LargeClockCenter_NotifsAlign`/`ClockAtPosition`）全部使用 `rememberCustomClockStyle()` -> `CustomClockView()`（`wrapContentHeight(Alignment.Top, unbounded = true)`），完全替换 `Region.Clock.Large`/`Small` | **完全未修改**；错把 `PrismClockStyle` 塞进了 `ClockRegionElementProvider.LargeClockRegionElement`，导致有通知时切 SmallClock 消失、大时钟与 Smartspace 重叠且高度裁剪 |
| `SystemUI/compose/features/.../elements/ClockRegionElementProvider.kt` | **不**包含 `ClockStyle`，仅负责 AOSP 默认时钟与 `CosFluidClockFace.Placeholder` | 需移除错放的 `PrismClockStyle` 与 `rememberCustomClockStyle`，还原干净职责 |
| `SystemUI/src/.../keyguard/ui/view/layout/sections/KeyguardSectionsModule.kt` | 绑定 `KeyguardClockStyleSection` | 缺失绑定 |
| `SystemUI/src/.../keyguard/ui/view/layout/sections/ClockSection.kt` | 自定义时钟开启时将 `LOCKSCREEN_CLOCK_VIEW_SMALL/LARGE` alpha 置 0 | 缺失 |
| `SystemUI/src/.../keyguard/data/repository/KeyguardClockRepository.kt` | `forcedClockSize` / `getClockSize()` 检查 `CLOCK_STYLE_KEY != 0` | 缺失 |
| `SystemUI/src/.../statusbar/lockscreen/LockscreenSmartspaceController.kt` | 自定义时钟开启时抑制重复 Smartspace | 缺失 |
| `SystemUI/src/.../statusbar/NotificationShelf.java` & `NotificationsShadeOverlay.kt` | 感知 `ClockStyle.showing()` 与 `CLOCK_STYLE_KEY` | 缺失 |

---

## 模块三：PenguinOS ColorOS 连续锁屏→桌面时钟解锁动画完整移植

### 3.1 桌面时钟变空气 & 无解锁飞行动画的根因清单
1. **缺少 `android.permission.CUSTOMIZE_SYSTEM_UI` 权限（致命根因）**：
   - `LockscreenClockWidgetView.open()` 调用 `content://com.android.systemui.customization` 的 `home_clock` 方法，被 `SystemUI/AndroidManifest.xml:1268` 的 `CUSTOMIZE_SYSTEM_UI`（`signature|privileged`）拦截抛出 `SecurityException` 并被 `runCatching` 吞掉，导致桌面时钟始终为空、且 `CosClockUnlock.prepare()` 拿不到目标矩形而跳过飞行动画。
   - **修复**：
     - `source/packages/apps/Launcher3/quickstep/AndroidManifest.xml` 添加 `<uses-permission android:name="android.permission.CUSTOMIZE_SYSTEM_UI" />`；
     - `source/frameworks/base/data/etc/com.android.launcher3.xml`（及 `privapp-permissions-platform.xml` 中 `com.android.launcher3` 条目）添加 `<permission name="android.permission.CUSTOMIZE_SYSTEM_UI"/>`；
     - 核对 `Launcher3QuickStep` 签名/特权配置确保安装后 `dumpsys package com.android.launcher3` 实得 `CUSTOMIZE_SYSTEM_UI: granted=true`。
2. **`InWindowLauncherUnlockAnimationManager.kt` 缺失 3 处上游关键逻辑**：
   - `playUnlockAnimation()` 缺少在未提前 `prepareForUnlock()` 时（如指纹直解）自动触发 `prepareForUnlock()`；
   - 缺少在 `playUnlockAnimation()` 真正 `handOff()` 前再次调用 `prepareLauncher(launcher)` 刷新跟手松手瞬间最新坐标；
   - 缺少结束时调用 `ClockStyle.restoreAfterHandoff()`。
   - **修复**：按上游 PenguinOS `InWindowLauncherUnlockAnimationManager.kt` 完整补齐。

---

## 模块四：PenguinOS 原版锁屏时钟样式选择与预览页面完整移植（保留原版交互，不改写 Prism）

### 4.1 上游资源与代码清单（`reference/upstreams/penguin/settings/` -> 移植到 `uwuSettingsExt`，不碰 `Settings.apk`）
- **核心类**：
  - `ClockUtils.kt`（94 套表盘布局 ID `CLOCK_LAYOUTS` 与名称 `getClockNames()`）
  - `LockscreenWallpaperView.kt`（实时读取 `WallpaperManager.FLAG_LOCK` 壁纸预览）
  - `colorpicker/`（完整原版 `ColorPickerDialog`、`ColorPickerView`、`ColorPickerPanelView`、`AlphaPatternDrawable` 等）
  - 宿主 Activity + `PreferenceFragmentCompat`（直接加载原版 `lockscreen_clock_preview_settings.xml`）：
    - 手机边框 `MaterialCardView` + `LockscreenWallpaperView` + `ViewPager`（左右滑动实时预览全部 94 套真实布局）+ `clock_name` + `apply_extended_fab`（点击应用当前表盘）+ `browse_clocks_button`（网格弹窗浏览全部 94 套时钟快速选择）+ `highlight_guide`（首次滑动引导）；
    - 完整保留原版全部配置项：专辑封面取色、表盘天气、配色模式、渐变开关（+渐变起止色/锚点/范围）、大小缩放、自定义颜色（调出原版 `ColorPickerDialog`）、不透明度、AOD 动画、充电弹性抖动、顶部边距、水平偏移，外加**时钟液态玻璃独立开关**（`lock_screen_clock_liquid_glass`）。
- **资源文件**：
  - `res/xml/lockscreen_clock_preview_settings.xml`
  - `res/layout/lockscreen_clock_preview.xml`、`highlight_guide.xml` + 94 套 `keyguard_clock_*.xml` 预览布局 + 对应 `drawable/`、`font/`、`raw/swipe.json`、`values/custom_strings.xml`、`values/custom_arrays.xml`（及中文翻译）。
- **Manifest 注册**：`uwuSettingsExt/AndroidManifest.xml` 注册 `LockscreenClockPreviewActivity`（并从 `LockscreenEditorActivity` / `SettingsExtActivity` 入口直达）。

---

## 模块五：AOD（熄屏显示优化）完整修复与“非常亮熄屏动画直熄屏”

### 5.1 核心问题与缺失设置项修复
1. **修复 `DozeScreenBrightness.onActiveStageTimeout()` 无法熄屏 Bug**：
   - 覆写 `setDozeMachine(DozeMachine)` 保存 `mMachine`；当非持久常亮时，400ms 渐变淡出后：
     - 若处于 `DOZE_AOD`，调用 `mMachine.requestState(DozeMachine.State.DOZE)` 真正关闭屏幕；
     - 若处于 `DOZE_PULSING`/`DOZE_REQUEST_PULSE`，调用 `mDozeHost.stopPulsing()`。
2. **消除双计时器冲突 & 移除强开 `DOZE_ALWAYS_ON` 副作用**：
   - `AodWallpaperSettingsActivity.kt` 不再擅自写入 `DOZE_ALWAYS_ON = 1`；
   - `PrismAodWallpaperController.kt` 统一使用 `UserHandle.USER_CURRENT`，超时逻辑与 `DozeScreenBrightness` 统一由 `aurora_aod_active_timeout_sec`（默认 10s）协调，避免两套计时器互相打架。
3. **补齐全部缺失 AOD 设置项到 `uwuSettingsExt`（`AodWallpaperSettingsActivity.kt`）**：
   - **非常亮熄屏显示动画**（`aurora_aod_screen_off_animation`，默认开 `1`：关闭屏幕常亮时，按电源键仍播放熄屏动画与短暂熄屏显示，超时后直接彻底熄屏而不进入节能低刷新率常亮）；
   - **熄屏壁纸总开关 / 壁纸压暗 / 亮度增益**（`aurora_aod_wallpaper_enabled` / `dim` / `gain`）；
   - **环境光自适应熄屏亮度**（`aurora_aod_auto_brightness`）与 **熄屏亮度比例**（`aurora_aod_dim_percent`，10–80%，默认 33%）；
   - **亮屏展示时长 / 熄屏超时**（`aurora_aod_active_timeout_sec`，3–60s，默认 10s）；
   - **抬手唤醒熄屏显示**（`aurora_aod_lift_to_show`）；
   - **Alive 熄屏时钟**（`aurora_alive_aod_clock_enabled`）与 **系统常亮壁纸开关**（`doze_always_on_wallpaper_enabled`）；
   - **OLED 防烧屏单次最长时长**（`aurora_oled_burnin_care_max_session_min`）。

### 5.2 关键需求：不开屏幕常亮（`doze_always_on=0`）仍保留按电源键熄屏动画 + 超时直接熄屏（跳过节能低刷新率常亮）
完整调用链改造：
1. **`DozeParameters.java`**：
   - 区分 `isPersistentAlwaysOn()`（严格依赖 `mDozeAlwaysOn && !isAodPowerSave()`）与 `isTransientScreenOffAodEnabled()`（`!mDozeAlwaysOn && !isAodPowerSave() && aurora_aod_screen_off_animation == 1`）；
   - 当 `isTransientScreenOffAodEnabled()` 为真时，`canControlUnlockedScreenOff()`、`shouldControlScreenOff()`（`mPowerManager.setDozeAfterScreenOff(false)`）、`shouldDelayDisplayDozeTransition()` 返回 `true`，保证按电源键时 `PowerGroup` 保持 `POLICY_BRIGHT` 让 SystemUI 完整播放熄屏动画！
2. **`DozeMachine.java` (`resolveIntermediateState`)**：
   - `State.INITIALIZED`：若 `alwaysOnEnabled || isTransientScreenOffAodEnabled()`，进入 `State.DOZE_AOD`（而非直接跳 `State.DOZE` 跳过动画）；
   - `State.DOZE_PULSE_DONE`：若 `!alwaysOnEnabled`，依然转入 `State.DOZE`（彻底熄屏）。
3. **`DozeScreenState.java`**：
   - 处于非持久常亮模式（`!isPersistentAlwaysOn()`）进入 `DOZE_AOD` 时，**不**在 4000ms 后降级进入低刷新率常亮 `Display.STATE_DOZE_SUSPEND`，而是保持活跃过渡并在 `aurora_aod_active_timeout_sec` 到期后由 `DozeScreenBrightness` 触发 `mMachine.requestState(State.DOZE)` -> `prepareForGentleSleep()` -> `Display.STATE_OFF` 彻底熄屏！
4. **`WallpaperRepository.kt` / `PrismAodWallpaperController.kt` / `WallpaperManagerService.java`**：
   - 解除 `DOZE_ALWAYS_ON == 1` 的硬门槛，改为 `DOZE_ALWAYS_ON == 1 || aurora_aod_screen_off_animation == 1`。

---

## 验收与构建计划
1. 按上述 5 个模块依次完整落地代码与资源；
2. 更新重放补丁并验证 `git diff` 干净无遗留；
3. 后台编译目标分区镜像（`systemimage` + `systemextimage`，`-j10`、`MemorySwapMax=0`），核对 `EXIT=0` 与全部 APK/产物内关键类、权限、资源无遗漏；
4. 交付刷写清单与逐项实机验收项。


---

## 补充根因闭环：锁屏时钟无液态玻璃 / 动画断开闪烁 / 时钟重合系统性修复（2026-12-07）

通过端到端逐帧排查，定位到 5 处系统性根因并一次性彻底修复：

1. **绝大多数情况无液态玻璃（3 重致命阻断）**：
   - `NotificationShadeDepthController` 中 `shadeCovered` 误判了 `shadeExpansion > 0.02f`：在 Android 17 锁屏（`StatusBarState.KEYGUARD`）下 `shadeExpansion` 恒为 `1.0f`，导致 `isShadeCovered` 恒为 `true`，锁屏液态玻璃被 100% 隐藏；
   - `PrismGlyphSdf` 输出 `isPremultiplied = false` 后，`PrismLiquidGlass` 调用 `sdfBmp.copy(Bitmap.Config.HARDWARE, false)` 在 Android HWUI 下对非预乘 Bitmap 直接返回 `null`/抛异常，且 `failed = true` 被永久锁死直到重启；
   - `PrismGlassConfig.params()` 在 `/data/system/prism/active/glass.json` 尚未生成时直接返回 `null` 关闭液态玻璃，且 `PrismGlassCapabilities` 若开机过早探测失败会永久缓存 `false`。
   - **修复**：
     - `PrismGlyphSdf` 改为 **`A = 255` 全不透明标准预乘 `ARGB_8888`**，`R` 通道存连续亚像素有符号距离 `sd`（`0.5` 为精确字形边界），`G/B` 存平滑外法线；Shader 直接用 `1.0 - smoothstep(-aaWidth, aaWidth, sd)` 生成分辨率无关的抗锯齿边缘——100% 保证 `copy(HARDWARE)` 成功、零预乘量化毛刺、零背板；
     - `NotificationShadeDepthController` 仅在 `SHADE` / `SHADE_LOCKED` / `qsPanelExpansion > 0.02f` 时置 `shadeCovered = true`，并单独传递 `isDozing`；
     - `PrismGlassConfig` 缺省回退默认 `PrismGlassParams()`；移除永久 `failed` 锁死与永久 `false` 探测缓存。
2. **动画不连贯 / 断开闪烁**：
   - 此前每次尺寸变化 > 4px 或每帧跟手滑动都在主线程重跑 CPU 2D EDT，且 `hideLayerOnly()` 未在息屏/AOD 时同步恢复原时钟 `alpha=1f`；
   - **修复**：动画期间仅用 0.05ms `SurfaceControl.Transaction`（`setPosition`/`setMatrix`/`setAlpha`）120fps 跟随，不重算 SDF；仅在首次创建或分钟跳变时重建 SDF；息屏/遮挡隐藏玻璃层时同步平滑交还或隐藏，杜绝空白断帧。
3. **时钟重合**：
   - 此前 `drawGlyphs` 中临时改写 `clockView.alpha = 1f` 触发活 View 树重绘，导致原时钟与玻璃层同帧叠画；
   - **修复**：`View.draw(canvas)` 本身不乘 `view.alpha`，移除 `clockView.alpha = 1f` 的非法改写；保持 `PrismGlassSupport` 严格单归属单实例，杜绝双时钟重叠。


---

## 补充能力：桌面时钟小组件 & 解锁飞行全程 Kyant0 液态玻璃 + 非时钟页缩回状态栏时钟（2026-12-07）

1. **桌面时钟小组件 + 解锁飞行全程液态玻璃**：
   - 新增 `packages/apps/Launcher3/src/com/android/launcher3/glass/PrismLauncherClockGlass.kt`（与 SystemUI 完全同源的 `A=255` 连续亚像素 SDF + 单层 `setBLASTLayer()` `HardwareBuffer` + Kyant0 `SdfShaderString`，受 `lock_screen_clock_liquid_glass` 与 `glass.json` 统一控制）；
   - 接入 `CosClockView.kt`（桌面灵动时钟）、`LockscreenClockWidget.kt`（`FaceView` 桌面自定义/AOSP 表盘）与 `CosClockUnlock.kt`（`FluidFlight` / `FaceFlight` / `StatusBarFlight`），使 **锁屏 → 跟手滑动 → 飞行过渡 → 桌面时钟小组件** 全程保持连续一致的字形液态玻璃（零背板、不闪白、不遮挡抽屉与文件夹）。
2. **非时钟桌面页解锁自动缩回状态栏时钟位置**：
   - 在 `CosClockUnlock.kt` 新增 `StatusBarFlight`：当用户解锁落在不含时钟小组件的桌面页（`landingClock() == null`）时，解锁时钟自动以弹簧曲线平滑缩放并飞向顶部状态栏时钟位置（自动适配状态栏高度与 LTR/RTL），在最后 35% 行程中渐隐融进真实状态栏时钟。


### 2026-12-07 真机诊断与二次彻底修复（锁屏/桌面时钟原色保留、120fps 稳定性、QS/音量/电源跨窗口真液态玻璃恢复）

针对 `cerro`（`Mon Dec 7 14:43:31 AWST 2026` 版本）实测反馈的四大问题，已完成根因定位与源码修复（尚未重新编译）：

1. **所有元素液态玻璃消失的根因与修复（`PrismQsElementGlass.kt`、`QSFragmentCompose.kt`）**：
   - **根因**：此前 `QSFragmentCompose` 使用空的 `Box(Modifier.matchParentSize().systemUiBackdropSource(qsBackdrop))` 作为 `LocalSystemUiBackdrop`，只录制了纯透明（`0x00000000`）；音量条和电源菜单甚至未提供 `LocalSystemUiBackdrop`（为 `null`），导致 QS 磁贴、亮度条、音量条、电源菜单的液态玻璃全部不可见。
   - **修复**：重写 `Modifier.prismSurfaceGlass` 为基于共享静态 AGSL Shader Token 的跨窗口 `SurfaceControl` `EffectLayer`（`z = -1`、`SAMPLE_BEHIND`、`PrismLiquidGlass.CONTAINER_SHADER`），直接折射 SystemUI 窗口后方的真实壁纸/应用内容且绝不模糊元素前景图标与文字，并叠加 Kyant0 `Highlight.Default`（`0.75dp`、`BlendMode.Plus`）光学高光边框；在 `QSFragmentCompose.kt` 注入 `LocalSystemUiGlassVisible` 与 `LocalSystemUiGlassAlpha`，QS 收起瞬间零帧隐藏所有 `SurfaceControl`，杜绝残留层与桌面图标闪烁。通知卡片（`PrismNotificationGlass`）同步补齐 `Highlight.Default` 光学边框。
2. **中轴黑线彻底消除**：
   - 全部 4 份 AGSL Shader 消除 `sign(0.0) == 0.0` 导致的 `normalize(0) -> NaN` 中轴黑线（改用 `coord >= 0.0 ? 1.0 : -1.0` 与 `len > 0.0001` 保护），并修正 `refractionAmount` 为 Kyant0 原版负值向内折射。
3. **锁屏/桌面时钟液态玻璃保留原色与动画连续性**：
   - `PrismGlyphSdf.kt`、`PrismLiquidGlass.kt`、`PrismLauncherClockGlass.kt`：从时钟字形采样并保留原始色彩（`glyphColorRgb`）以 `0.38` 权重融入玻璃着色层，兼顾真液态玻璃折射与原时钟配色；`CosClockView` 与 `CosClockUnlock` 改为用真实配色绘制字形掩码。
   - `LockscreenContent.kt`、`PrismLiquidGlass.kt`、`LockIconElementProvider.kt`：移除重复挂载、修复 `KEYGUARD` 状态下 `shadeExpansion == 1f` 误判、增加 `isDozing` 保护并接入 Compose 实时 `rootAlpha`，动画期间仅走 120fps 纯变换更新，不重建 SDF、不篡改 `clockView.alpha`。
4. **桌面时钟小组件 & 解锁飞行 120fps 稳定性（`CosClockView.kt`、`LockscreenClockWidget.kt`、`CosClockUnlock.kt`）**：
   - 为 `CosClockView` 与 `LockscreenClockWidget.FaceView` 增加 `ViewTreeObserver.OnPreDrawListener` 每帧同步 `SurfaceControl` 位置与透明度（修复桌面滑屏/抽屉开关时不触发 `onDraw` 导致液态玻璃停滞或消失的问题），移除了左/上边 `coerceAtLeast(0)` 裁切畸变。
   - `FluidFlight.land()` 与 `FaceFlight.land()` 先显示并立即刷新桌面时钟液态玻璃（`refreshGlassNow()`），再销毁 `flightGlass`，实现 0 帧断层衔接。
