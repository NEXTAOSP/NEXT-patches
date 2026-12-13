# GOAL v2：Kyant0 原版液态玻璃（全时钟通用实时 SDF）+ 跨窗口搜索栏修复 + 仿 ColorOS 完整连贯动效 + 完整锁屏编辑页

> 日期：2026-12-05（v2 彻底纠偏版）
> 设备：`cerro`（nubia NX721J / Z60 Ultra，`320243913409`，Android 17 / `uwu_cerro-cp2a-userdebug`）
> 硬性原则：
> 1. **禁止魔改 Kyant0 光学公式**：严格沿用 `reference/upstreams/backdrop` 原版 `Shaders.kt` + `SdfShader.kt` + `LockScreenContent.kt` + `ControlCenterContent.kt`。
> 2. **禁止硬编码静态时钟贴图**：锁屏时钟字形液态玻璃必须对**所有时钟样式**（AOSP FlexClock、仿 ColorOS FluidDigits、Penguin 94 款 `ClockStyle`）通用，实时生成真正的 4 通道欧氏距离场 `sdfTex`。
> 3. **禁止搜索栏/Dock 发黑盖壁纸**：跨窗口表面必须走 `SurfaceControl` `SAMPLE_BEHIND`，绝不用会采到透明黑的 `View.setBackdropRenderEffect`。
> 4. **禁止遗漏连带动效**：仿 ColorOS 连贯时钟必须把 `KeyguardUnlockAnimationController` 的 `handingOffClock` 与主屏落地时钟 `CosClockPlacer` 全部接通。
> 5. **禁止残缺编辑页**：完整移植 PenguinOS 锁屏编辑页到 `uwuSettingsExt`（不碰 `Settings.apk`）。
> 6. **全部由 Prism 控制**：开关与光学/动效参数继续通过 `/data/system/prism/active/{glass,motion}.json` 热重载控制。
> 7. **默认不 commit**；独立后台编译；每一项必须以真机截图肉眼复核达标后才标通过。

---

## 一、模块 1：通用实时 4 通道 SDF 生成器 + Kyant0 原版光学内核

### 1.1 通用时钟字形实时 SDF（适用于全部时钟样式）
- **文件**：`source/frameworks/base/packages/SystemUI/src/com/android/systemui/prism/PrismGlyphSdf.kt`
- **算法**：
  - 将任意时钟视图（AOSP `FlexClockTextView`、`ClockStyle` 94 款表盘、或 `CosFluidClockFace` 的 `FluidDigits` 回调）绘制到缩放后的小尺寸 Alpha 位图（长边 ≤ 320px，保持宽高比，抗锯齿开启）。
  - 使用精确的 **2-pass Felzenszwalb-Huttenlocher 欧氏距离变换（EDT）** 同时计算：
    - 笔画内部到最近边界的距离 $d_{\text{in}} \ge 0$
    - 笔画外部到最近边界的距离 $d_{\text{out}} \ge 0$
    - 有符号距离 $sd = \text{clamp}((d_{\text{out}} - d_{\text{in}}) / R_{\max},\ -1,\ 1)$（$R_{\max}$ 按笔画粗细/尺寸自适应）
    - 对 $sd$ 场做 $3\times 3$ Sobel 梯度归一化得到平滑法线 $(n_x, n_y)$
  - 打包为 4 通道 `ARGB_8888` 纹理 `sdfTex`（与 Kyant0 原版 `SdfShaderString` 100% 字节级兼容）：
    - `R` = $(sd \cdot 0.5 + 0.5) \times 255$
    - `G` = $(n_x \cdot 0.5 + 0.5) \times 255$
    - `B` = $(n_y \cdot 0.5 + 0.5) \times 255$
    - `A` = 原始抗锯齿字形覆盖度 $\alpha \in [0, 255]$
  - 性能：320×160 图像 2-pass EDT 在 CPU 上仅约 **1~2 ms**，仅在时间分钟跳变、表盘切换、或尺寸变化时重算；上滑动画连续形变时直接缓存复算（或 160px 低分 SDF 平滑双线性插值），流畅不掉帧。

