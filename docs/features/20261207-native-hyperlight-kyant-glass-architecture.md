# AuroraAOSP ROM 原生 HyperLight & Kyant0 双风格液态玻璃架构设计

> 日期：2026-12-07
> 适用基线：AuroraAOSP（Android 17 / `uwuAOSP 17.0.184` / `cerro`）
> 参考上游：`reference/upstreams/backdrop`（Kyant0 AndroidLiquidGlass）、`reference/upstreams/hyperlight`（HyperLight 柔光/液态玻璃）

---

## 1. 背景与根因

上一版在 SystemUI QS 磁贴、亮度条、音量条、电源菜单中使用了「每元素独立创建 `SurfaceControl` `EffectLayer(SAMPLE_BEHIND)`」，在锁屏/桌面时钟使用了「外部 `SurfaceControl` 覆盖并把原时钟 `alpha = 0`」，实机暴露出四个致命结构缺陷：

1. **性能卡死**：一个 QS 页面同时存在 12~20 个独立 `SAMPLE_BEHIND` 图层，迫使 `SkiaRenderEngine` 每帧（120Hz）执行 15~20 次全屏 `makeImageSnapshot()` + 独立模糊 + 7 采样色散 AGSL，直接打满 GPU 带宽导致手机卡死。
2. **错位与锁屏漏出**：外部 `SurfaceControl` 依靠 UI 线程手动换算坐标，与窗口动画差帧导致错位；且 `QSFragmentCompose` 寄宿在 `NotificationShadeWindowView` 内，状态切换时独立图层会漏显在锁屏上。
3. **锁屏时钟熄屏/亮屏动画与液态玻璃互斥**：外部 `SurfaceControl` 覆盖原 View 时，原 View 的 AOD ↔ Lockscreen 过渡动画被遮挡（有玻璃没动画）；为动画退让隐藏外部图层时又丢失液态玻璃（有动画没玻璃）。
4. **风格单一**：仅支持 Kyant0 单一参数集，未支持 HyperLight 风格（柔光强度、亮度、反射、方向光、内部着色、烧灼、描边厚度/动态描边等完整可调参数）。

---

## 2. 总体架构：ROM 原生 HyperLight 架构（零额外 `SurfaceControl`）

结合 HyperLight 的核心思想（「单次背景采样 + 效果与 View 原生绑定」）与自研 ROM 的底层源码能力，整套液态玻璃拆分为两条**零额外 `SurfaceControl`、120Hz 原生满帧**的渲染管线：

### 2.1 窗口区域类元素（QS 磁贴、亮度条、音量条、电源菜单、通知卡片、桌面/抽屉搜索栏）
**管线：`BackgroundBlurDrawable`（HWUI 原生）→ `ViewRootImpl.dispatchBlurRegions` → `SkiaRenderEngine` 单 Pass Region Glass**

1. **零额外 `SurfaceControl`**：每个需要液态玻璃的 View / Compose 元素只创建一个系统原生 `BackgroundBlurDrawable`（由 `ViewRootImpl.createBackgroundBlurDrawable()` 托管），在 `drawBehind` 中挖出透明通道并由 HWUI RenderThread 的 `RenderNode.PositionUpdateListener` 逐帧原子上报精确屏幕坐标（`frameNumber` 严格同步）。
2. **绝不漏出、绝不错位**：当 QS 收起、不可见或 `alpha == 0` 时，`BackgroundBlurDrawable.isVisible() == false` 或 `positionLost(frameNumber)` 自动将该区域从当前帧 `BlurRegion[]` 移除，数学上不可能漏到锁屏或产生错位。
3. **每帧仅 1 次全屏背景快照**：在 `source/frameworks/native/libs/renderengine/skia/SkiaRenderEngine.cpp` 中扩展 `layer.blurRegions` 渲染路径：
   - 窗口根 `SurfaceControl` 通过现有 `setPostProcess(windowSc, token, uniforms, SAMPLE_BEHIND)` 声明 **Region Glass 模式**（通过 112-byte uniform 缓冲首字节 `magic == 170184.0f` 识别，**零 AIDL/SurfaceFlinger ABI 破坏**）。
   - `layerSamplesBehind()`：当处于 Region Glass 模式且 `layer.blurRegions.empty() && layer.backgroundBlurRadius == 0` 时返回 `false`，闲置时 **0 GPU 开销、保持 HWC 硬件叠加**。
   - 当 `layer.blurRegions` 非空时，`SkiaRenderEngine` 仍只拍 **1 次** `blurInput = activeSurface->makeImageSnapshot()`、按唯一半径跑 **1 次** 降采样 `KawaseBlur`，然后在 `for (const BlurRegion& region : regions)` 循环内直接将每个 `region` 的 `regionRect(left, top, w, h)` 与 `regionMeta(cornerRadius, alpha, blurRadius, styleMode)` 写入 uniform，执行 **Kyant0 或 HyperLight AGSL Shader** 绘制圆角矩形。
   - 若窗口同时设置了 `layer.backgroundBlurRadius > 0`（如 25% 强度的 QS 全局背景模糊），`backgroundBlurRadius` 依然照常走原有模糊，与前景各个 `BlurRegion` 液态玻璃完美分层、互不干扰！

