# 液态玻璃 v3：真实场景时钟玻璃、QS 全量覆盖、Uwu 磁贴、音量/搜索与熄屏时钟动画

> **日期**：2026-12-08
> **设备**：`cerro`（NX721J / Z60 Ultra，Android 17 / AuroraAOSP 17.0.184）
> **前序**：[液态玻璃 v2（Region Glass / HyperLight / Kyant0）](20261207-liquid-glass-region-glass-v2.md)、[双风格架构](20261207-native-hyperlight-kyant-glass-architecture.md)
> **状态**：用户已验收 QS 玻璃观感（v2 已刷入 system/system_ext），本文件为 v3 设计/施工单；先文档，后 goal，再逐项实现与真机验收

---

## 0. 用户诉求与验收定义

用户确认 v2 的 QS 玻璃「比较好了」，但仍有以下必须修复的问题：

1. **锁屏/桌面时钟玻璃严重问题**：没有液态玻璃、折射方向不对；最关键的是**折射采样的背景不是时钟后面真实画面**；要求达到与 QS 相同的稳定、流畅、完整。
2. **QS 遮挡/滚动**：滑动中本应被挡住、不该显示的玻璃仍能看到按钮背景；部分本应被遮挡的区域玻璃背景没有被挡住。
3. **QS 展开后下方按钮偶尔没有玻璃**。
4. **Uwu（圆形 QS 风格）磁贴**：开启后不是玻璃着色，而是在玻璃上再叠一层**不透明主题色**，需要适配。
5. **QS 面板与通知面板的所有部分**都要适配液态玻璃（不只磁贴/亮度条）。
6. **音量条**液态玻璃适配不完整（部分样式/轨道/填充仍非玻璃）。
7. **桌面与抽屉搜索**液态玻璃又坏了。
8. **熄屏时钟连贯动画**：从桌面或其他应用熄屏时，时钟要像之前「到桌面/右上角」动画那样**滑回**锁屏时钟位置。
9. **时钟玻璃时而出现、时而消失**，需要彻底修复。
10. **液态玻璃着色强度调节**：所有地方都能**单独调节**（按面/组件）。

验收定义（全部满足）：

- 时钟玻璃使用**真实合成场景**（锁屏壁纸/景深/动态壁纸；桌面壁纸与桌面内容），不是静态壁纸位图；折射方向、边缘、色散与 QS 一致；AOD/解锁/返回动画中时钟与玻璃**同帧、无错位、无消失**；连续 100 次亮灭/解锁无一次丢失。
- QS/通知：滚动、翻页、展开、遮挡时不再出现「本应被挡住仍可见」的玻璃；所有可见部件（磁贴、亮度条、媒体卡、头部、页脚、通知卡、隐私/提示条等）都有玻璃；展开后下部部件同样有玻璃。
- Uwu 圆形的图标底为半透明玻璃着色，不再是不透明主题色块。
- 音量面板所有样式（默认/OneUI/MyUI/ColorOS）的轨道、填充、面板容器都有正确玻璃。
- 桌面 QSB、抽屉搜索、最近任务 Dock 正常玻璃，无黑底/无透明失效。
- 熄屏飞行：桌面/其他应用熄屏时，时钟从当前可见位置连贯滑回锁屏位置；唤醒时反向一致；不丢帧、不黑屏、不闪。
- 着色强度：QS、通知、锁屏时钟、桌面时钟、音量、电源、搜索、抽屉、最近任务、Prism UI 等可分别调节，实时生效、可恢复默认。
- 流畅度/稳定性不低于当前 QS：无逐元素额外 `SurfaceControl` 快照；120Hz 下无持续 jank；无 crash/ANR/AVC；关闭玻璃后无残留。

---

## 1. 现状与根因

### 1.1 时钟玻璃：不是真实场景

| 文件 | 现状 | 问题 |
| :--- | :--- | :--- |
| `PrismLauncherClockGlass.kt` | `View.setRenderEffect` + `getHomeWallpaperShader()`（`WallpaperManager.FLAG_SYSTEM`）作为 `backdrop` | 桌面与**锁屏覆盖层**（`LockscreenClockWidget`）都用**桌面壁纸**位图；不是时钟后面的真实合成画面；锁屏壁纸/景深/动态壁纸、桌面图标/内容都不会被折射 |
| `PrismLiquidGlass.kt` → `PrismWallpaperBackdropCache` | `FLAG_LOCK` 静态位图，0.5x 缩放，10s 刷新 | 只折射壁纸位图；景深/动态壁纸/实时内容缺失；缓存/刷新时序导致「有时有、有时没有」 |
| `PrismClockGlyphGlass` | `View.setRenderEffect`，glyph 的 `content` 作 mask，`backdrop` 是壁纸 `BitmapShader` | `RenderEffect` 只能采样**本 View 内容**，无法采样跨窗口的真实背景；壁纸是替代品 |
| `PrismLauncherClockGlass` | `render()` 只在位置/optics 变化时更新；`lastApplied` | 时钟 View 的 AOD/解锁动画/父级 alpha 变化时，`RenderEffect` 可能未重建或被清除；`PrismGlassSupport` 单所有者切换会丢失 |

