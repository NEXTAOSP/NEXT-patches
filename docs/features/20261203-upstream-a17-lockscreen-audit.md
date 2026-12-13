# A17 上游锁屏能力盘点（PenguinOS / RisingOS / EvolutionX）

> 日期：2026-12-03
> 目的：判断 AxionOS 锁屏功能是否有 A17 现成实现可复用，避免继续从 A16 Axion 源码硬移植。
> 结论：**PenguinOS celerity 与 RisingOS seventeen 有可复用的 A17 实现；EvolutionX 当前本地检出只有 Settings/Updater，不能直接作为锁屏源码来源。**

## 1. PenguinOS（celerity / A17，本地 `reference/upstreams/penguin`）

### 已有可直接复用的功能

| 能力 | 关键源码/资源 | 说明 |
|---|---|---|
| 94 款锁屏时钟样式 | `frameworks-base/packages/SystemUI/src/com/android/systemui/clocks/ClockStyle.kt`、`TallStackClock.kt`、`res-keyguard/layout/keyguard_clock_*.xml` | A17 源码；`CLOCK_LAYOUTS` 从 Default 到 Tall Stack 共 94 项；自带时钟字体/图片资源 |
| 锁屏时钟 Section | `.../keyguard/ui/view/layout/sections/KeyguardClockStyleSection.kt` | 直接接入 `DefaultKeyguardBlueprint`，用 `SecureSettings` 读 `clock_style` |
| 时钟字体选择 | `settings/.../lockscreen/LockClockFontsPreference.kt` | 基于 RRO overlay 的锁屏字体选择 |
| 天气 | `SystemUI/src/com/android/systemui/weather/WeatherViewController.kt`、`WeatherTextView`、`WeatherImageView`、`core/.../OmniJawsClient.java` | 自带 OmniJaws 天气，不依赖 Google Smartspace |
| 深度壁纸 | `settings/.../lockscreen/WallpaperDepth.java`、`PortraitSegmenter.kt`、`WallpaperSubjectExtractorService.kt`、`assets/depth_model.tflite`、`foreground_estimator_5680_512_512.tflite`、`deep_matting.tflite` | A17 的本地人像分割 + 深度壁纸；含 tflite 模型 |
| 液态玻璃 | `core/java/com/android/internal/penguin/glass/LiquidGlass.java`、SystemUI Compose LiquidGlass、Dialer/Launcher 实现 | 已在 Aurora 的 Launcher 搜索栏和 QS 中使用/参考 |

### 仍需接线，不能直接装 APK

- ClockStyle 需要复制 84 个 clock layout + 字体/图片资源，添加 `KeyguardClockStyleSection` 到 blueprint，并补 Settings 的时钟选择入口；Penguin 本地 Settings 只有 `ClockUtils`，没有现成 picker fragment。
- 天气需要 `OmniJawsClient`、天气提供者和 `LOCK_SCREEN_WEATHER_ENABLED` 等设置键。
- 深度壁纸需要 tflite 运行时、Settings 页面、权限/存储与壁纸裁剪联动。

## 2. RisingOS（seventeen / A17，`reference/risingos`）

已 fetch `frameworks_base` 的 `seventeen` 分支（head `ccf6752800f4e0cd27d5427b863c1440e435b823`）。SystemUI 中已有比 Penguin 更新的锁屏时钟实现：

- `packages/SystemUI/src/com/android/systemui/clocks/ClockStyle.kt`
- `ClockStyleFrameLayout.kt`
- `HyperClockView.kt`、`HyperGlyphDrawables.kt`、`HyperGlyphMetrics.kt`
- `GraffitiClockLayout.kt`、`GraffitiGlyphDrawables.kt`
- `AODStyle.kt`、`AnalogClockView.java`、`NothingAnalogClockView.java`、`WordClockView.java`
- `KeyguardClockStyleSection` / `ClockSection` / `KeyguardClockViewModel`

Rising 的 Settings `seventeen` 分支没有时钟选择页；锁屏定制在 `Personalizations`（A17 分支存在，但当前本地 fetch 未完成）。因此 Rising 的 SystemUI 时钟代码可复用，但 picker 需要从 Personalizations 或自建。

**注意**：Rising 本地主检出是 `sixteen-qpr2`，只有 `FETCH_HEAD` 的 A17 分支可用于阅读，不能把 A16 工作树当 A17 源码。

## 3. EvolutionX（cnb / A17）

本地 `reference/upstreams/evox` 只有：

- `packages_apps_Settings`（cnb）
- `packages_apps_Updater`（cnb）
- `hardware_dolby`（cnb-aidl）

没有 `frameworks_base` / SystemUI 的本地检出，因此无法确认其锁屏时钟/快速查看实现，也不能直接复用。需要先补 `Evolution-X/frameworks_base` 的 cnb 分支再评估。

