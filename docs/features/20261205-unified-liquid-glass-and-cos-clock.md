# 全系统统一 Kyant0 液态玻璃 + 锁屏字形玻璃 + 仿 ColorOS 连贯时钟动画（Prism 全权控制）

> 日期：2026-12-05
> 状态：设计拆解完成 / 实施中（最终编译与真机验收待完成）
> 关联 GOAL：[GOAL-20261205-unified-glass-and-cos-clock.md](../GOAL-20261205-unified-glass-and-cos-clock.md)
> 历史基准：[20261203-prism-lockscreen-glass-depth.md](20261203-prism-lockscreen-glass-depth.md)、[20261204-lockscreen-audit.md](20261204-lockscreen-audit.md)

---

## 1. 目标与核心原则

1. **全系统统一 Kyant0 真液态玻璃**：
   - 底层光学内核统一采用 **Kyant0/AndroidLiquidGlass（Apache-2.0）** 路线：受控高斯背景模糊 + 连续凸透镜折射 + 7 波段光谱色散 + 方向性 Fresnel 边光 + 微染色与饱和度增强。
   - 彻底清理全系统中的“假液态玻璃”（半透明底 + 1dp 白边框）与私自写死的简化版 shader，使跨窗口表面与窗口内表面呈现统一光学材质。
2. **锁屏时钟只做“字形液态玻璃”，严禁背板**：
   - 彻底移除把时钟包起来的圆角矩形背板。
   - 锁屏时钟数字字形本身成为液态玻璃：笔画内部折射并轻微模糊后方动态壁纸，笔画边缘沿字形梯度呈现折射、7 波段色散与方向性 Fresnel 高光，字外完全透明。
3. **移植 PenguinOS 仿 ColorOS 完全连贯时钟动画**：
   - 从 `reference/upstreams/penguin`（Apache-2.0）完整移植 `FluidDigits` + `LockscreenClockFace` + `CosFluidClockFace` + `HomeClockRenderer` + Launcher 侧 `CosClockView` / `LockscreenClockWidget` / `CosClockPlacer` / `CosClockUnlock`。
   - 锁屏上滑跟手形变（位置、字号、拉伸高度连续插值）→ 解锁瞬间通过 `ILauncherUnlockAnimationController` 无缝交接给 Launcher → 弹簧飞入桌面时钟落点（支持 FluidDigits 与任意自定义/默认时钟）。
4. **Prism 引擎全权控制与高度自定义**：
   - 虽然液态玻璃在视觉上作为全局统一光学材质（特例），但其**开关、全局光学参数、分区域覆写、连贯时钟动画物理参数（响应时间、阻尼、跟手比、拉伸范围、字形玻璃开关）**全部纳入 Prism 契约（`system.glass.v1`、`system.motion.v1`），主题包与用户均可高自由度控制并热重载。
   - 调参界面先接入现有 `Prism Studio`（当前定位为预览、调参、安装与主题管理）；后续单独立项面向主题开发者的 Prism 主题开发工具与 Skill。

---

## 2. 模块拆解与源码改造清单

### 模块 A：RenderEngine 模糊链路修复 + 字形遮罩 `SAMPLE_BEHIND`

**目标文件**：`source/frameworks/native/libs/renderengine/skia/SkiaRenderEngine.cpp`

1. **修复模糊被 `kSrc` 覆盖的 Bug（L1145-L1243）**：
   - 现状：当一个 `LayerSettings` 同时设 `backgroundBlurRadius > 0` 与 `postProcessTarget == SampleTarget::Behind` 时，`drawBlurRegion` 先画到画布，随后 `postProcessEffect` 却从**未模糊的 `blurInput`** 采样，并用 `SkBlendMode::kSrc` 直接覆盖整个区域，导致后方模糊完全丢失。
   - 修复：当 `postProcessTarget == SampleTarget::Behind && postProcessEffect != nullptr` 且 `backgroundBlurRadius > 0` 时：
     - 正常生成 `temporaryBlurredImage` 并用 `drawBlurRegion` 画到 `activeSurface`（保持与 SurfaceFlinger 既有缩放/边界/cross-fade 逻辑 100% 一致）；
     - 随后调用 `activeSurface->makeImageSnapshot()` 取得已经完成高质量高斯模糊的画布快照作为 `postProcessInput`，再交给 `postProcessEffect` 采样。
     - 结果：硬件高斯模糊真正成为 Kyant0 AGSL 透镜的输入，既保留了原生高质量模糊，又避免在 AGSL 里做低质 8-tap 模糊。