**根因**：`View.setRenderEffect` 的 `backdrop` 只能来自应用侧构造的输入（壁纸位图），不能读取 SurfaceFlinger 合成后的真实场景。要做到「真实画面」，必须使用 **SurfaceControl `SAMPLE_BEHIND`** 的跨窗口采样；但时钟是**字形**而非矩形，需要 **SDF/alpha mask + 2-child 后处理**（`SkiaRenderEngine` 已支持 `maskedGlyphMode`），或者改为「玻璃板 + 字形」的折中。v2 的 QS 用 Region Glass 单 pass 采样真实背景，这是正确参照。

此外：
- Launcher 的 `PrismLauncherClockGlass` 对**锁屏覆盖层**也使用 `FLAG_SYSTEM` 壁纸，直接导致锁屏时钟折射的是桌面壁纸。
- `PrismClockGlyphGlass` 的壁纸缓存 `REFRESH_MIN_MS=10s`、`PrismWindowRegionGlass` 关闭/重建、`PrismGlassSupport` 单所有者与 `attachToClock` 的时序，都会让时钟玻璃**间歇性**出现/消失。
- `PrismGlassSupport` 在 `dozeAmount` 时禁用时钟玻璃，AOD 与锁屏切换可能瞬时丢失。

### 1.2 QS 遮挡与下部无玻璃

- `prismSurfaceGlass` 给每个元素创建 `BackgroundBlurDrawable`，但 `setBounds(0,0,w,h)` 使用的是**元素完整 bounds**；Compose 父级 clip（QS 翻页、滚动、展开动画）只裁窗口内容，**不会裁 SurfaceFlinger 的 BlurRegion**。因此元素被滑动遮挡/滚出可见区时，SF 仍按完整 bounds 画玻璃 → 「本应被挡住仍能看到按钮背景」。
- `BackgroundBlurDrawable` 的 `setVisible`/alpha 只在 `liveAlpha<=0.02` 时隐藏；被父级裁掉/覆盖但 `effectiveViewAlpha` 仍为 1 时不会隐藏。
- 窗口级 post-process 只在第一个元素调用 `syncWindow`；`isBound` 以 `SurfaceControl` 为 key。窗口/页面重建后，新页面元素可能先于 `LaunchedEffect` 绘制，导致「偶尔没有玻璃」；下部页/页脚元素如果不在同一 `hostView` 或未挂 modifier，就没有玻璃。
- `LayerFE::prepareClientComposition` 只在 `blurSetting == Enabled` 时传递 post-process；`NotificationShadeDepthController` 在亮度镜像、应用启动、解锁等场景会把 shade blur 置 0/Disabled，Region Glass 随之消失。这是「展开后下部没有玻璃/滑条时玻璃消失」的另一来源。
- 目前只有 QS 磁贴与亮度条/音量条部分区域使用 `prismSurfaceGlass`；媒体卡、头部、页脚、通知卡、隐私提示等未接入。

### 1.3 Uwu（圆形）磁贴不透明覆盖

`CommonTile.kt` 的圆形图标是：
```kotlin
Box(Modifier.size(...).clip(iconShape).drawBehind { drawRect(animatedBackgroundColor) })
```
`animatedBackgroundColor` 来自 `TileColors`（active/inactive 主题色，alpha 通常为 1）。`prismQsElementGlass` 挂在 `CircularIconExpandable` 上，玻璃在**下层**；图标圆的 `drawRect` 在**上层**用不透明主题色把它盖住 → 用户看到「玻璃上再叠一层主体色」。
`TileDefaults.circularTileColors` 需要按玻璃开关返回**半透明** icon 底（active 约 0.32–0.38，inactive 约 0.12–0.18），让玻璃/背景透出；磁贴的 `background` 保持透明。

### 1.4 音量条不全

`VolumePanelSlider.kt` 中：
- 只有 `!isOneUi && !isMyUi && !isCos` 的 pill 样式 track 使用 `prismSurfaceGlass`；
- ColorOS 样式（当前侧边竖条）单独 `background(Color(0x30141414))` + `fillColor` 填充，填充不透明，玻璃只在其后面一部分；
- OneUI/MyUI 样式完全没有玻璃；
- 面板容器（`VolumeDialog` 的根）未统一挂玻璃。

### 1.5 桌面/抽屉搜索又坏了