### 1.2 Kyant0 原版 `SdfShaderString` 锁屏时钟管线
- **严格照搬 Kyant0 `LockScreenContent.kt` + `SdfShader.kt`**：
  1. 背景预处理（与 Kyant0 `LockScreenContent.kt:63-64` 一致）：
     - `colorControls(brightness = -0.1f, contrast = 0.75f, saturation = 1.5f)`（内联到 AGSL 采样后景之后，零额外 pass）
     - 轻度硬件模糊 `blurRadius` 默认 **`2~3 dp`**（而非糊成马赛克的 `14 dp`；仍可由 Prism `glass.json` 调整）
  2. 原版 `SdfShaderString`（逐行保留 Kyant0 原版数学）：
     - `float sd = v.r * 2.0 - 1.0;`
     - `v.a = smoothstep(0.5, 1.0, v.a);`（字外 `<= 0.0` 直接 `return half4(0.0);` —— 绝对零背板！）
     - `float2 normal = normalize(v.gb * 2.0 - 1.0);`
     - `float intensity = circleMap(1.0 - min(1.0, -sd * 1.5));`
     - `float2 refractedCoord = coord - intensity * refractionHeight * normal;`
     - 主光斜面增亮：`color.rgb *= 1.0 + 0.5 * intensity * bevelIntensity;`
     - 背光内斜面增亮：`color.rgb *= 1.0 + 0.5 * backBevel * min(1.0, smoothstep(1.0, 0.0, abs(intensity - 0.25) * 6.0));`
     - 轻度玻璃反光叠层：`mix(color.rgb, half3(1.0), half(0.18))`（对应 Kyant0 `drawRect(Color.White.copy(alpha = 0.25f))` 的可调版本）。
  3. **覆盖所有时钟样式**：
     - `CosFluidClockFace`（`FluidDigits` 流体时钟）→ 走 `PrismClockGlyphGlass` + `PrismGlyphSdf`
     - AOSP 默认 `FlexClockTextView`（`style=0` 且关闭流体数字时）→ 走 `PrismClockGlyphGlass` + `PrismGlyphSdf`
     - Penguin 94 款 `ClockStyle`（`style=1..93`）→ 走 `PrismClockGlyphGlass` + `PrismGlyphSdf`（在 `ClockRegionElementProvider.kt` 的 `PrismClockStyle` 和 `ClockEventController` 挂载）

### 1.3 Kyant0 原版容器液态玻璃（QS / 搜索栏 / 最近任务 Dock / Prism 胶囊）
- **严格照搬 Kyant0 `Shaders.kt` (`RoundedRectRefractionWithDispersionShaderString` + `DefaultHighlightShaderString`) 与 `ControlCenterContent.kt`**：
  - **修正折射方向**：`float2 refractedCoord = coord + d * grad;`（Kyant0 原版方向，修复上一轮写反的 `-` 号）。
  - **去掉瞎加的 `interiorBend`**：`if (-sd >= refractionHeight)` 内部区域不强行扭曲，只做 `vibrancy()`（`saturation = 1.5f`）+ 轻度模糊（默认 `3~4 dp`，受 Prism `glass.json` 控制）+ 极轻 tint（`0.05`）。
  - **严格原版 7 波段色散**：`dispersionIntensity = chromaticAberration * ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y))`。
  - **严格原版 `DefaultHighlightShaderString` 边光**：`pow(abs(dot(grad, lightDir)), falloff)` 仅作用在边缘 `1.5~2.5 px` 描边带上，不往内部泛白雾。

---

## 二、模块 2：修复 Launcher 搜索栏与最近任务 Dock 背景发黑问题