2. **支持带 Buffer（字形 Alpha 遮罩）的层执行 `SAMPLE_BEHIND`**：
   - 现状：`SkiaRenderEngine.cpp` 在 `postProcessTarget == SampleTarget::Behind` 分支只传 1 个 `inputShader`（背景图），且 `kSrc` 覆盖整个矩形；对于有 `buffer` 的层，后续正常 buffer 绘制会直接盖在 postProcess 上。
   - 修复：
     - 当层同时具备 `postProcessTarget == SampleTarget::Behind`、`postProcessEffect`、且 `layer.source.buffer.buffer != nullptr` 时：
       - 若 `postProcessEffect->children().size() >= 2`（双输入 shader：`inLayer` + `inMask`）：
         - 将后景 `postProcessInput` 作为 child[0]，将当前层 buffer（经 `bufferTransform` 与目标 `bounds` 映射后的 SkShader）作为 child[1] 传给 `postProcessEffect->makeShader(uniforms, children, 2)`；
         - 使用 `SkBlendMode::kSrcOver` 绘制（shader 输出预乘 alpha：字外 alpha=0 完全透明、字内按字形 alpha 遮罩混合玻璃光学结果），并跳过对该层 buffer 的常规不透明绘制（避免白色字形覆盖玻璃）。
       - 这样**任意动态壁纸（含视频壁纸、AliveWallpaper）、任意字体/表盘（FlexClock、FluidDigits、Penguin 94 款 ClockStyle）**都可以零延迟、实时获得真正的字形液态玻璃效果，**完全无背板**。

---

### 模块 B：Prism 协议扩展（`system.glass.v1` + `system.motion.v1` 连贯时钟参数）

**目标文件**：
- `source/external/aurora-prism-engine/prism-runtime/src/main/kotlin/org/prismengine/runtime/SystemContracts.kt`
- `source/external/aurora-prism-studio/prism-system-bridge/src/main/kotlin/org/prismengine/bridge/PrismSystemBridge.kt`

1. **`SystemGlassSpec`（向后兼容旧 JSON）**：
   - 全局光学参数：
     - `enabled: Boolean = true`
     - `refraction: Float = 0.36f`（0..1）
     - `refractionHeightDp: Float = 24f`（4..64）
     - `depthEffect: Float = 0.28f`（0..1）
     - `blurRadiusDp: Float = 12f`（0..48）
     - `edgeHighlight: Float = 0.34f`（0..1）
     - `chromatic: Float = 0.08f`（0..0.5）
     - `saturation: Float = 1.18f`（0.5..2.0）
     - `lightAngleDeg: Float = 235f`（0..360，控制 Fresnel 受光方向）
     - `cornerRadiusDp: Float = 28f`（0..48）
     - `tint: String? = null`
   - 分作用域开关与覆写（`GlassSurfaceOverride` 可单独覆写 `blurRadiusDp` / `refraction` / `edgeHighlight` / `chromatic` / `tint`）：
     - `qs: Boolean = true`（+ `qsOverride: GlassSurfaceOverride? = null`）
     - `lock: Boolean = true`（锁屏时钟**字形玻璃**开关，+ `lockClockOverride: GlassSurfaceOverride? = null`，不再允许背板）
     - `launcherSearch: Boolean = true`（+ `launcherSearchOverride`）
     - `recentsDock: Boolean = true`（+ `recentsDockOverride`）
     - `prismUi: Boolean = true`（+ `prismUiOverride`，控制 Prism 悬浮胶囊等 UI 表面）