Launcher 的 `PrismKyantGlass` 自带一份**7 × float4（112B）** 的旧 Region shader；v2 的 `SkiaRenderEngine` 对 `uniformBytes < 160` 走**纯模糊降级**（在 v2 设计里是兼容路径），所以 Launcher 搜索现在只有模糊、没有折射/调色；部分路径（All Apps 的 `View.setBackdropRenderEffect`）在 Launcher 窗口内采样不到壁纸，表现为黑底/透明失效。需要把 `PrismKyantGlass` 升级到与 SystemUI 相同的 **160B v2 shader**，并分别处理 Home QSB（跨窗口 SurfaceControl/Region）与 All Apps（同窗口 backdrop）两条路径。

### 1.6 熄屏时钟飞回动画缺失

现有连贯动画只在**解锁**方向：`CosClockUnlock`（`quickstep/cos/CosClockUnlock.kt`）里的 `FluidFlight`（锁屏 COS 时钟 → 桌面）与 `StatusBarFlight`（锁屏 → 右上角状态栏）。熄屏（`KeyguardTouchHandlingInteractor.goToSleep` / 电源键）没有反向飞行；锁屏时钟在熄屏时直接出现/消失。需要新增**熄屏飞行**：从桌面 `CosClockView` 或当前应用状态栏时钟位置，飞回锁屏时钟目标位置，并与熄屏/Doze 时序对齐。

### 1.7 着色强度不可分面调节

`glass.json` 只有全局 `tint`/`innerTint`、`blendStrength` 与 4 个 surface override；没有独立的「着色强度」字段，也没有把所有面（通知、媒体、搜索、抽屉、时钟、音量、电源等）的覆盖暴露到设置 UI。

---

## 2. v3 架构

### 2.1 时钟：真实场景字形玻璃（核心）

**目标**：时钟字形本身是玻璃，采样的是**真实合成背景**，不是壁纸位图；AOD/解锁/滑动/飞回动画与玻璃同帧。

**方案：专用 SDF `SurfaceControl` + `SAMPLE_BEHIND` + 2-child mask**

```
时钟 View（保留 120fps 动画，内容绘制到 mask）
  └─ 时钟所在窗口 SurfaceControl
       └─ PrismClockGlyphGlass 专用子层（z=-1，透明）
            buffer = 时钟字形 SDF/alpha（PrismGlyphSdf）
            postProcess = SDF 玻璃 shader, SAMPLE_BEHIND
            shader children:
              [0] inLayer  = 真实背景（SurfaceFlinger 合成，含动态壁纸/景深/应用）
              [1] mask     = 本层 buffer（字形 alpha）
            maskedGlyphMode: 消费 buffer，不绘制原始 mask
```

- 复用 `SkiaRenderEngine` 已有的 `maskedGlyphMode`（2-child SAMPLE_BEHIND）与 `PrismGlyphSdf`；旧 `PrismClockGlyphGlass` 的 SDF 层实现作为参考，但**不再隐藏时钟 View 的动画**：View 保持正常动画，只把其绘制内容作为 mask/透明度参考；专用层按 View 的 `getLocationInSurface`、`scaleX/Y`、`alpha`、`rotation` 每帧同步 `setPosition/setMatrix/setAlpha/setCrop`。
- 真实背景来源：
  - 锁屏：Keyguard/NotificationShade 窗口之下的壁纸/景深/动态壁纸（`SAMPLE_BEHIND`）。
  - 桌面：Launcher 窗口之下的壁纸（真实）；桌面图标在同窗口内，位于玻璃层之上，不会被折射——这是与「把整窗当背景」的差异，需在验收中确认时钟区域通常无图标遮挡。
  - 其他应用：锁屏时显示的是锁屏时钟，背景为壁纸/景深；应用内容在锁屏之下由 SF 合成。
- 可见性/生命周期：层是时钟 View 所在窗口的子层，窗口隐藏时自动隐藏，不会漏到锁屏；`setVisibility` 与 `PrismGlassSupport` 的 `shadeCovered/isDozing/dozeAmount/lockscreenAlpha` 统一；`dozeAmount` 只调玻璃强度，不直接清空 RenderEffect。
- 回退：若 `SurfaceControl`/2-child shader 在某设备不可用，回退到**当前壁纸位图**路径，但必须使用正确 flag（锁屏 FLAG_LOCK、桌面 FLAG_SYSTEM）且缓存失效正确；回退只作为兜底，不作为默认。
- 单所有者：锁屏（SystemUI `ClockStyle`/`CosFluidClock`）与桌面（Launcher `CosClockView`/`LockscreenClockWidget`）各自最多一个玻璃层；attach/detach 幂等；避免多时钟叠加/闪烁。

**为什么不用 `View.setRenderEffect` 采样真实背景**：HWUI 的 `content`/backdrop 只在本窗口内，跨窗口壁纸/应用不可见；`setBackdropRenderEffect` 在透明 Launcher/Keyguard 窗口也拿不到壁纸合成结果。真实场景必须走 SF `SAMPLE_BEHIND`。