- **根因**：Launcher3 Home 搜索栏和最近任务 Dock 后面是**跨窗口壁纸/其他应用**，`View.setBackdropRenderEffect` 在 Launcher 窗口内采到的是透明黑 `(0, 0, 0, 0)`，导致搜索栏变成不透明黑条盖住壁纸。
- **修复**：
  - 在 `source/packages/apps/Launcher3/src/com/android/launcher3/glass/PrismKyantGlass.kt` 新增 **SurfaceControl 跨窗口玻璃模式**（`SurfaceControl.Builder().setEffectLayer()` + `setLayer(sc, -1)` + `setBackgroundBlurRadius` + `setPostProcess(..., SAMPLE_BEHIND)`，复用 Kyant0 原版 `RoundedRectRefractionWithDispersionShaderString` + `DefaultHighlightShaderString`）：
    - **Home QSB 搜索栏**（`Scope.LAUNCHER_SEARCH`）与 **最近任务 Dock**（`Scope.RECENTS_DOCK`）：走 SurfaceControl `SAMPLE_BEHIND`，真实折射后方壁纸/任务卡片，彻底告别黑底！
    - **All Apps 抽屉搜索栏**（其后方是同窗口内的 All Apps 背景与图标）：走 `View.setBackdropRenderEffect` + Kyant0 原版 shader，且保留 `content.eval` 的真实 alpha，绝不输出纯黑。
    - 同步确认 QSB 视图及其子视图在玻璃开启时无不透明深色背景遮挡。

---

## 三、模块 3：补齐 PenguinOS 仿 ColorOS 连贯时钟全部连带动效

1. **`KeyguardUnlockAnimationController.kt`（补接漏掉的 `handingOffClock`！）**：
   - 注入 `clockFace: Optional<LockscreenClockFace>`。
   - 在解锁启动时设置 `handingOffClock = clockFace?.cosUnlock == true && isSupportedLauncherUnderneath()`。
   - 在 `setSurfaceBehindAppearAmount()` 中：
     - `handingOffClock` 时 `animationAlpha = 1f`、`scaleFactor = 1f`、`translationY = 0f`——彻底禁止系统强行缩放/淡入整个 Launcher 窗口，把完整舞台交给 `CosClockUnlock` 弹簧飞入！
2. **`CosClockPlacer.kt` 主屏落点保障**：
   - 优先在主屏（page 0）空位放置 `LockscreenClockWidget`；若第 0 页被占满，检查是否已有该微件或尝试次优空位，并在 `onResume` / `finishBindingItems` / 布局变化时主动向 SystemUI 上报 `dispatchClockState()`，确保 `CosFluidClockFace.landing()` 拿到真实桌面落点坐标。
3. **锁屏快捷方式与指纹图标协同玻璃（`LockscreenGlass`）**：
   - 在 `DeviceEntryIconViewBinder` / `KeyguardQuickAffordanceViewBinder` 或锁屏快捷按钮上，当 Prism `glass.lock` 开启时保持通透视觉，且在 `lockscreenToGoneCosTransition` 解锁时平滑协同淡出。

---

## 四、模块 4：在 `uwuSettingsExt` 完整移植锁屏编辑页面

**位置**：`source/packages/apps/uwuSettingsExt`（不碰 `Settings.apk`，遵守 AGENTS.md）

对照 PenguinOS `lockscreen_clock_preview_settings.xml` + `security_lockscreen_settings.xml`，完整做出**一站式锁屏编辑中心**（Compose 实现，带实时预览卡片，直接读写 `PenguinClockKeys` / `Settings.Secure` / `Settings.System` / Prism `glass.json` & `motion.json`，全部实时生效）：

1. **顶部实时锁屏预览区**：
   - 实时展示当前壁纸缩略背景 + 当前选中的表盘样式（支持 94 款表盘切换、FluidDigits 流体时钟预览、大小缩放、透明度、颜色/渐变、上下左右边距实时联动）。