2. **`SystemMotionSpec` 新增 `fluidClock: FluidClockMotionSpec`**：
   - `enabled: Boolean = true`（开关仿 ColorOS 连贯时钟动画）
   - `useFluidDigits: Boolean = true`（默认表盘时是否启用 FluidDigits 流体拉伸数字）
   - `followHandFactor: Float = 0.24f`（锁屏上滑跟手位移/形变比例，0..1）
   - `clockResponse: Float = 0.42f`（飞入桌面时钟的弹簧响应秒数，0.15..1.0）
   - `clockDamping: Float = 0.92f`（飞入弹簧阻尼比，0.5..1.0）
   - `iconResponse: Float = 0.40f` / `iconBounce: Float = 0.06f`（桌面图标缩放弹入参数）
   - `fadeEnd: Float = 0.33f`（锁屏其余元素淡出截止进度）
   - `largeStretch: Float = 450f` / `smallStretch: Float = 80f` / `homeStretch: Float = 330f`（FluidDigits 大/小/桌面拉伸高度）
   - `glassDigits: Boolean = true`（与 `system.glass.v1` 的 `lock` 联动：开启时锁屏时钟字形走 Kyant0 字形液态玻璃）
3. **运行时覆写机制（Prism Studio 实时调参）**：
   - `PrismSystemBridge` 增加 `writeGlassOverride(spec)` 与 `writeMotionOverride(spec)`，直接原子写入 `/data/system/prism/active/glass.json` 与 `/data/system/prism/active/motion.json`（保留 `0644` 权限），更新 generation 并发送 `org.prismengine.action.THEME_CHANGED` 广播，SystemUI / Launcher3 / Prism App 实时热重载生效，无需重启。

---

### 模块 C：全系统 Kyant0 真液态玻璃统一收口

1. **SystemUI 跨窗口玻璃 + 锁屏字形玻璃**：
   - `source/frameworks/base/packages/SystemUI/src/com/android/systemui/prism/PrismLiquidGlass.kt`：
     - 解析扩展后的 `PrismGlassParams`（含 `refractionHeightDp`、`depthEffect`、`saturation`、`lightAngleDeg`、各区域 override）。
     - **QS 玻璃**：继续走 `SurfaceControl` + `setBackgroundBlurRadius(effectiveBlurPx)` + `setPostProcess(SAMPLE_BEHIND)`（经模块 A 修复后，硬件模糊真正作为 Kyant0 AGSL 折射源）。
     - **锁屏时钟字形玻璃（`PrismClockGlyphGlass`）**：
       - **彻底删除 `resolveLockClockGlassBounds` 与圆角矩形背板**。
       - 使用独立 `SurfaceControl`（BufferStateLayer）+ `Surface`：把当前锁屏时钟（无论是 `CosFluidClockFace` 的 `FluidDigits`、AOSP `FlexClockTextView` 还是 `ClockStyle` 自定义表盘）以纯白 alpha 遮罩绘制到 Buffer（仅在时间、尺寸、手势进度或样式变化时重绘），同时给该层设置 `setBackgroundBlurRadius(effectiveBlurPx)` + `setPostProcess(GLYPH_GLASS_SHADER, uniforms, SAMPLE_BEHIND)`。
       - `GLYPH_GLASS_SHADER`（双输入 `inLayer` + `inMask`）：以 `inMask` 的 alpha 为字形遮罩，并用多半径采样 `inMask.a` 计算平滑的笔画距离与法线 `grad`，套用完整 Kyant0 凸透镜折射 + 7 波段光谱色散 + 方向性 Fresnel 边光 + 微染色；字外输出 `half4(0.0)`，实现纯字形液态玻璃、零背板！
       - 原时钟 View 在字形玻璃激活时仅隐去自身前景绘制（或 alpha=0 但保持布局与触摸），当玻璃关闭或降级不支持时立刻恢复正常绘制，保证零闪烁与安全降级。
   - **移除遗留 `AuroraShadeGlass` 分叉**：
     - `NotificationShadeDepthController.kt` 统一只走 `PrismLiquidGlass`，彻底清理旧版简化 shader。