**为什么不用「玻璃板 + 字形」**：用户要求的是时钟字形的液态玻璃；玻璃板会变成卡片，且不能保持字形的折射轮廓。专用 SDF 层可以保持字形，同时复用 QS 的真实背景采样。

**待验证的关键点**：
- `SurfaceControl` 子层 `z=-1` 与父窗口 buffer 的合成顺序；mask 层是否被父窗口内容覆盖；`maskedGlyphMode` 在 Android 17 的 `LayerFE`/`SkiaRenderEngine` 路径是否仍可用。
- 每帧 `setPosition/setMatrix` 与 BLAST 提交时序；AOD/解锁 Compose/View 动画的帧同步；`scale`/`alpha` 的层变换。
- 桌面窗口下的 `SAMPLE_BEHIND` 是否能拿到动态壁纸/景深；Launcher 的 window background blur 是否影响。
- 专用层在旋转/多屏/外接屏的坐标。

### 2.2 QS/通知全量覆盖与遮挡

1. **可见区域裁剪**：在 `prismSurfaceGlass` 的 `drawWithContent` 中，用 Compose canvas 的当前 clip（native clip ∩ 元素 bounds）计算 `visibleRect`；`BackgroundBlurDrawable.setBounds(visibleRect)`；不可见时 `setVisible(false)`/alpha=0。这样滚动/翻页/展开时 SF 区域随可见部分收缩，不再出现被挡住仍可见的玻璃。
2. **遮挡**：对同窗口的不透明兄弟遮挡，优先由内容覆盖；对半透明遮挡/裁切，用 `visibleRect` + 区域 alpha 保证视觉一致；必要时对 QS 页容器加显式 clip。
3. **窗口 post-process 生命周期**：`syncWindow` 在窗口 SurfaceControl 变化时重新绑定；`isBound` 失败时重试；`LaunchedEffect` + 首帧兜底；窗口重建/旋转后自动恢复。
4. **blurSetting 保护**：Region Glass 不应因 `NotificationShadeDepthController` 把 shade blur 置 0 而消失。方案：
   - QS/通知窗口在玻璃开启时保留一个最小 blur radius（例如 1–8px）并保持 `BlurSetting::Enabled`；或
   - 在 `LayerFE::prepareClientComposition` 中，当 layer 有 Region Glass post-process 时，即使 `blurSetting` 为 `BlurRegionsOnly`/`BackgroundBlurOnly` 也传递 `postProcessEffect`/`blurRegions`（需保证 RenderEngine 能取到 behind snapshot）；`Disabled`（应用启动等真正无背景）时允许隐藏玻璃。
5. **全量部件**：QS 磁贴、亮度条、媒体卡、QS 头部、页脚/电源/设置按钮、隐私/提示、通知卡（`NotificationBackgroundView`）、通知头部/媒体/大图、锁屏通知、QS 编辑/自定义面板等，统一用同一 glass modifier/helper；通知卡通过 `PrismNotificationGlass` 增加 `BackgroundBlurDrawable` 区域。
6. **性能**：仍保持每窗口 1 次快照 + 每半径 1 次模糊；元素数量增加时按半径/窗口批量；不做逐元素 `SurfaceControl`；滚动时裁剪区域不增加快照。

### 2.3 Uwu（圆形）磁贴

- `TileDefaults.circularTileColors`：玻璃开启时 `iconBackground` 改为半透明（active 0.32–0.38、inactive 0.12–0.18），`background` 保持透明；保留图标/文字对比度。
- `Tile.kt` 的 `iconCircle` 不再用不透明 `drawRect` 盖住玻璃；由 `prismQsElementGlass` 提供玻璃，icon 底只做轻着色。
- 可选：`tintStrength` 控制 icon 底的着色强度，与全局着色强度联动。
- 默认（DEFAULT）磁贴保持现有 v2 适配，不回归。

### 2.4 音量面板

- `VolumePanelSlider` 所有样式（DEFAULT/ONE_UI/MYUI/COLOR_OS）的 **track、fill、thumb 背景**接入 `prismSurfaceGlass`：
  - ColorOS：外层 `background(0x30141414)` 改为玻璃上的半透明 tint；`fillColor` 在玻璃上使用半透明/渐变，不遮死玻璃。
  - OneUI/MyUI：track/fill 加玻璃；保留原有颜色主题。
- 音量面板 **容器/根**（`VolumeDialog` 的换行/面板）加玻璃；确保面板窗口 post-process 与 slider 同窗口。
- 竖向/横向、展开/收起、拖动、按键调节、无障碍动作均验证。

### 2.5 桌面/抽屉搜索与 Recents Dock