2. **时钟样式与液态玻璃**：
   - 表盘样式选择（0=AOSP 默认 / FluidDigits，1~93=Penguin 全 94 款，支持横向预览卡片选择 + 跳全屏 `PrismClockPickerActivity`）
   - 仿 ColorOS 流体连贯时钟开关 + 流体拉伸参数（写 Prism `motion.json`）
   - 锁屏字形液态玻璃开关（写 Prism `glass.json` `lock`，全时钟样式通用、零背板）
   - 锁屏时钟字体选择（读取系统已安装的时钟字体 overlay / RRO，对应 `LockClockFontsPreference`）
   - 隐藏锁屏时钟开关（`ls_clock_hide`）
3. **时钟外观精细调参**（全部对应 `PenguinClockKeys.kt`）：
   - 颜色模式选择（默认 / 系统强调色 / 自定义颜色：`lock_screen_custom_clock_color_mode`）
   - 自定义颜色色板选择（`lock_screen_custom_clock_custom_color`）
   - 渐变色开关（`lock_screen_custom_clock_gradient_enabled`）
   - 专辑封面取色开关（`lock_screen_custom_clock_album_art_color`）
   - 时钟大小缩放滑块 `50% ~ 150%`（`lock_screen_custom_clock_size_scale`）
   - 时钟透明度滑块 `0% ~ 100%`（`lock_screen_custom_clock_opacity`）
   - 顶部边距微调 `0 ~ 100 px`（`lock_screen_custom_clock_margin_top`）
   - 左侧边距微调 `-100 ~ 100 px`（`lock_screen_custom_clock_margin_start`）
4. **时钟动效与交互**：
   - AOD 过渡动画开关（`lock_screen_custom_clock_aod_anim`）
   - 充电果冻晃动开关（`lock_screen_custom_clock_wobble_on_charge`）
   - 时钟内置天气开关（`custom_clock_weather`）
5. **锁屏扩展能力入口聚合**（复用现有已接好的页面，不重复造轮子）：
   - 锁屏天气完整设置（跳现有天气页）
   - 深度壁纸设置（跳现有深度壁纸页）
   - 锁屏小组件配置（跳现有小组件配置页）
   - 锁屏显示电量信息（`lockscreen_battery_info`）、指纹解锁波纹（`enable_ripple_effect`）、锁屏息屏超时（`lockscreen_display_timeout`）

---

## 五、v2 严格验收标准（每一项必须看真机截图确认，不达标不交付）

- [ ] **锁屏时钟字形液态玻璃（FluidDigits）**：肉眼可见真正的凸面折射 + 双侧斜面光 + 通透水滴质感，零背板，不是普通白字！
- [ ] **锁屏时钟字形液态玻璃（Penguin 自定义表盘，如 style=1 / 12）**：切到自定义表盘后同样呈现真正的字形液态玻璃，证明全时钟通用！
- [ ] **控制中心 QS 液态玻璃**：原版 Kyant0 轻模糊（2~4dp）+ 边缘清晰折射 + 7 波段色散 + 干净高光边，不再糊成一团或方向反转。
- [ ] **Home 搜索栏 & All Apps 搜索栏**：背景不再发黑！Home 搜索栏清晰折射后方雪山壁纸！
- [ ] **仿 ColorOS 连贯时钟动画**：解锁瞬间无系统整窗缩放打断，锁屏时钟连贯飞入桌面。
- [ ] **完整锁屏编辑页（`uwuSettingsExt`）**：打开截图确认实时预览 + 全部时钟/字体/颜色/缩放/透明度/边距/动效/天气/深度壁纸/小组件完整可用，修改后锁屏实时生效。
- [ ] **全流程零崩溃**（`adb logcat -d -b crash` 为空），可重放补丁同步更新。


---

## v3 深度修复与新增能力（2026-12-06 实机反馈闭环）

针对 2026-12-06 `cerro` 实机测试反馈的 6 个问题，已定位根因并完成修复：