2. **Launcher3 窗口内表面统一 Kyant0 真液态玻璃**：
   - 新增共享工具类 `source/packages/apps/Launcher3/src/com/android/launcher3/glass/PrismKyantGlass.kt`：
     - 读取 `/data/system/prism/active/glass.json`（带 mtime 缓存与 `THEME_CHANGED` 广播热重载）。
     - 使用完整 Kyant0 AGSL `RuntimeShader`（解析圆角 SDF、连续折射、7 波段色散、方向性 Fresnel 高光、饱和度与染色）并通过 `RenderEffect.createChainEffect(lensShader, RenderEffect.createBlurEffect(blurPx, blurPx, CLAMP))` 挂到 `View.setBackdropRenderEffect()`。
   - 替换 **Launcher 搜索栏**（`SearchBarUI.kt`）：删掉私自写死的 `LiquidSearchGlass` 与 `aurora_qs_glass` 孤立开关，改接 `PrismKyantGlass`（作用域 `launcherSearch`）。
   - 替换 **最近任务 Dock**（`OverviewDockView.java`）：删掉“半透明底 + 1dp 白边框”的假玻璃，改接 `PrismKyantGlass`（作用域 `recentsDock`）；关闭玻璃时干净回退实色卡片。
3. **Prism Core Compose 悬浮胶囊统一 Kyant0 真液态玻璃**：
   - `source/external/aurora-prism-engine/prism-core/src/main/kotlin/org/prismengine/core/RecipeSurface.kt`（及新增 `PrismComposeGlass.kt`）：
     - 将 `NovaFloatingCapsuleBar` 从“半透明底 + 1dp 边框”升级为读 `/data/system/prism/active/glass.json`（作用域 `prismUi`）并走 Kyant0 `RuntimeShader` + `RenderEffect.createChainEffect(..., blur)` 的真液态玻璃（通过 AndroidView/RenderNode backdrop 或 Compose `graphicsLayer` 落地，低版本/关闭时安全降级）。

---

### 模块 D：PenguinOS 仿 ColorOS 完全连贯时钟动画（接入 Prism 高自由度控制）

**上游来源**：`reference/upstreams/penguin`（Apache-2.0，保留版权头）

1. **SystemUI Shared**：
   - 新增 `source/frameworks/base/packages/SystemUI/shared/src/com/android/systemui/shared/clocks/FluidDigits.kt`（连续可拉伸几何数字绘制引擎）。
2. **SystemUI 核心与 Scene Container**：
   - 新增 `source/frameworks/base/packages/SystemUI/src/com/android/systemui/prism/LockscreenClockFace.kt`（接口 + `Handoff(bounds, fontHeight)`）。
   - 新增 `source/frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/ui/composable/clock/CosFluidClock.kt`（`CosFluidClockFace`）：
     - 去掉对 Penguin `CosFeatures` 私有设置键的硬编码，改读 **Prism `motion.json` 的 `fluidClock` 配置**（并监听 `THEME_CHANGED` 热重载）。
     - 支持 `followHandFactor`、`largeStretch`、`smallStretch`、`homeStretch` 全部由 Prism 参数驱动。
     - 当 `glass.lock` 开启时，与 `PrismClockGlyphGlass` 联动，以**字形液态玻璃**渲染流体数字（上滑拉伸形变期间字形玻璃同步跟手！）。
   - 新增 `source/frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/ui/preview/HomeClockRenderer.kt`（通过 `CustomizationProvider` 为桌面时钟组件提供实时预览与同步）。
   - 增量接入以下 A17 既有文件（不整文件覆盖）：
     - `ClockRegionElementProvider.kt`（当 `clockFace.isEnabled` 时挂载 `Placeholder`）
     - `LockscreenContent.kt`（在锁屏场景顶层挂载 `clockFace.Overlay`，上滑时按 Prism `fadeEnd` 淡出其余锁屏元素）
     - `FromLockscreenToGoneTransition.kt` & `SceneContainerTransitions.kt`（增加 `lockscreenToGoneCosTransition`）
     - `InWindowLauncherUnlockAnimationManager.kt` & `KeyguardUnlockAnimationController.kt`（解锁交接 `Handoff` 坐标与 `fontHeight` 给 Launcher，结束时回调 `onHandoffFinished()`）
     - `CustomizationProvider.kt`（处理 `HomeClockRenderer.METHOD`）
     - Dagger 绑定模块（注册 `CosFluidClockFace` 到 `LockscreenClockFace`）