- `PrismKyantGlass` 升级到 **160B v2 shader**（与 `PrismQsElementGlass` 同一光学公式/布局），`BackgroundBlurDrawable` 区域 + 窗口 post-process；保留 `Scope.LAUNCHER_SEARCH/RECENTS_DOCK` 的 per-scope optics。
- Home QSB（跨窗口）：继续 `BackgroundBlurDrawable` + Launcher 窗口 post-process，采样真实壁纸。
- All Apps 搜索栏（同窗口，位于 Launcher 背景/scrim 之上）：若 `setBackdropRenderEffect` 无法拿到正确背景，改用 **Launcher 窗口的 Region Glass** 或增加窗口级 backdrop 采样；不得黑底。
- 桌面搜索/抽屉/Recents Dock 三处分别截图验收；`Launcher3QuickStep` 构建。

### 2.6 熄屏时钟飞回（反向飞行）

- 复用 `CosClockUnlock` 的 `Flight`/`FluidFlight`/`StatusBarFlight` 基础设施，新增**反向**：
  - **桌面**：当前 `CosClockView` 的时钟位置/字号/颜色快照 → 锁屏时钟目标位置（`CosClockPlacer`/keyguard clock bounds）；沿解锁飞行的反向路径/弹簧；透明度/缩放连续。
  - **其他应用**：当前状态栏时钟（右上角）快照 → 锁屏时钟中心；与 `StatusBarFlight` 反向。
  - **锁屏**：若已显示锁屏时钟，则直接淡入；避免双重飞行。
- 触发：`KeyguardTouchHandlingInteractor.goToSleep` / 电源键熄屏流程；与 `ScreenOffAnimationController`/Doze 的屏幕淡出对齐；必要时短暂延迟 display off 以完成飞行（需评估功耗/时序）。
- 反向唤醒：保持现有解锁飞行；熄屏飞行与解锁飞行使用同一 snapshot/几何契约，避免两边不一致。
- 风险：熄屏是 display power 事件，动画窗口/显示可能在动画中被关闭；需要与 `DisplayPowerController`/`ScreenOffAnimationController` 对齐，先真机录屏确认时序。

### 2.7 着色强度（tintStrength）与分面调节

- `glass.json` 新增：
  - 全局 `tintStrength`（0..1，默认 0.5–0.7）；
  - 每个 surface override 增加 `tintStrength`：`qsOverride`、`notificationOverride`、`lockClockOverride`、`desktopClockOverride`、`volumePanelOverride`、`powerMenuOverride`、`launcherSearchOverride`、`drawerSearchOverride`、`recentsDockOverride`、`prismUiOverride`（若已有则补齐）。
- `PrismGlassParams`/`PrismKyantGlass.Optics`/`PrismUiGlassOptics` 增加 `tintStrength`；Region shader 的 `tintColor.a`、`innerTint.a`、HyperLight palette/blend 按 `tintStrength` 缩放；`misc`/`reserved` uniform 复用，不破坏 160B 契约。
- 设置 UI：在「液态玻璃风格与光学调节」中增加「着色强度」分面滑杆/分组（QS、通知、锁屏时钟、桌面时钟、音量、电源、搜索、抽屉、最近任务、Prism UI）；直接写 `glass.json` 并广播；可恢复默认。
- 兼容：无新字段时使用默认；旧配置不失效。

---

## 3. 文件与模块清单

| 模块 | 文件 | 改动 |
| :--- | :--- | :--- |
| 时钟 | `frameworks/base/packages/SystemUI/src/com/android/systemui/prism/PrismLiquidGlass.kt`（`PrismClockGlyphGlass`/`PrismGlassSupport`/`PrismWallpaperBackdropCache`） | 真实场景 SDF 层；AOD/可见性；回退；单所有者；去间歇 |
| 时钟 | `source/packages/apps/Launcher3/src/com/android/launcher3/glass/PrismLauncherClockGlass.kt`、`CosClockView.kt`、`LockscreenClockWidget.kt` | 桌面/锁屏覆盖层真实背景；层跟踪；FLAG 修正 |
| 时钟 | `source/packages/apps/Launcher3/quickstep/src/com/android/quickstep/cos/CosClockUnlock.kt`、`CosClockPlacer.kt` | 反向熄屏飞行；共享 Flight 几何 |
| 时钟触发 | `SystemUI/.../KeyguardTouchHandlingInteractor.kt`、`KeyguardUnlockAnimationController.kt`、`ScreenOffAnimationController` 相关 | 熄屏触发/时序 |
| QS | `PrismQsElementGlass.kt`（`prismSurfaceGlass`/`PrismWindowRegionGlass`/`PrismNotificationGlass`） | 可见裁剪、窗口生命周期、blurSetting 保护、全量部件 helper、tintStrength |
| QS | `Tile.kt`、`CommonTile.kt`、`QuickQuickSettings.kt`、媒体卡/头部/页脚/编辑页 | 圆形磁贴透明底；所有部件挂玻璃 |
| 通知 | `NotificationBackgroundView.java`、通知行/头部/媒体/大图、锁屏通知 | 卡片玻璃区域 |
| 音量 | `VolumePanelSlider.kt`、`VolumeDialog`/面板根 | 全样式 track/fill/容器 |
| Launcher | `PrismKyantGlass.kt`、`SearchBarUI.kt`、Recents Dock | 160B v2；Home QSB/All Apps/Recents |
| 设置 | `uwuSettingsExt/.../InterfaceSettingsActivity.kt` | 分面 tintStrength 滑杆/分组、默认/恢复 |
| Native | `SkiaRenderEngine.cpp`/`LayerFE`/`BlurFilter` | 2-child mask 真实背景兼容；blurSetting 保护（如需） |
| 契约 | `SystemContracts.kt`/`PrismThemePublication`/`glass.json` | tintStrength 字段与分面 override |

