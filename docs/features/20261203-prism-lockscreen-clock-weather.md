# Prism 锁屏时钟与天气（A17 现成实现接线）

> 日期：2026-12-03
> 状态：源码接入 / `SystemUI` 与 `uwuSettingsExt` 构建通过 / **真机未验收**（cerro 本轮不可接入）
> 关联：[A17 上游锁屏盘点](20261203-upstream-a17-lockscreen-audit.md)、[Axion 锁屏移植](20261202-axion-lockscreen-port.md)、[Prism 锁屏主题协议](20261202-prism-lockscreen-theme.md)

## 1. 为什么之前“设了 clock_style 表盘不变”

Penguin `ClockStyle` 的表盘是挂在 `keyguard_clock_style.xml` 里的一个 `ViewStub` 上的：

```kotlin
clockStyle = Settings.Secure.getIntForUser(...)   // onFinishInflate
updateClockView()                                 // stub.layoutResource = CLOCK_LAYOUTS[style]; stub.inflate()
```

`ViewStub.inflate()` 在**没有 ViewGroup 父节点**时会抛 `IllegalStateException`（`framework/base/core/java/android/view/ViewStub.java` 明确要求 non-null parent）。而两个锁屏宿主都是在“脱离父容器”的前提下构建这个视图的：

- A17 Compose Scene 宿主：`LayoutInflater.inflate(R.layout.keyguard_clock_style, null)`
- 新加的样式选择页预览：同样先构建再加入容器

`updateClockView()` 把整段包在 `try/catch(Exception)` 里，异常被吞掉后执行到 `visibility = View.GONE`。所以即使 `lock_screen_custom_clock_style` 写对了，表盘也永远不可见——这与 2026-12-02 在 cerro 上观察到的“改 1/43/93 外观不变”是一致的，而不是单纯的 Scene 接线问题。

**修复**：不再依赖 ViewStub，直接 inflate 到 `clock_frame`：

```kotlin
val frame: ViewGroup? = findViewById(R.id.clock_frame)
frame.removeAllViews()
frame.addView(LayoutInflater.from(context).inflate(CLOCK_LAYOUTS[clockStyle], frame, false))
```

并在 `onAttachedToWindow()` 里补一次 `if (currentClockView == null) updateClockView()`，保证先 attach、后应用样式的路径也能出图。日志改为 `PrismClock: ClockStyle inflated layout <resId>`，失败时 `Log.w` + `GONE`，不再静默。

## 2. 样式选择入口（此前完全缺失）

在此之前，`lock_screen_custom_clock_style` 的唯一写入者是 Prism 主题包（`PrismClockThemeStartable`），用户自己在设置里无从选择 94 款表盘。

新增 `com.android.systemui.clocks.PrismClockPickerActivity`：

- 列表来源：`ClockStyle.STYLE_COUNT` + `ClockStyle.layoutForStyle(i)`（本轮新增的 companion API）；第 0 项是 `AOSP 默认（大时钟）`，其余按 `keyguard_clock_*` 资源名生成标签；
- 预览：选中项即时 inflate 真实 `ClockStyle`（一次只保留一个实例，避免 94 个 ClockStyle 同时注册媒体监听）；
- 写入：`Settings.Secure.putIntForUser(CLOCK_STYLE_KEY, style)`，锁屏侧通过既有 `TunerService` tunable 实时刷新，不需要重启 SystemUI；
- 权限：`com.android.systemui.permission.CONFIGURE_LOCK_SCREEN_CLOCK`（signature），与锁屏小组件配置页同一套模式；
- 入口：`uwuSettingsExt` 首页“系统界面”分组新增“锁屏时钟样式”，中文串在 `aurora_lockscreen.xml`。

## 3. 天气 / QuickLook：从 inert 占位换成 OmniJaws 真实实现

此前 `com.android.systemui.weather` 只有一个 32 行的 inert 占位（两个永远 `GONE` 的 View），只是为了“让 84 个 clock layout 能 inflate 不崩”。

本轮改为上游 Penguin 的真实实现（三件套自驱动，不经过时钟代码，视图 inflate 时自己建 controller）：

