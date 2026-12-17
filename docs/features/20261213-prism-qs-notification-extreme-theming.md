# Prism 引擎极限 QS 与通知面板适配（2026-12-13）

## 1. 设计目标与架构原则

遵循 AuroraAOSP Prism 引擎的原始设计哲学（声明式 Schema + 零开销基线 + 主题内置渲染引擎 + Fail-Open 安全降级），本次将 Prism 定制能力扩展到 **SystemUI 快捷设置（QQS / QS）与通知面板（Notification Shade）**，与既有应用界面定制达到同等深度：

1. **SystemUI 无外部运行时耦合**：继续沿用 `/data/system/prism/active` 静态暂存与 `generation.txt`（500ms 轮询）+ `safe_mode.flag` 一键回退机制；当主题未配置 `system/qs_panel.json` / `system/notifications.json` 或处于安全模式时，100% 走原生 AOSP 路径，零额外开销。
2. **支持主题内置渲染引擎（Theme-Embedded AGSL Render Engine）**：
   - **窗口级真实背景折射引擎（SurfaceFlinger Region Glass）**：主题可在 `.prism/shaders/*.agsl` 内自带符合 `SkiaRenderEngine.cpp` v2 160 字节 Uniform ABI（`kPrismRegionGlassMagic = 170184.0f`）的液态玻璃 AGSL 着色器。`PrismWindowRegionGlass.syncWindow(hostView, params, customAgslSource)` 通过 `SurfaceControl.registerShader(...)` 动态注册、按 SHA-256 缓存并在编译失败时自动加入黑名单回退至内置 HyperLight 着色器，绝不崩溃或阻塞合成。
   - **卡片级表面光学引擎（Compose RuntimeShader）**：主题可通过 `renderEngine.cardSurfaceShader` 注入卡片级 AGSL 着色器（如 ColorOS 方向高光 / Windows 10 Mobile Reveal 边框），与触控坐标和按压状态实时联动。
   - **沙箱安全约束**：`PrismSystemTheme.readShaderSource()` 强制禁止路径穿越（`..`）、NUL 字节，仅允许 `.agsl/.sksl` UTF-8 文本，单文件上限 32 KiB，且必须包含 `main(`。
3. **锁屏（Keyguard）与熄屏（AOD / Doze）严格兼容**：
   - 在 `QSFragmentCompose.kt` 中，`effectiveGlassVisible` 同时受 `viewModel.isQsVisibleAndAnyShadeExpanded`、`viewModel.viewAlpha > 0.01f`、`lockscreenCompat.disableGlassOnKeyguard` 与 `surface.useRegionGlass` 四重门控。
   - 熄屏 AOD / Doze 或锁屏收起状态下，所有 `BackgroundBlurDrawable` 立即置 `alpha=0, blurRadius=0, visible=false`，且调用 `PrismWindowRegionGlass.clearWindow(hostView)` 清除窗口后处理，确保 `SkiaRenderEngine::layerSamplesBehind()` 返回 `false`（0 GPU 开销、HWC Overlay 完好、不侵占锁屏时钟/Bouncer/UDFPS）。

## 2. 两套极限示范主题

| 维度 | `win10-metro-qs`（WP10 / Win10 Mobile 操作中心） | `coloros-liquid-glass`（ColorOS 真液态玻璃控制中心） |
| --- | --- | --- |
| 布局模式 (`layoutMode`) | `win10_metro` | `coloros_liquid_glass` |
| 几何与配色 | 0dp 锐利直角瓷贴、4px 紧凑间距、纯黑底色、`#0078D7` 强调色、左侧 3dp 通知强调条 | 4 列等宽 + 17dp 间距、24dp 连续圆角；顶部双大胶囊 + 2x2 媒体卡片 + 独立竖向亮度/音量条 + 我的设备 + 三段式响铃滑块 + 4 列圆形磁贴 |
| 渲染引擎 | `metro_flat`（0 BlurRegions、0 GPU 模糊开销）+ 内置 `metro_reveal_border.agsl` | `custom_agsl` 真液态玻璃：内置 `coloros_hyperlight_glass.agsl`（SurfaceFlinger 实时背景折射 + 色散 + 方向高光）+ `coloros_card_light.agsl` |
| 交互动效 | 3D 触控倾斜（`pressTiltDeg = 5.5°`）+ 快速按压缩放 | 级联展开动效（`cascadeMotion = true`）+ 弹簧按压（`pressScale = 0.94`） |
| 通知栏适配 | 0dp 直角实色暗卡 + 1dp 细边框 + 3dp 左侧强调条（0 模糊） | 24dp 圆角真液态玻璃卡片（复用主题内置 `coloros_hyperlight_glass.agsl`） |
| 锁屏 / AOD | 全程 0 模糊；`disableGlassOnAod = true`, `disableGlassOnKeyguard = true` | 锁屏展开可用真液态玻璃；收起与 AOD 严格 0 模糊 |

## 3. 代码变更清单

### `AuroraAOSP/platform_frameworks_base` (`aurora-17.0`)
- `packages/SystemUI/src/com/android/systemui/prism/PrismSystemTheme.kt`：新增 `QsPanel`、`QsRenderEngine`、`QsTileSpec`、`QsSurfaceSpec`、`QsMotionSpec`、`QsFooterConfig`、`LockscreenCompat`、`NotificationShade` 解析与沙箱化 `readShaderSource()`。
- `packages/SystemUI/src/com/android/systemui/prism/PrismQsElementGlass.kt`：`PrismWindowRegionGlass` 支持主题内置 AGSL 动态注册/SHA-256 缓存/失败降级；新增 `Modifier.prismThemeSurfaceGlass` 与 `QsPanel.toGlassParams()`；升级 `PrismNotificationGlass` 支持 `overrideCornerRadii`、`metro_flat` 0 模糊绘制与 `coloros_glass` 主题内置玻璃着色器。
- `packages/SystemUI/src/com/android/systemui/prism/PrismQsThemeEngine.kt`：新增完整的声明式 QS 主题渲染引擎，内置零外部依赖矢量图标集 `PrismIcons`，完整实现 `win10_metro` 与 `coloros_liquid_glass` 两套极限布局与交互。
- `packages/SystemUI/src/com/android/systemui/qs/composefragment/QSFragmentCompose.kt`：接入 `PrismQuickQuickSettingsHost` / `PrismQuickSettingsHost`，保留原生 `EditMode` 与 Footer 开关去重，增加锁屏/AOD 四重玻璃可见性隔离。
- `packages/SystemUI/src/com/android/systemui/statusbar/notification/row/NotificationBackgroundView.java`：在 `setRadius()` 中接入 `PrismNotificationGlass.overrideCornerRadii(...)`。

### 本地私有仓库集成（`vendor/auroraos/prism-engine` & `prism-studio`）
由于 `vendor/auroraos/prism-engine` 与 `vendor/auroraos/prism-studio` 仅存在于本地工作树、未推送至 GitHub，本仓库提供：
- `patches/aurora/prism-qs-themes/prism-runtime-qs-contracts.kt.snippet`（Runtime 数据契约）
- `patches/aurora/prism-qs-themes/prism-bridge-qs-staging.kt.snippet`（Bridge `.prism` 解包与 `shaders/` 暂存逻辑）
- `scripts/build-prism-qs-themes.py`（本地校验、构建 `.prism` 压缩包并支持 `--stage-adb` 一键推送到设备测试）