---

## 4. 施工顺序

1. **时钟真实背景 POC**：单独做锁屏时钟 SDF 层，确认 `SAMPLE_BEHIND` + 2-child mask + 动态壁纸真实可见；再套桌面时钟；最后 AOD/解锁/返回动画。
2. **QS 可见裁剪/blurSetting/全量部件**：先修滚动遮挡与下部无玻璃；再逐部件接入。
3. **Uwu 圆形磁贴** + **音量全样式**。
4. **Launcher 搜索 v2**（QSB/抽屉/Recents）。
5. **熄屏飞回**（先桌面，再状态栏；录屏对齐时序）。
6. **tintStrength 分面 UI**。
7. 全量构建、成对刷机、逐面截图/性能/稳定性验收，删除测试模块。

---

## 5. 验收

### 5.1 时钟
- 锁屏：在**动态壁纸/景深壁纸**上，玻璃内看到的是实时画面（移动/景深变化时折射内容同步变化）；与壁纸位图对照可区分。
- 桌面：在壁纸 + 桌面图标场景下，时钟玻璃采样真实壁纸；移动桌面页/切换壁纸同步。
- 连续 100 次亮灭/解锁/滑动，玻璃不丢失、不重影、不错位；AOD ↔ 锁屏 ↔ 解锁飞行逐帧录屏。
- 间歇性：冷启动、切换时钟样式、切换深浅色、换壁纸后各 20 次。

### 5.2 QS/通知
- 滚动/翻页/展开/收起：被遮挡区域无残留玻璃；下部磁贴、页脚、媒体卡、通知卡均有玻璃。
- 亮度拖动、应用启动、解锁过程中玻璃不消失；blur=0 场景有降级策略。
- 所有可见部件截图；通知面板展开/收起/滚动。

### 5.3 Uwu/音量/搜索
- Uwu 圆形：icon 底半透明、玻璃可见、active/inactive 对比可读。
- 音量：DEFAULT/ONE_UI/MYUI/COLOR_OS 四种样式，横/竖、拖动、按键、展开/收起。
- 桌面 QSB、抽屉搜索、Recents Dock：无黑底、真实背景、v2 折射/色散。

### 5.4 熄屏飞行
- 桌面熄屏、应用中熄屏、锁屏直接熄屏三种路径录屏；时钟从当前位置滑回锁屏；唤醒反向。
- 与电源键/自动熄屏/双击熄屏/口袋模式一致性。

### 5.5 着色强度
- 每个分面单独拉到 0/50/100%，实时生效；恢复默认；重启/换主题保持。

### 5.6 性能/稳定性
- QS/时钟/通知/音量场景 `gfxinfo` + 录屏；玻璃新增开销 ≤ 当前 QS 水平；无逐元素快照/额外层；无 crash/ANR/AVC；关闭无残留。

---

## 6. 风险与回退

| 风险 | 处理 |
| :--- | :--- |
| SF 子层 + 2-child mask 在 Android 17 失效/错位 | 先 POC；保留壁纸位图回退；不改坏现有锁屏动画 |
| 熄屏飞行与 display off 时序冲突 | 先录屏验证；失败则不延迟熄屏，改为仅在解锁方向保留 |
| Region 裁剪后玻璃形状/圆角变化 | 可见矩形裁剪 + 保持圆角；滚动中可接受部分形状；严格截图对照 |
| blurSetting 修改影响其它窗口模糊 | 只对带 Region Glass 的 layer 生效；A/B 回归系统模糊 |
| 全量部件增加区域导致性能下降 | 按窗口/半径复用；限制区域数；实测 120Hz |
| tintStrength 破坏旧配置 | 缺省值 + 向后兼容解析 |

---

## 7. 当前设备/构建状态（施工起点）

- v2 已把新 SF `601c7d…` 与新 SystemUI `0bf7cf…` 成对刷入 system/system_ext；KSU 测试模块已删除；`/data` 为 `nosuid`；`vbmeta Flags: 3`。
- 当前设备上的 SystemUI 为 perf 热推版（`be028a…`，移除前景 RuntimeShader 描边），`uwuSettingsExt` 为旧版；`glass.json` 当前不存在，SystemUI 走 HyperLight 默认值。
- `m systemimage systemextimage` 官方全量构建曾因主机负载/环境停在 17%，已停止；`SystemUI` + `uwuSettingsExt` 单独构建成功。v3 完成后用同一批源码重新全量构建并成对刷入。
- 旧镜像备份：`backups/glass-test-20261208/system-20261207-1856.img`、`system_ext-20261207-2323.img`；测试模块备份在设备 `/data/local/tmp/aurora_sf_test_backup`。

