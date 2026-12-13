# Prism 通道覆盖与实际接入审计（2026-12-03）

> 目的：回答三个问题——① 剩下的自定义功能移植到哪一步；② 之前做的有没有不完整；③ 是不是全部接进了 Prism 引擎。
> 结论先说：**8 个 Prism 系统能力里 6 个有真实消费端，`system.wallpaper.v1` 与 `system.font.v1` 是“声明了但没人消费”的空通道**；深度壁纸与液态玻璃仍未移植，障碍不是素材而是 UI 框架不匹配。

## 1. Prism 系统能力 × 消费端对照

能力清单来自 `external/aurora-prism-engine/prism-runtime`（`SystemContracts.kt` / `PackIo.kt` 的 `SYSTEM_DOC_PATH`）。

| 能力 | 文档 | 消费端 | 状态 | 证据 |
|---|---|---|---|---|
| `system.icons.v1` | `system/icons.json` | `core/java/android/content/res/PrismIconRegistry` + `ResourcesImpl.loadDrawable`；Launcher 侧 `PrismLauncherIcons` + `LauncherIconProvider` | 已接 | APK/Launcher dex 命中 |
| `system.audio.v1` | `system/audio.json` | `services/.../PrismAudioEffects` + `SoundEffectsHelper` 构造函数接收器 | 已接 | `services.jar` dex 命中 `THEME_CHANGED` |
| `system.haptics.v1` | `system/haptics.json` | `PrismHaptics` + 滑块三处 | 已接 | dex 命中 |
| `system.qs_header.v1` | `system/qs_header.json` | `PrismQsHeader` + `ShadeHeaderController` | 已接 | dex 命中 |
| `system.udfps.v1` | `system/udfps.json` | `PrismUdfpsIcon` / `PrismUdfpsOverlayView` / `PrismUdfpsSection`（2026-12-03 新接线） | 已接 | keep 后 dex 四类 + callback 命中 |
| `system.lockscreen.v1` | `system/lockscreen.json` | `PrismLockScreenConfig` + `KeyguardWidgetHostController`；`clock.seedColor`/`clockId` → `PrismClockThemeStartable` | 已接 | dex 命中 |
| `system.wallpaper.v1` | `system/wallpaper.json` | **无** | 空通道 | `grep PrismWallpaper` / `prism/active/wallpaper` 在 frameworks/base 全为 0 |
| `system.font.v1` | `system/font.json` | **无** | 空通道 | 同上，`PrismFont`/`system/font.json` 全为 0 |

补充：`PrismSystemTheme.kt` 只暴露 `qsHeader()/udfps()/haptics()/imageForHour()`，没有 wallpaper/font 访问器，说明这两个能力当初只做了运行时侧的 schema 与校验，没有做系统侧消费。

**处理建议**（按 Prism 自己的原则“没有消费端就不声明字段”）：
- `wallpaper`：真正需要的是把主题包里的壁纸图在 `WallpaperManager` 侧落地（`active/wallpaper.json` + 资源），工作量在 framework；在消费端落地前，应在 `SystemContracts` 的能力集合里标为 reserved，避免主题包“声明了不生效”。
- `font`：A17 的字体走 `FontManagerService` + `FontUpdateRequest`（updatable font），消费端应落在 framework，不是 SystemUI；同样建议先标 reserved。

## 2. 之前做的“不完整”清单

| # | 项 | 现状 | 影响 | 建议 |
|---|---|---|---|---|
| 1 | 天气设置页 | 视图/数据/降级都接好了，但没有任何 UI 写 `lockscreen_weather_enabled`、`lockscreen_weather_location`、`*_text/wind/humidity` | 用户无法开关/换显示项 | 本轮先做“装了 provider 且从未写过键 → 默认开启”，其余项留 Settings 页 |
| 2 | 时钟双通道 | legacy `KeyguardClockStyleSection` 仍挂在 `DefaultKeyguardBlueprint`，Scene host（`ClockRegionElementProvider` 的 `AndroidView`）也在生效 | cerro 走 Scene，legacy 是死代码；若某设备走 blueprint 会双时钟 | 需要按“Scene 可用则禁用 legacy”做互斥，本轮未做（缺设备判断入口） |
| 3 | 时钟样式优先级 | 选择页写 `lock_screen_custom_clock_style`，Prism 主题包也写同一键 | 切换主题会覆盖用户手选 | 需约定“主题包仅在用户未手选时写入”，或把用户选择存到独立偏好 |
| 4 | UDFPS | 叠层 + keep 已进 dex | 无真机验证；keep 是兜底而非根治（根因是 R8 看不穿 Dagger→Section→Overlay→Callback） | 真机可用时先验指纹按下动画，再决定是否改成 section 内联匿名 View 以去掉 keep |
| 5 | 音效接收器 | `RECEIVER_EXPORTED` + 5 s 节流，无发送方校验 | 任意应用可触发重载（仅重载音效，无越权数据） | 加 `permission` 或校验 sender 包名 |
| 6 | 时钟选择页 | 94 项 + 实时预览可用 | 预览每次重建 ClockStyle，未做销毁节流；无真机观感验证 | 真机验收后决定是否加 LRU/懒加载 |