3. **Launcher3 侧（桌面时钟落点与弹簧飞入）**：
   - 新增 `source/packages/apps/Launcher3/src/com/android/launcher3/cos/CosClockView.kt`（桌面流体时钟渲染，支持与 Prism `glass.json` / `motion.json` 联动）
   - 新增 `source/packages/apps/Launcher3/src/com/android/launcher3/cos/LockscreenClockWidget.kt`（自定义桌面时钟 Widget，自动对接 `HomeClockRenderer` 与 `CosClockView`）
   - 新增 `source/packages/apps/Launcher3/quickstep/src/com/android/quickstep/cos/CosClockUnlock.kt`（实现 `ILauncherUnlockAnimationController.Stub()`，去掉对 Penguin 私有 `Luminous` 的依赖，改用标准 AndroidX `SpringAnimation` 并由 Prism `motion.json` 的 `clockResponse` / `clockDamping` / `iconResponse` / `iconBounce` 驱动弹簧物理！）
   - 新增 `source/packages/apps/Launcher3/quickstep/src/com/android/quickstep/cos/CosClockPlacer.kt`（在 `QuickstepLauncher` 注册/反注册 `CosClockUnlock` 并上报桌面时钟落点 `dispatchClockState()`）
   - 增量接入 `QuickstepLauncher.java` 与 `LauncherModelModule.kt`（注册 `LockscreenClockWidget` 与 `CosClockPlacer`）。

---

### 模块 E：Prism Studio 实时调参页

**目标文件**：
- `source/external/aurora-prism-studio/prism-studio/src/main/kotlin/org/prismengine/studio/StudioActivity.kt`
- `source/external/aurora-prism-studio/prism-studio/src/main/kotlin/org/prismengine/studio/StudioModel.kt`

在 Studio 的“属性 / 调参”区域新增两个高自由度实时调参分组：
1. **液态玻璃（Kyant0）**：
   - 总开关 + 分区域开关（锁屏时钟字形 / 控制中心 QS / 桌面搜索栏 / 最近任务 Dock / Prism 界面胶囊）
   - 实时滑块：背景模糊（`0..36 dp`）、折射强度（`0..1`）、透镜厚度（`8..56 dp`）、7 波段色散（`0..0.3`）、方向高光（`0..1`）、光照角度（`0..360°`）、饱和度（`0.8..1.8`）、圆角（`0..44 dp`）
   - 预设切换（通透微雾 / 经典 iOS 26 / 浓雾柔光 / 极简关闭）与一键恢复默认
2. **连贯时钟动画（ColorOS 风格）**：
   - 开关：连贯解锁时钟动画、流体可变数字、字形液态玻璃联动
   - 实时滑块：上滑跟手比（`0..0.6`）、飞入弹簧响应（`0.2..0.8 s`）、飞入阻尼（`0.6..1.0`）、大时钟/桌面时钟拉伸高度
   - 每次调整经 `PrismSystemBridge` 原子写入 `/data/system/prism/active/{glass,motion}.json` 并发送 `THEME_CHANGED`，**立即在系统全局热生效**。

> **后续规划备忘**：当前 Studio 定位为“主题安装、预览与系统级实时调参工具”；后续另立独立项目构建面向主题开发者的 Prism 主题开发工具与专用 Skill。

---

## 3. 编译分区与产物清单

本次改动涉及以下模块与分区（全部改完后统一在独立后台进程编译，不持有长会话）：
1. `librenderengine` / `surfaceflinger`（`/system/lib64/librenderengine.so`、`/system/bin/surfaceflinger`）
2. `SystemUI`（`/system_ext/priv-app/SystemUI/SystemUI.apk`）
3. `Launcher3QuickStep` / `NexusLauncherRelease`（先核对 `cerro` 实际产品包名）
4. `AuroraPrismStudio`（Prism Studio APK）
5. 重放资产同步至 `patches/uwu/` 下对应补丁集并 `git apply --check --reverse` 校验。

---

## 4. 编译核对与真机验收记录

### 4.1 编译与产物核对（2026-12-05，全部通过）