---

## 8. 参考

- v2 Region Glass / HyperLight / Kyant0：[20261207-liquid-glass-region-glass-v2.md](20261207-liquid-glass-region-glass-v2.md)
- Kyant0 光学内核（Apache-2.0）：`reference/upstreams/backdrop`
- 现有时钟解锁飞行：`source/packages/apps/Launcher3/quickstep/src/com/android/quickstep/cos/CosClockUnlock.kt`
- 现有真实背景 Region Glass：`PrismQsElementGlass.kt` / `SkiaRenderEngine.cpp`

---

## 9. 施工进度（滚动更新）

### 2026-12-08 03:00 锁屏时钟真实背景 POC

- **已改**：`PrismClockGlyphGlass` 从 `View.setRenderEffect` + 壁纸位图，改为 **SurfaceControl 子层（z=1）+ `SAMPLE_BEHIND` + 字形 mask + 2-child 玻璃 shader**；子层 buffer 由时钟 View 逐帧绘制为 mask，layer 的 position/matrix/crop/alpha 每帧同步；`PrismGlassSupport` 的 `renderView`/`renderCustomGlyphs`/doze/shade 接口保持。
- **已验证**：SystemUI 编译通过并热推（`bb0777…`），锁屏截图 `v3-lock-clock-real-layer-poc.jpg` 显示真实锁屏壁纸（山景）透入时钟字形；当前锁屏使用 `ClockStyle` 自定义 style 45（日志 `ClockStyle attached style=45`）。
- **待确认**：`dumpsys SurfaceFlinger --list` 未出现 `PrismClockGlyphGlass` 层，需确认是 `ClockStyle` 自带空心玻璃样式，还是新层 `ensureLayer/applyLayer` 失败；已加入 `PrismClockGlyphGlass` 诊断日志并重新编译，下一轮看 logcat。
- **下一步**：① 用 logcat 确认锁屏层路径并修复；② 把同样 SDF 层移植到 Launcher `PrismLauncherClockGlass`（桌面时钟/锁屏覆盖层，当前仍是 `FLAG_SYSTEM` 壁纸位图）；③ AOD/解锁/滑动逐帧验证；④ 再进入 QS/通知、圆形磁贴、音量、搜索、熄屏飞回、分面着色。

### 2026-12-08 03:30 锁屏层确认生效

- 重启清除旧热推堆叠 bind mount 后，干净热推 `047ad9…`；`dumpsys SurfaceFlinger --list` 出现：
  - `RequestedLayerState{PrismClockGlyphGlass#149 parentId=146 z=1}`
  - `RequestedLayerState{[BBQ] PrismClockGlyphGlass#149#150 parentId=149}`
- logcat：`PrismClockGlyphGlass: layer active strength=1.0 loc=46,93 scale=1.0,1.0`（每帧刷新）；截图 `v3-lock-clock-layer-active.jpg` 为真实锁屏山景透入字形。
- 前一次「没有层」的原因是旧热推 `mount --bind` 在 `/system_ext/.../SystemUI.apk` / `oat` 上堆叠，target 仍是旧 `bb0777…`，新 APK 未生效；已记录到 `docs/TROUBLESHOOTING.md`。
- 剩余：AOD（当前 doze 时隐藏为普通时钟，需改为保留玻璃）、Launcher 桌面时钟/锁屏覆盖层、逐帧性能；随后 QS/通知等。

### 2026-12-08 03:35 Launcher 桌面时钟真实层

- `PrismLauncherClockGlass` 从 `View.setRenderEffect` + `FLAG_SYSTEM` 壁纸位图，改为同样的 **SurfaceControl 子层（z=1）+ `SAMPLE_BEHIND` + 字形/图像 mask + 2-child shader**；`CosClockView` 在层生效时跳过自身 digits 绘制（日期仍由宿主绘制），`LockscreenClockWidget.FaceView` 在层生效时跳过 image 绘制。
- 编译 `Launcher3QuickStep` 通过，热推 `6cd90f…`；SF 出现 `PrismLauncherClockGlass#168 parentId=167 z=1` + `[BBQ]`；截图 `v3-home-clock-launcher-layer.jpg` 为桌面时钟采样真实桌面场景（山景壁纸与桌面内容）。
- 剩余：AOD 保留玻璃（当前 doze 会隐藏层）、Launcher 锁屏覆盖层/解锁飞行逐帧、性能；随后 QS/通知全量、圆形磁贴、音量、搜索、熄屏飞回、分面着色。