## 3. 深度壁纸：素材齐、框架不齐

Penguin 的实现分三块（`reference/upstreams/penguin/settings/`）：

| 文件 | 行数 | 作用 |
|---|---|---|
| `lockscreen/PortraitSegmenter.kt` | 410 | TFLite `Interpreter` + ImageProcessor，抠人像 |
| `lockscreen/WallpaperSubjectExtractorService.kt` | 379 | 前台服务，解出主体位图写缓存 |
| `lockscreen/WallpaperDepth.java` | 249 | `SettingsPreferenceFragment` 页面：选图 → 分割 → 存深度壁纸 |

模型在 `settings/assets/{depth_model,foreground_estimator_5680_512_512,deep_matting,mobile_bg_removal_mosaic_dm1_w_metadata.f16}.tflite`。

依赖侧已具备：`source/external/tensorflow`、`source/external/tflite-support` 都在树里，Penguin 的 `settings/Android.bp` 用 `tensorflowlite_java`、`tflite_support_java`、`tensorflow-lite-gpu`、`libtensorflowlite_jni`。

**真正的阻塞**：`WallpaperDepth` 继承 `com.android.settings.SettingsPreferenceFragment`，而本 ROM 的定制入口是 Compose 写的 `uwuSettingsExt`（AOSP `packages/apps/Settings` 虽在树里，但不是我们的设置入口）。直接拷过来要么整页搬进 AOSP Settings 再另做入口（两套设置 UI 并存），要么把“选图 + 分割 + 落深度壁纸”抽成无 UI 的服务，在 `uwuSettingsExt` 里用 Compose 重画一遍。

结论：深度壁纸不是“复制文件”级别的移植，需要一次 UI 层重写；本轮先不动，等确认走哪条路（AOSP Settings 页 vs Compose 页）。

## 4. 液态玻璃：素材齐、消费端需要重做

Penguin 有三处实现：SystemUI `qs/shared/style/LiquidGlass.kt`（935 行，AGSL + 多层折射）、core `com/android/internal/penguin/glass/LiquidGlass.java`（134 行，shader/参数封装）、Launcher/Dialer 变体。

本树现有的是我们自己的 `AuroraShadeGlass.kt`（169 行），走 `SurfaceControl` 合成器 backdrop effect + `shader` Binder，不是 AGSL 折射。两条路线互不兼容：

- 复用 Penguin：把 935 行 AGSL 玻璃搬进 SystemUI，并按 A17 的 `SurfaceControl`/`RuntimeShader` 接口重写（A17 已移除若干旧 blur API），风险高、验证成本大；
- 扩展自己的 `AuroraShadeGlass`：把“玻璃参数（模糊半径、折射强度、色偏）”做成 Prism 可声明字段，与现有实现一致，代价小。

结论：先扩展 `AuroraShadeGlass` 并在 Prism 里以新能力（如 `system.glass.v1`）声明，不搬 Penguin 的 AGSL 实现。

## 5. 本轮实际改动

- 新增 `WeatherViewController.enabledDefault()`：provider 已安装且用户从未写过 `lockscreen_weather_enabled` 时默认开启；显式 0/1 永远优先（不覆盖用户真实关闭）。这样刚接好的天气链路在装好 provider 的机器上能直接看到效果，无需先做设置页。
- 文档：本审计 + 前一日的时钟/天气文档。

## 6. 明确未完成

- `system.wallpaper.v1`、`system.font.v1` 消费端（framework 侧）。
- 深度壁纸（需决定 UI 归属）。
- 液态玻璃（需决定复用 Penguin AGSL 还是扩展自有 backdrop）。
- 时钟双通道互斥、时钟样式优先级、天气设置页、音效接收器校验。
- 真机验收仍然为 0（cerro 本轮不可接入）。