### 2.2 字形类元素（锁屏全 94 款自定义时钟 + 原生时钟 + 桌面时钟小组件 + 解锁飞行）
**管线：原生 `View.setRenderEffect(RuntimeShader)` GPU 实时字形液态玻璃 + 共享壁纸 `BitmapShader`**

1. **彻底移除外部 `SurfaceControl` 覆盖层**：不再隐藏 `clockView`（永不设置 `clockView.alpha = 0f`），不再在 CPU 烘烤静态 SDF 位图。
2. **120fps 动画与液态玻璃 100% 统一**：
   - 将 `CLOCK_GLASS_SHADER` 通过 `View.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"))` 直接挂在时钟 View 本身。
   - `content` 输入即时钟 View **实时绘制的 120fps 动画帧**（含 AOD ↔ 锁屏字重/位置/透明度过渡、94 款 PenguinOS 自定义布局、桌面 `CosClockView`/`FaceView`、解锁 `FluidFlight`/`FaceFlight`/`StatusBarFlight`）。
   - `backdrop` 输入为一份轻量级缓存的壁纸 `BitmapShader`（仅在壁纸变更时刷新，经 0.5x 降采样与轻微高斯模糊，零逐帧截屏开销），通过 `viewOriginInScreen` 与屏幕坐标实时对齐。
   - Shader 内部直接对 `content.eval(coord).a` 做 **4-tap GPU Sobel 梯度** 计算字形边缘法线，实时执行 **Kyant0 折射+色散+高光** 或 **HyperLight 柔光+亮度+反射+内部着色+烧灼+动态描边**，同时保留并融入时钟自身的原始颜色（`glyph.rgb / max(glyph.a, 0.001)`）。
   - AOD 过渡期间通过 `dozeAmount` 在 Shader 内部将玻璃强度按 `1.0 - dozeAmount` 平滑插值：亮屏/熄屏瞬间零闪烁、零跳变、动画与液态玻璃丝滑共存！

---

## 3. 双风格光学模型与 Prism 高自由度契约（`glass.json` / `SystemGlassSpec`）

在 `vendor/auroraos/prism-engine/prism-runtime/.../SystemContracts.kt`、`PrismLiquidGlass.kt`、`PrismKyantGlass.kt`、`PrismComposeGlass.kt` 中统一扩展 `glass.json` 字段（100% 向后兼容旧配置）：

| 字段 | 类型 | 默认值 | 说明 |
| :--- | :--- | :--- | :--- |
| `style` | `"kyant" \| "hyperlight"` | `"kyant"` | 液态玻璃风格切换（支持全局及各子表面独立覆盖） |
| `blurRadiusDp` | Float | `10.0` | 模糊半径（dp） |
| `refraction` | Float | `0.48` | 折射强度（0..1，负向内折射） |
| `refractionHeightDp` | Float | `24.0` | 折射边缘厚度（4..64 dp） |
| `depthEffect` | Float | `0.85` | 景深/径向曲率（0..1） |
| `chromatic` | Float | `0.12` | 色散强度（0..0.5） |
| `edgeHighlight` | Float | `0.50` | Kyant0 边缘高光 / 描边强度（0..1） |
| `saturation` | Float | `1.35` | 饱和度（0.5..2.0） |
| `lightAngleDeg` | Float | `45.0` | 方向光角度（0..360°） |
| `cornerRadiusDp` | Float | `28.0` | 默认圆角（dp） |
| `tint` | String? | `null` | 外部/基础混色 `#AARRGGBB` |
| **HyperLight 专属可调参数** | | | |
| `softGlow` | Float | `0.38` | 柔光强度（0..1，柔和漫反射光晕） |
| `brightness` | Float | `1.06` | 亮度倍率（0.6..1.6） |
| `reflection` | Float | `0.32` | 反射强度（0..1，环境镜面反射梯度） |
| `directionalLight` | Float | `0.45` | 方向光强度（0..1） |
| `innerTint` | String? | `null` | 内部着色（`#AARRGGBB`，与基础着色分离） |
| `burn` | Float | `0.18` | 烧灼 / 高光提亮混合（0..1，类似 ColorBurn/Plus 层次感） |
| `borderThicknessDp` | Float | `0.85` | 描边厚度（0.25..2.5 dp，对应 HyperLight 小/中/大档） |
| `dynamicBorder` | Boolean | `true` | 动态描边（随光向角产生非均匀菲涅尔高光描边） |