### 2026-12-08 03:46 AOD 现状

- 已把 `PrismClockGlyphGlass` 的 doze 强度从 `1-dozé` 改为 `1-0.42*dozé`（保留玻璃），编译并热推 `8754be…`。
- 实际 AOD（`mWakefulness=Dozing`）截图 `v3-aod-plain-no-layer.jpg` 仍是普通灰色 "03" 时钟：`SurfaceFlinger --list` 无 `PrismClockGlyphGlass`，logcat 无 `renderView`，说明 doze 路径根本没有把玻璃支持层挂上（不是强度问题）。
- 下一轮：给 `PrismGlassSupport.attachToClock` / `renderFluidClockGlyphs` / `setLockscreenVisibility` 增加 doze 诊断，确认 AOD 用的是 `ClockStyle` 还是 `CosFluidClock`，并让 AOD 复用同一真实场景层；同时处理 `shadeCovered`/`fluidOwnsLockClock` 在 AOD 下的状态。

### 2026-12-08 03:55 AOD 支持层诊断

- 给 `PrismGlassSupport.setLockscreenAlpha/setLockscreenVisibility/renderFluidClockGlyphs/attachToClock/detach` 加诊断日志并热推 `7821…`；AOD（`mWakefulness=Dozing`）下 logcat **完全没有** 这些日志，SF 也无 `PrismClockGlyphGlass`，说明 AOD 的时钟根本没有走 `PrismGlassSupport`/`ClockStyle`/`CosFluidClock` 路径，而是独立的 AOD 时钟视图（截图 `v3-aod-diag-no-support.jpg`，普通灰色 "03"）。
- 下一轮：定位 AOD 时钟的宿主（`AuroraAOD`/`Doze`/`KeyguardClockSwitch`/`ClockStyle` AOD 分支），在 AOD 的 `onDraw/preDraw` 里调用同一 `PrismClockGlyphGlass`（或 `PrismLauncherClockGlass`）真实层，并复用 `SAMPLE_BEHIND`。
- 锁屏/桌面真实层不受影响，仍正常工作。

### 2026-12-08 04:15 QS/圆形/音量源码修复（待随构建生效）

- **QS 遮挡/滚动**：`prismSurfaceGlass` 现在将 `BackgroundBlurDrawable` 的 region 与 Compose 当前 clip 求交（native clip 反变换到元素局部），只保留可见矩形；不可见时隐藏。滚动/翻页/展开时 SF 不再画出被挡住区域的玻璃。
- **Uwu 圆形磁贴**：`TileDefaults.circularTileColors` 在玻璃开启时把 icon 底改为半透明（active `primary` 0.34、inactive `surfaceEffect2` 0.18），不再用不透明主题色盖住玻璃。
- **音量全样式**：`VolumePanelSlider` 的 pill track 对所有样式都接 `prismSurfaceGlass`（原 OneUI/MyUI/Cos 被排除）；ColorOS 填充改为 0.58 alpha 的玻璃着色，不再遮死玻璃。
- 全量 `systemimage systemextimage` 仍占用 `out/.lock`；以上改动将在下一次 SystemUI/Launcher/官方镜像构建后真机验收。AOD 的 `forHome`/`isInteractive` 修复也已在 04:10 全量构建启动前落盘。
- 待办：Launcher `PrismKyantGlass` 160B v2（搜索）、通知/QS 其余部件、熄屏飞回、分面 tintStrength、AOD 层验证、成对刷机。

### 2026-12-08 04:18 Launcher 搜索 160B v2

- `PrismKyantGlass.syncWindowRegionShader` 的 region uniform 从 112B 扩到 **160B**：保留原有 7 个 float4（regionRect/regionMeta/optics/lightSat/tintColor/hlCore/hlBorder），尾部补 `innerTint/misc/reserved` 共 48 字节零填充。
- 这样 `SkiaRenderEngine` 会走 >=160B 的 v2 per-region AGSL 折射路径，而不是 112B 的纯模糊降级；Home QSB / All Apps / Recents Dock 共用同一窗口 post-process。
- 待构建（Launcher3QuickStep）后验证三处搜索玻璃；全量构建仍占用 `out/.lock`。

### 2026-12-08 15:28 用户补充：QS 玻璃间歇性

- 用户反馈：QS 的液态玻璃**有的时候有、有的时候没有**。已记录，作为 QS 线条的已知问题。
- 优先顺序调整：**先修时钟系列**（AOD 层、锁屏/桌面时钟间歇、动画），QS 间歇性与音量/搜索后置。
- 真机通道：cerro 的 `frp-fit.com:17090` 当前 Connection refused（frpc 未运行）；OnePlus 12 的 `192.168.0.18:5555` 仍在线（`frp-oil.com:13305` 隧道 29260074 正常）。需检查 cerro 的模块/frpc 或重启。