| 文件 | 作用 |
|---|---|
| `weather/WeatherTextView.kt` | 文案视图，点击跳天气页 |
| `weather/WeatherImageView.kt` | 图标视图，`weather_image_max_size` 限制尺寸 |
| `weather/WeatherViewController.kt` | OmniJaws 观察者 + 设置观察 + 缓存优先渲染 + 图标降饱和（doze） |
| `core/java/com/android/internal/util/custom/OmniJawsClient.java` | provider 客户端（`content://org.omnirom.omnijaws.provider/weather`） |

资源补齐在 `res-keyguard-clock/values{,-en}/prism_weather.xml`：`weather_image_max_size` + 7 条 `weather_condition_*`。

设置键（都是上游语义，未新增自定义键）：`lockscreen_weather_enabled`、`lockscreen_weather_location`、`lockscreen_weather_text`、`lockscreen_weather_wind_info`、`lockscreen_weather_humidity_info`、`custom_clock_weather`。

**降级行为**：provider 未安装 / 未启用 / 无定位时只把视图藏起来（`hideAllViews()`），不会崩溃；这保留了 12-02 事故后的安全边界。

### provider 落地

- 树内已有 `vendor/aviumui/android_packages_apps_OmniJaws`（`android_app`，`system_ext_specific`，自带 `default_permissions_org.omnirom.omnijaws`），本轮复制进 `source/vendor/aviumui/`；
- `vendor/uwu/config/common.mk` 增加 `PRODUCT_SOONG_NAMESPACES += vendor/aviumui` 与 `PRODUCT_PACKAGES += OmniJaws`；
- 该 app 自带 `required: default_permissions_org.omnirom.omnijaws`，装到 `system_ext/etc/default-permissions`。

## 4. 验证记录

| 项 | 证据 |
|---|---|
| `SystemUI` 编译 | `uni -j10 SystemUI` EXIT:0（17:55，含 framework 变更） |
| 选择页进包 | `SystemUI.apk` dex 内 `PrismClockPickerActivity`(3)、`$StyleAdapter`(1)、`clock_frame`(1)；`resources.arsc` 有 `prism_clock_picker_title` |
| 选择页注册 | `aapt2 dump xmltree` 见 activity + `CONFIGURE_LOCK_SCREEN_CLOCK` |
| 设置入口 | `uwuSettingsExt` dex 内 `PrismClockPickerActivity`；`resources.arsc` 有“锁屏时钟样式 / 选择锁屏时钟外观” |
| 天气进包 | `SystemUI.apk` dex 内 `WeatherViewController`(7)、`WeatherTextView`/`WeatherImageView`、`WeatherInfo`；占位 `WeatherViewsKt` 已为 0 |
| 天气资源 | `resources.arsc` 有 `weather_image_max_size`、`weather_condition_clear` |
| 平台类 | `framework-minus-apex` 的 javac jar 内有 `OmniJawsClient.class` |
| **未验证** | 任何真机表现：表盘是否真的替换掉 Scene 大时钟、天气能否取到 provider 数据、选择页 94 项的实际观感 |

> 注意：`boot-framework.vdex` 里暂时还搜不到 `OmniJawsClient`，那是因为只编了 `SystemUI`，boot 镜像没有重新生成；全量构建（`uni` 默认目标）会把它打进 boot 镜像。

## 5. 仍未做

- 深度壁纸（Penguin `WallpaperDepth` / `PortraitSegmenter` + tflite）未接；树内已有自己的 `AuroraAliveScene` 活壁纸路径，需要先决定复用它还是引入 Penguin 的人像分割。
- 液态玻璃锁屏未接：目前只有 `AuroraShadeGlass.kt`（通知/QS 侧），锁屏侧没有消费端。
- 天气设置页（开关/定位/显示项）没有 UI 入口，只能靠 Prism 主题包或 `settings put` 写入。
- 时钟样式没有“按主题包声明”之外的语义字段（字体、颜色、渐变），Prism `system.lockscreen.v1` 目前只覆盖 widgets + clock.seedColor。