### 112-Byte Region Glass Uniform 布局（28 × float32）
- `float4 regionRect` (`0..3`): 窗口传递时 `x = 170184.0f`（Magic）；`SkiaRenderEngine` 逐区域覆写为 `(left, top, width, height)`
- `float4 regionMeta` (`4..7`): `SkiaRenderEngine` 逐区域覆写为 `(cornerRadiusPx, alpha, blurRadiusPx, styleMode)`（`0.0 = kyant`, `1.0 = hyperlight`）
- `float4 optics` (`8..11`): `(refractionAmountPx, refractionHeightPx, depthEffect, chromatic)`
- `float4 lightSat` (`12..15`): `(cos(angle), sin(angle), saturation, brightness)`
- `float4 tintColor` (`16..19`): `(tintR, tintG, tintB, tintA)`
- `float4 hlCore` (`20..23`): `(softGlow, reflection, directionalLight, burn)`
- `float4 hlBorder` (`24..27`): `(edgeHighlight, borderThicknessPx, dynamicBorder ? 1.0 : 0.0, innerTintAlpha)`（`innerTint` RGB 复用或由 `tintColor` 混合）

---

## 4. 涉及文件与模块清单

1. **Native RenderEngine（单 Pass Region Glass 核心）**：
   - `source/frameworks/native/libs/renderengine/skia/SkiaRenderEngine.cpp`
2. **SystemUI（QS / 音量 / 电源 / 通知 / 锁屏时钟）**：
   - `source/frameworks/base/packages/SystemUI/src/com/android/systemui/prism/PrismLiquidGlass.kt`（扩展双风格配置、移除外部时钟 `SurfaceControl` 覆盖、新增 GPU `RenderEffect` 锁屏时钟玻璃 + 共享壁纸 `BitmapShader`）
   - `source/frameworks/base/packages/SystemUI/src/com/android/systemui/prism/PrismQsElementGlass.kt`（彻底移除每元素 `SurfaceControl`，改用 `BackgroundBlurDrawable` + 窗口级 Region Glass Shader 注册 + Kyant/HyperLight 双风格）
   - `source/frameworks/base/packages/SystemUI/src/com/android/systemui/qs/composefragment/QSFragmentCompose.kt`（保留 `LocalSystemUiGlassVisible` / `LocalSystemUiGlassAlpha`）
3. **Launcher3（桌面搜索 / 抽屉搜索 / 桌面时钟 / 解锁飞行）**：
   - `source/packages/apps/Launcher3/src/com/android/launcher3/glass/PrismKyantGlass.kt`（接入双风格配置与 `BackgroundBlurDrawable` 零错位 Region Glass）
   - `source/packages/apps/Launcher3/src/com/android/launcher3/glass/PrismLauncherClockGlass.kt`（改用原生 `View.setRenderEffect` + 缓存桌面壁纸 `BitmapShader`，零 `SurfaceControl`、零错位）
   - `source/packages/apps/Launcher3/src/com/android/launcher3/cos/CosClockView.kt`、`LockscreenClockWidget.kt`、`CosClockUnlock.kt`（接入原生 `RenderEffect` 同步绘制，彻底解决桌面时钟和解锁飞行玻璃错位/消失）
4. **Prism Engine & 设置 UI（双风格选择 + HyperLight 调参）**：
   - `vendor/auroraos/prism-engine/prism-runtime/src/main/kotlin/org/prismengine/runtime/SystemContracts.kt`
   - `vendor/auroraos/prism-engine/prism-core/src/main/kotlin/org/prismengine/core/PrismComposeGlass.kt`（同步修复 `sign(coord)` 黑线并支持双风格）
   - `source/packages/apps/uwuSettingsExt/src/org/uwuaosp/settingsext/interfaceui/InterfaceSettingsActivity.kt`（新增「液态玻璃风格（Kyant / HyperLight）」与完整 HyperLight 参数调节面板，直接写入 `/data/system/prism/active/glass.json` 并实时广播生效）

---

## 5. 验证计划

1. 静态检查：`SkiaRenderEngine.cpp` 语法/类型、`SystemUI`/`Launcher3`/`uwuSettingsExt`/`prism-engine` 全部引用与签名核对，确认零 `sign(coord)`、零每磁贴 `SurfaceControl`。
2. 编译验证（待用户确认后编译）：`librenderengine`、`SystemUI`、`Launcher3QuickStep`、`uwuSettingsExt` / OTA。
3. 真机验证（`cerro`）：
   - QS 拉开/收起 120Hz 流畅度、锁屏不漏出、不错位；
   - 锁屏 ↔ AOD 亮屏/熄屏动画与液态玻璃同步；
   - 桌面时钟与解锁飞行（含无时钟页缩飞状态栏）不错位、不消失；
   - 切换 Kyant / HyperLight 风格及实时调节 HyperLight 各项参数即时生效。

> **2026-12-07 23:55 审计更新**：本文的 Region Glass 方案在真机上暴露「整窗全屏摩尔纹 / 无模糊」。已证实设备刷入的 `surfaceflinger`（16:40 构建）不含 Region Glass magic 常量，而 SystemUI（23:23）已带新代码；完整根因、修复与验收单见 [液态玻璃 v2](20261207-liquid-glass-region-glass-v2.md)。