- 编译命令：`./build/soong/bin/uni -j6 librenderengine surfaceflinger SystemUI Launcher3QuickStep AuroraPrismStudio`（独立 `systemd-run --user` 后台服务，日志 `logs/build-unified-glass-cos-clock-20261205.log`）→ **`EXIT=0`**。
- 最终产物与关键类/符号核对：
  - `/system/bin/surfaceflinger`（9.3 MB）：静态链接 `librenderengine.a`，symbols 确认包含 `BlurFilter::createBlurShader`。
  - `/system_ext/priv-app/SystemUI/SystemUI.apk`（53 MB）：DEX 确认包含 `PrismClockGlyphGlass`、`uniform shader inMask;`、`CosFluidClockFace`、`FluidDigits`、`HomeClockRenderer`、`PrismFluidClockConfig`。
  - `/system_ext/priv-app/Launcher3QuickStep/Launcher3QuickStep.apk`（23 MB）：DEX 确认包含 `PrismKyantGlass`、`CosClockUnlock`、`CosClockPlacer`、`LockscreenClockWidget`、`CosClockView`、`FluidDigits`。
  - `/system_ext/priv-app/AuroraPrismStudio/AuroraPrismStudio.apk`（6.4 MB）：DEX 确认包含 `PrismGlassCapsuleSurface`、`SystemFluidClockMotionSpec`、`GlassSurfaceOverride`、`writeActiveGlass`、`writeActiveMotion`。
- 重放补丁：`patches/uwu/unified-glass-cos-clock/` 下 `frameworks-native-renderengine.patch`、`frameworks-base-tracked.patch`、`launcher3-tracked.patch` 均通过 `git apply --check --reverse`，新增文件已归档至 `patches/uwu/unified-glass-cos-clock/files/`。

### 4.2 真机验收结果（2026-12-05，设备 `cerro` / NX721J，`320243913409`）

- 设备状态：`sys.boot_completed=1`，`surfaceflinger` / `com.android.systemui` / `com.android.launcher3` 全部稳定运行，电池温度 `30.0℃`，全流程 `adb logcat -d -b crash` **零崩溃**。
- 原产物完整备份在 `.handoff/cerro-backup-20261205/`（未触碰 `Settings.apk`）。

| 验收项 | 结果 | 实测证据 |
|---|---|---|
| RenderEngine 模糊 + 折射链路（QS） | **通过** | `evidence-20261205-qs-glass.png`：QS 面板后方可见丝滑硬件高斯模糊 + 四周 Kyant0 透镜折射与左上受光 Fresnel 高光，彻底修复模糊被 `kSrc` 覆盖的 Bug |
| 锁屏时钟纯字形液态玻璃（零背板） | **通过** | `evidence-20261205-lockscreen-glyph-glass.png`：`PrismClockGlyphGlass` 运行中，`15:08` 流体大时钟无任何圆角矩形背板，背景雪山完全不受遮挡 |
| 仿 ColorOS 连贯时钟（FluidDigits） | **锁屏与热重载通过 / 桌面落地组件待手工确认** | 锁屏 `FluidDigits` 正常显示且解锁过程零崩溃；第一屏被默认日期行占用，桌面微件「锁屏连贯时钟」需在空屏或微件选择器添加后实测飞入落地轨迹 |
| Launcher 搜索栏统一 Kyant0 真液态玻璃 | **通过** | `evidence-20261205-home-glass.png`（All Apps 搜索栏）与 `evidence-20261205-launcher-home.png`（Home 搜索栏）均为统一 Kyant0 真液态玻璃，无假边框 |
| Prism Studio「玻璃与动画」实时调参页 | **通过** | `evidence-20261205-studio-optics.png`、`evidence-20261205-studio-optics-tab.png`：页面与全部作用域开关/滑块正常呈现 |
| 全局开关关闭与热重载恢复 | **通过** | `glass.json` `enabled: true → false → true` 经 `THEME_CHANGED` 广播秒级重载（`PrismGlassConfig: loaded` 日志确认），无残留、零崩溃 |
| 最近任务 Dock 玻璃 / Prism 胶囊底栏 | **源码与编译已统一 / 待实机切入最近任务与 FloatingCapsule 主题复核** | `OverviewDockView` 与 `RecipeSurface` 均已替换为 `PrismKyantGlass` / `PrismGlassCapsuleSurface`，当前默认 MD3E 使用底部导航栏 |