1. **锁屏时钟字形变成异常彩色 + BBQ 图层泄漏**：
   - **根因**：`PrismClockGlyphGlass` 通过 `new Surface(sc)` 挂载了子层 `[BBQ] PrismClockGlyphGlass`，导致 `setPostProcess(sc, ...)` 在无 buffer 的父层上、`inMask` buffer 在无 shader 的子层上，RenderEngine 直接把原始 RGB SDF 法线图画到了屏幕上；且 shader 内存在未使用的 `uniform float4 reserved;`。
   - **修复**：改为单层 `SurfaceControl.Builder().setBLASTLayer()` + `HardwareBuffer`（`tx.setBuffer(sc, hwBuffer)`），去掉 `reserved`（严格 48 字节 uniform），并在 `SkiaRenderEngine.cpp` 保证 2-child `SAMPLE_BEHIND` 永远标记 `consumedBufferInPostProcess = true` 杜绝原图泄漏。
2. **锁屏时钟动画缺失 + 原版 AOSP 时钟动画被破坏**：
   - **根因**：`PrismClockGlyphGlass` 把原时钟 `alpha=0` 后只在 `OnLayoutChangeListener` 重绘，没有跟随每帧位置/缩放/透明度动画；且 `ClockRegionElementProvider` 读取 `lock_screen_custom_clock_style` 未使用 `ContentObserver` 实时响应。
   - **修复**：`PrismClockGlyphGlass` 增加 `OnPreDrawListener` 轻量级 transform 跟踪（只更新 `setPosition`/`setMatrix`/`setAlpha`，不每帧重建 SDF）并继承祖先 `alpha`；`ClockRegionElementProvider` 改为 `rememberCustomClockStyle(context)` 响应式监听。
3. **QS / 通知背景不应有液态玻璃，改为内部元素液态玻璃**：
   - **修复**：移除 `NotificationShadeDepthController.kt` 中挂在整个 QS 背景上的 `PrismLiquidGlass`；新增 `PrismQsElementGlass.kt`（基于单元素 `BackgroundBlurDrawable` 真实合成器模糊 + Kyant0 方向性高光描边），接入 `Tile.kt`（`TileExpandable` / `CircularIconExpandable`）和 `BrightnessSlider.kt`。
4. **桌面 QSB 上拉出黑线 + 应用抽屉搜索框闪烁变黑 & 内部文本框不一致**：
   - **修复**：`PrismKyantGlass` 计算祖先累积有效 `alpha` 并在裁剪比例 < 72% 时立即隐藏 `SurfaceControl`，消除上拉应用抽屉时的水平黑线；应用抽屉搜索框改为统一 `SurfaceControl SAMPLE_BEHIND` + `verticalInsetPx` 胶囊精确对齐，消除滑动变黑与内外文本框差异。
5. **独立配置 QS 面板 / 应用抽屉 / 多任务卡片 的不透明度与模糊强度（默认 25% = 原版四分之一）**：
   - 参考 `InfinityX_cerro_patchs`，新增 6 个 `Settings.Secure` 实时配置项（默认值全部为 `25`）：
     - `qs_panel_scrim_alpha`（`ShadeColors.kt`）与 `qs_panel_blur_intensity`（`NotificationShadeDepthController.kt`）
     - `launcher_drawer_scrim_alpha`（`AllAppsState.java`）与 `launcher_drawer_blur_intensity`（`BaseDepthControllerImpl.java`）
     - `launcher_recents_scrim_alpha`（`OverviewState.java`）与 `launcher_recents_blur_intensity`（`BaseDepthControllerImpl.java`）
   - 在 `uwuSettingsExt` 的 `InterfaceSettingsActivity` 中以 Prism 原生语义滑块暴露全部 6 项及一键重置（25%）。
6. **锁屏编辑页面接入 Prism 引擎 UI 并修复无法配置问题**：
   - 将 `LockscreenEditorActivity` 完整重写为 `PrismHost` / `PrismShell` / `PrismCollection` / `PrismNode`（与 `LockscreenWeatherSettingsActivity` 同架构），移除无权限的直写 `/data/system/prism/active/`，所有锁屏设置经 `Settings.Secure` / `Settings.System` 实时生效，并保留完整样式/配色/尺寸/位置/动画/行为选项及 Prism Studio 跳转入口。