## 4. 已决定采用的替代

2026-12-03 起按“优先用 A17 现成实现”执行：

- **时钟**：改用 PenguinOS `ClockStyle` + `TallStackClock` + 84 个 `keyguard_clock_*` layout + 字体/图片资源，替代从 A16 Axion 移植 AxClock；新增 `KeyguardClockStyleSection` 到 Default/SplitShade blueprint。源码与资源在 `vendor/auroraos/penguin-lockscreen`，重放脚本 `scripts/apply-uwu-penguin-clock.py`。
- **Prism 接口**：`system.lockscreen.clock.style` 是 0..93 的语义索引，`PrismClockThemeStartable` 把它写入 `lock_screen_custom_clock_style`；MD3 用 0（AOSP 表盘），Metro 用 93（Tall Stack）做内置示例。
- 验证：`SystemUI` 于 2026-12-02 20:51 `build completed successfully`，APK 从 50.6MB 增至 55.4MB；`resources.arsc` 内已确认 `res/layout/keyguard_clock_style.xml`、`keyguard_clock_tall_stack.xml`、`res/font/Big-clock6.ttf` 等资源，84 个 `keyguard_clock_*` layout 已打包；`ClockStyle`/`KeyguardClockStyleSection` 在 dex 中。
- **cerro 真机结果（2026-12-02 21:20）**：已把该 SystemUI 推到 `cerro`（NX721J / PQ83A01，uwu 17.0.182），开机正常、SystemUI 不崩；但改 `lock_screen_custom_clock_style` 为 1/43/93 后锁屏时钟外观不变，`KeyguardClockStyleSection.addViews` 的调试日志也没有出现。结论：cerro 当前锁屏走的是 scene/vendor 时钟路径，不经过 legacy `DefaultKeyguardBlueprint` 的 `KeyguardClockStyleSection`，所以只复制 Penguin ClockStyle 还不足以替换 cerro 的可见表盘。下一步必须把 ClockStyle 接到实际 keyguard clock view/scene，或先确认 cerro 使用的 vendor OOS 时钟入口。
- 资源裁剪：SystemUI 开启 `shrink_resources`，新增 `res-keyguard-clock/raw/keep.xml` 的 `tools:keep` 保留时钟 layout/font/drawable/raw，否则资源会被剥掉。
- 依赖：同时移植了 Penguin 的 `MediaSessionManager`、`WeakListenerManager`、`UserProfileUtils`；`MediaSessionManager` 已绑定到 `SystemUICoreStartableModule`。
- **Scene 接入（2026-12-02 23:16）**：确认 cerro 是 `scene_container_root_composable` Compose 锁屏；已在 `compose/features/.../elements/ClockRegionElementProvider.kt` 的 LargeClockRegion 中用 `AndroidView` 承载 `ClockStyle`，当 `lock_screen_custom_clock_style != 0` 时替换 AOSP LargeClock element。补丁 `patches/uwu/penguin-clock/scene-clock-host.patch`，`SystemUI` 23:16 `build completed successfully`。cerro 当前离线，未做刷入验证。
- 尚未完成：Settings 的时钟预览/选择页（当前只由 Prism 主题包声明 `clock.style`）；Penguin 天气/深度壁纸尚未接入；主题切换后 `ClockStyle` 的添加/移除需要 SystemUI 重启/重建，尚未做热切换。

## 5. 建议

1. **不要再从 Axion A16 硬移植 AxClock 15 表盘**。优先复制 Penguin 的 `ClockStyle` + clock layouts，作为 A17 现成表盘库；或者评估 Rising `seventeen` 的 HyperClock/AODStyle。
2. **QuickLook 用 Penguin 自带天气 + OmniJaws**，比依赖 Google Smartspace 更通用；GApps 构建仍可作为另一种 provider。
3. **深度壁纸用 Penguin 的 `WallpaperDepth`/`PortraitSegmenter` + tflite 模型**，比从 Axion 搬 `AxWallpaperEffects` 更接近 A17。
4. **锁屏小组件**仍用我们已接入的 Axion widget host；Penguin/Rising 没有等价的现成 host。
5. 所有复用都必须通过 Prism 的 `system.lockscreen` 文档声明，例如 `clock.style`、`weather.enabled`、`depth.enabled`，而不是在 SystemUI 里写死一套设置页。

## 5. 下一步可执行顺序

1. 复制 Penguin `ClockStyle` + `keyguard_clock_style`/clock layouts + `KeyguardClockStyleSection`，先接一个默认时钟验证 SystemUI 启动；
2. 加 Settings/Prism 时钟选择入口，并在 `.prism` 包里声明 `clock.style`；
3. 再接 Penguin 天气/深度壁纸，分别补权限、资源和 Prism 字段；
4. 最后才考虑 Rising HyperClock/AODStyle 作为增强包。
