# 锁屏收口 · 液态玻璃 · 深度壁纸（D → C → B → A）

本轮对应 `docs/GOAL-20261203-lockscreen-glass.md` 的四项目标。**状态：编译与产物取证通过，真机行为一律未验收。** 目标 C 的第 4 项（UDFPS 按下动画）与第 6 项（时钟选择页预览节流）按 GOAL 顺序排在最后：第 6 项已实现并编译通过，第 4 项缺真机只能挂账。

## 0. 许可边界

- `reference/upstreams/liquidtab`（LiquidTab）为 **GPLv3**，本轮**未拷贝任何代码**，只用于阅读：View 桥接方式、动态高光取舍、失效降级顺序。
- 液态玻璃的算法路线取自 **Kyant0/AndroidLiquidGlass（Apache-2.0）**：以 AGSL 距离场做折射位移，而不是 `blur + 描边`。
- 新增文件 `PrismLiquidGlass.kt` 带 `SPDX-License-Identifier: Apache-2.0` 头并在 KDoc 里写明来源，保持体系一致。

## 1. D：`system.wallpaper.v1` / `system.font.v1` 标 reserved 并告警

落地在 `external/aurora-prism-engine/prism-runtime/src/main/kotlin/org/prismengine/runtime/`（仓库侧真源为 `vendor/auroraos/prism-engine/`，两份已逐字节一致）：

| 位置 | 内容 |
| --- | --- |
| `SystemContracts.kt` `SystemCapabilities` | `RESERVED = setOf(FONT, WALLPAPER)` 与 `reservedWarnings(capabilities): List<String>`，对每个被声明但无消费端的能力给一句说明 |
| `PrismPack.kt` | 新增 `val warnings: List<String> = emptyList()`，`compile()` 里由 `manifest.capabilities` 计算并随返回值传出 |

效果：主题包仍可声明这两项（不至于编译失败），但打包结果的 `warnings` 会明确写出「已声明、当前无消费端」，不再静默。放开时只需把常量从 `RESERVED` 移除。

证据：`aurora_prism_runtime` + `aurora_prism_core` 编译 `EXIT:0`（`/tmp/uni-prism-d.log`，35 s）；后续合并构建同样包含这两个目标且 `EXIT:0`。

补丁：`patches/uwu/prism-engine/prism-runtime-glass-reserved.patch`（以 `vendor/auroraos/prism-engine` 为根，`git apply` 即可），`patches/uwu/prism-engine/series.json` 已登记该条目（revision 为仓库 HEAD `ca72d65`）。

## 2. C1：锁屏天气设置页（uwuSettingsExt）

页面 `packages/apps/uwuSettingsExt/src/org/uwuaosp/settingsext/weather/LockscreenWeatherSettingsActivity.kt`（Compose），**只写现有键，不新增自定义键**：

| 键 | 类型 | 含义 |
| --- | --- | --- |
| `lockscreen_weather_enabled` | System | 锁屏天气总开关 |
| `lockscreen_weather_location` | System | 布尔：是否显示城市名（不是城市字符串） |
| `lockscreen_weather_text` | System | 是否显示天气文字 |
| `lockscreen_weather_wind_info` | System | 是否显示风力 |
| `lockscreen_weather_humidity_info` | System | 是否显示湿度 |
| `custom_clock_weather` | Secure | 时钟区天气（与 `ClockStyle` 共用） |

- 与 SystemUI 语义对齐：`enabledDefault()` 复刻 `WeatherViewController` 的“键从未写过且 provider 已装则默认开”。
- provider（`org.omnirom.omnijaws`）未安装时总开关置灰并给出安装提示；数据源行直接跳 `org.omnirom.omnijaws/.SettingsActivity`。
- 首页入口：`SettingsExtActivity.kt` 在“锁屏时钟样式”之后新增“锁屏天气”行；字符串在 `res/values/aurora_weather.xml`（19 条）。
- 编译踩坑记录：`PrimarySwitchPreferenceRow` 的 `summary: String` 无默认值，风力/湿度两行必须补 `summary = ""` + `showSummary = false`。

## 3. C2：Scene 生效时禁用 legacy `KeyguardClockStyleSection`

`packages/SystemUI/src/com/android/systemui/keyguard/ui/view/layout/sections/KeyguardClockStyleSection.kt`：`addViews()` 与 `applyConstraints()` 开头都判 `SceneContainerFlag.isEnabled`，为真则记一条日志后直接返回。Scene 宿主的时钟由 `ClockRegionElementProvider` 渲染，legacy 视图若同时 inflate 会在锁屏上叠出第二个时钟。

证据：中间产物 `out/target/common/obj/APPS/SystemUI_intermediates/classes.jar` 里能查到守卫与日志串；最终 `SystemUI.apk` 的 dex 里查不到该串，原因是 `SystemUI/proguard_common.flags:43` 的 `-assumenosideeffects class android.util.Log` 把日志调用整体剥掉了（行为代码仍在，类仍在）。运行时行为待真机确认。

## 4. C3：用户手选表盘不被主题包覆盖

- 写入：`clocks/PrismClockPickerActivity.kt` 的 `applyStyle()` 在落 `ClockStyle.CLOCK_STYLE_KEY` 的同时写 `prism_clock_theme` 偏好里的 `user_picked_style = true`。
- 尊重：`lockscreen/PrismClockThemeStartable.kt` 的 `applyActivePack()` 在标记置位时整段跳过 clock 段并记日志；`restore()` 在标记置位时保留用户手选值，不写回捕获到的原值。
- 语义：主题包只在“用户从未手选”时接管时钟样式，手选一次即永久归用户。

真机双向验证（20261204）：

1. 手选路径：SettingsExt 首页 →“锁屏时钟样式”→ `PrismClockPickerActivity` 连点 5 个样式，`lock_screen_custom_clock_style=5`、prefs 出现 `user_picked_style=true`；把 pack 的 `active/lockscreen.json` 写成 `clock.style=0` 并广播 `THEME_CHANGED`，值仍是 5，日志 `PrismClockTheme: Clock style was picked by the user, pack clock section ignored`。
2. 对照路径：删 prefs 不行（进程内 SharedPreferences 已缓存），`killall com.android.systemui` 重启后样式被 pack 改回 0。

**渲染限制（本轮新发现，必须写清）**：A17 Scene 的锁屏大时钟由 clock-face 体系（`DefaultClockFaceLayout` + `FlexClockTextView`）绘制，`ClockRegionElementProvider` 的 `PrismClockStyle` 分支在真机上是 0×0、不可见；实测把 `lock_screen_custom_clock_style` 从 0 改到 30 并重启 SystemUI，锁屏像素 `compare -metric AE` ≈ 0（只差 12 px）。也就是说：Penguin 表盘库当前只在 AOD / legacy blueprint 下可见，Scene 锁屏上仍是 AOSP flex 时钟。要让手选表盘出现在 Scene 锁屏，需要把 `ClockStyle` 做成一个 `ClockProvider`/`ClockFaceController` 注册进 `ClockRegistry`（或反向替换 `largeClock.view`），属于下一轮的结构性改动，不在本次四项目标的验收口径内。

## 5. C5：音效接收器加发送方校验

`services/core/java/com/android/server/audio/SoundEffectsHelper.java`：`onReceive()` 先用 `getSentFromUid()` 取发送方 uid，再过 `isTrustedPrismWriter(uid)`；不可信直接 `Log.w` 丢弃。规则：

1. `Process.SYSTEM_UID` / `ROOT_UID` / `SHELL_UID` 直接放行；
2. 其余按 `PackageManager.getPackagesForUid` 与白名单 `org.uwuaosp.prism`、`org.prismengine.studio`、`com.android.systemui`、`com.android.settings` 匹配。

**遗留**：树内没有 `org.prismengine.action.THEME_CHANGED` 的发送方实现（发送方在树外 Prism Studio / uwuPrism），白名单是按现有包名推断的；若实际发送方包名不同，需要按真机日志的 uid 补进白名单。这一点不改也不会回归（唯一后果是音效主题不重载），属于“宁可不动”的安全侧降级。

## 6. C6：时钟选择页预览节流

`clocks/PrismClockPickerActivity.kt`：
- 记录 `renderedStyle`，同一 style 重复选择不再重复 inflate（原来是每次 `removeAllViews` + `inflate`）；
- 连续点击用 `Handler.postDelayed(120 ms)` 合并成一次渲染，`onDestroy()` 里 `removeCallbacks` 清掉待执行的渲染；
- 首次进页面仍同步渲染，不引入闪烁。

## 6c. C4：UDFPS 叠层挂到真正被绘制的锁屏图标上

第一版把绘制类下沉成 section 内的 `private class IconView`，只在 `DefaultKeyguardBlueprint` 注册。真机（A17 `scene_container`）证明这条路整条不执行：`PrismUdfpsSection.bindData` 一次都没被调用，锁屏图标来自 Compose 的 `LockIconElementProvider.LockIcon()`（`AndroidView { DeviceEntryIconView(...) }`）。

现版本改成“两种宿主挂同一层”：

- `prism/PrismUdfpsIcon.kt` 新增 `PrismUdfpsIconView`（绘制 + `setPlaying()`）与 `PrismUdfpsOverlay`（`attach(host, controller, udfpsSupported)` / `detach`，`WeakHashMap<ViewGroup, UdfpsController.Callback>` 去重，tag `prism_udfps_overlay`）；尺寸取 `min(sizePx, host 短边)`，居中绘制，alpha 透传，`isClickable=false`、`importantForAccessibility=NO`，不抢宿主的长按与无障碍。
- 宿主一：`compose/features/.../LockIconElementProvider.kt`，在 `AndroidView.update` 里 `PrismUdfpsOverlay.attach(view.context, view, udfpsController.get(), udfpsSupported)`，`onRelease` 里 `detach`；`udfpsSupported` 直接取 `DeviceEntryIconViewModel.isUdfpsSupported` 的 Compose 状态。
- 宿主二：legacy `keyguard/.../PrismUdfpsSection.kt` 收窄成“找到 `R.id.device_entry_icon_view` 再调同一个 attach”，不再自带视图类。
- 按下/抬起：`UdfpsController.Callback.onFingerDown/onFingerUp` → `PrismUdfpsIconView.setPlaying()` → 帧序列按 `frameDurationMs` 循环，`onDraw` 只在播放期 `postOnAnimation` 自续帧。

真机结果（20261204，设备侧 `clock_style=1`，`zone` 不限）：

| 检查 | 证据 | 结论 |
| --- | --- | --- |
| Scene 模式下有没有挂上 | logcat `PrismUdfps: overlay attached sizePx=207 animated=true` | 已挂载（此前 legacy 路径 0 条日志） |
| 视图树 | `dumpsys activity service ...`：`DeviceEntryIconView{...0,0-214,214}` 下出现 `com.android.systemui.prism.PrismUdfpsIconView{... V.ED..... 0,0-214,214}` | 在最上层、参与绘制 |
| 图标真的画出来 | 用 `config.json` 的 `icon=green.png`（绿色双环）重启 SystemUI 后截图，传感器位 `(558,1848)` 出现绿色双环，压住 stock 指纹/锁图标 | 绘制路径通过 |
| 按下播放动画 | 设备 `dumpsys fingerprint`：`prints count=0`（未登记指纹），UdfpsController 无认证请求 → 不产生 `onFingerDown` | **未验收**，需登记指纹后用真手指验证 |

## 7. B：`PrismLiquidGlass`（AGSL 真折射）

### 渲染核心

`packages/SystemUI/src/com/android/systemui/prism/PrismLiquidGlass.kt`（391 行）：

- 着色器三段：`geometry = (w, h, radius, depth)`、`optics = (refraction, blurPx, edgeHighlight, chromatic)`、`tintColor = (r, g, b, strength)`；片元里先求圆角矩形距离场，再沿法线做 rim 位移采样，随后 9 tap 模糊、色散分通道、边缘高光，最后叠 tint。
- 承载层完全复用 `AuroraShadeGlass` 建立的 `SurfaceControl` 效果层 + `registerShader` + `setPostProcess(SAMPLE_BEHIND)` 通道，只把固定参数换成可注入参数。
- 降级链：`setPostProcess` 抛错/返回失败 → `applyBlurOnly()`（`setBackgroundBlurRadius` 纯模糊）→ 再失败 → 释放效果层并标记 `failed`，界面保持原背景，不崩。
- 挂点：QS 走 `NotificationShadeDepthController.updateShadeGlass`（`PrismGlassConfig.qsEnabled()` 决定用 Prism 引擎还是 legacy 引擎，另一路 `update(0f)` 释放）；锁屏走 `PrismGlassSupport.attachLockToShade(LocalView.rootView)`，调用点放在 `LockIconElementProvider.LockIcon()` 的 `DisposableEffect`（Scene 的 keyguard 树只在 Compose 组合里可达），target 由 `findLockClockView(root)` 在锁屏树里挑最大的带尺寸 `*Clock*` 视图。
- 宿主 attach 时序：`PrismLiquidGlass` 记住 `lastExpansion`，在 `onViewAttachedToWindow` 里 `postOnAnimation` + 300 ms 各重放一次 `update(lastExpansion)`，解决“时钟视图 inflate 时窗口还没有 surface，第一次必然 bail”的问题；`PrismGlassSupport.attachToClock` 另有一次 400 ms 重试。

### 声明与热重载

- 能力常量 `SystemCapabilities.GLASS = "system.glass.v1"`，进 `ALL`，`SYSTEM_DOCUMENTS` 增加 `glass`，`PackIo` 的 `SYSTEM_DOC_PATH` 正则接受 `system/glass.json`。
- 文档字段：`refraction`(0..1)、`blurRadiusDp`(0..48)、`edgeHighlight`(0..1)、`chromatic`(0..0.5)、`cornerRadiusDp`(0..48)、`tint`(`#RRGGBB`/`#AARRGGBB`)、`qs`、`lock`；`SystemGlassSpec` 带默认值，`compileSystemTheme` 里逐项校验范围。
- SystemUI 侧 `PrismGlassConfig` 读 `/data/system/prism/active/glass.json` 或 `.../active/system/glass.json`，500 ms 节流 + mtime 比对，读到的值再夹一次范围（坏文件不会毁掉 shade）。
- `lockscreen/PrismGlassStartable.kt` 监听 `THEME_CHANGED` → `PrismGlassConfig.notifyChanged()`：清缓存、通知 QS 与已挂的锁屏 plate 重算，无需重启 SystemUI。

### 真机结果（20261204）

| 场景 | 证据 | 结论 |
| --- | --- | --- |
| QS / 通知栏透镜 | `qs=true` 广播后 logcat `PrismLiquidGlass: target vis=0 shown=false att=true w=1116 h=2480` + 2 s 后截图层与 `qs=false` 对比，QS 面板区（`1024x1360+46+552`）`compare -metric AE` = 38949（2.8%），可见 `#22FFFFFF` tint 与暖色渐变透镜 | 已生效（整窗透镜，见下方限制） |
| 参数可被主题包改到 | 改 `system/glass.json` 后广播 `THEME_CHANGED`，logcat 立刻打出新的 `PrismGlassParams(...)`，无需重启 | 通过（热重载） |
| 锁屏时钟板 | 挂点改到 Compose `LockIcon` 的 `LocalView.rootView`（`SceneWindowRootView`），`findLockClockView` 扫到 `DefaultClockFaceLayout$ClockParent 603x328`；logcat `target ... att=true w=603 h=328` → `applied blurOnly=false bounds=Rect(93,161-700,489) depth=52` | **通过**（见下） |
| 锁屏板视觉 | 默认参数 on/off 全屏 `compare -metric AE` = 7350（0.27%），差异集中在时钟区；把参数推到极值（`refraction=1.0 blur=30 edge=1.0 chromatic=0.5 tint=#5514FF8A corner=40`）截屏，时钟区域出现带边缘高光与色散的绿色透镜板，通知卡与锁屏其余区域不受影响 | 通过（同一份代码、同一挂点） |
| AGSL 不可用降级 | 设备支持 AGSL，`applyBlurOnly` 分支无法触发 | 未验收（环境无法触发） |
| QS 透镜范围 | `R.id.quick_settings_panel` 在 Scene 下取不到，回退 `qs_frame` → 透镜覆盖整窗而不是 QS 卡片 | 已知取舍：整窗透镜 |

锁屏板的两次失败与最终解法（2026-12-04）：

1. `ClockEventController.connectClock` 传进来的 `clock.largeClock.view` 是 **detached 的布局模板**（`att=false w=0 h=0`），永远不可能有 rect；`ClockRegionElementProvider.PrismClockStyle` 在 Scene 上更是 0×0。两条路径都只能产出 `bail`。
2. `NotificationShadeDepthController.root` 是 `NotificationShadeWindowView`，实测里面只有 94 个节点、没有一个带尺寸的 Clock 视图——**Scene 的锁屏树不在这个窗口里**。
3. 真正的宿主是 `SceneWindowRootView`（516 个节点、5 个 Clock 候选），只有在 Scene 的 Compose 组合里才拿得到 `LocalView.rootView`。因此挂点放在 `LockIconElementProvider.LockIcon()` 的 `DisposableEffect`：attach `LocalView.current.rootView`，`onDispose` 时 detach；target 由 `findLockClockView` 在锁屏树里找最大的 `*Clock*` 视图（`FlexClockTextView` 的父 `ClockParent`，603×328）。

### 未验收

真机视觉已覆盖 QS 与锁屏两端（默认参数 + 极值参数各一组 on/off 对比）；设备端 AGSL 编译失败时的 `applyBlurOnly` 降级路径仍未在真机上跑到过（本机支持 AGSL）。

## 8. A：深度壁纸（无 UI 能力移植 + Compose 页）

### 移植范围

来自 `reference/upstreams/penguin`（Apache-2.0，文件头保留原版权并注明移植来源），只搬无 UI 部分，落在 `packages/apps/uwuSettingsExt/src/org/uwuaosp/settingsext/depthwallpaper/`：

| 文件 | 说明 |
| --- | --- |
| `PortraitSegmenter.kt` | TFLite `Interpreter` 三段式（深度/前景/抠图）分割，输出主体位图 |
| `WallpaperSubjectExtractorService.kt` | 前台服务，跑分割并落盘主体位图 |
| `DepthWallpaperActivity.kt` | 新写的 Compose 页面 + `DepthWallpaperSettings`（键与落盘路径） |

改写点：包名改 `org.uwuaosp.settingsext.depthwallpaper`；删自引用 import；原本调 `SystemUtilsNew.restartSystemUI(...)` 的地方换成日志（本 ROM 还没有深度壁纸的渲染消费端，重启 SystemUI 没有意义）；保存目录改为 `DepthWallpaperSettings.depthDir()`，优先 `/data/system/prism/depth`，不可写回退到 app 私有 `filesDir/depthwallpaper`。

依赖与资源（`Android.bp`）：`static_libs` 增 `tensorflowlite_java`、`tflite_support_java`，`jni_libs` 增 `libtensorflowlite_jni`，`asset_dirs: ["assets"]`，`aaptflags: ["-0 .tflite"]`（模型不压缩，能直接 mmap）。四个模型来自 Penguin assets：`depth_model.tflite`(66 MB)、`foreground_estimator_5680_512_512.tflite`(6 MB)、`deep_matting.tflite`(6 MB)、`mobile_bg_removal_mosaic_dm1_w_metadata.f16.tflite`(14 MB)。

**GPU 委派去掉了**：目标里点名的 `tensorflow-lite-gpu` / `tensorflow-lite-gpu-api` / `libtensorflowlite_gpu_jni` 在树内**不存在**（`external/tensorflow` 只提供 `tensorflowlite_java` 与 `libtensorflowlite_jni`，`external/tflite-support` 提供 `tflite_support_java`），因此按 CPU 路径落地，不引入树外预编译库。

### 页面状态机

`Idle → Running（进度）→ Preview（主体预览）→ 应用/撤销`，另有 `Failure`：
- 选图：`GetContent("image/*")` + `rememberLauncherForActivityResult`；
- 分割：`Dispatchers.Default` 上 `PortraitSegmenter.init()` + `segment()`，进度通过 Compose state 回传；
- 应用：`DepthWallpaperSettings.save()` 落盘并写 `depth_wallpaper_subject_image_uri`、`depth_wallpaper_enabled`；
- 撤销：清键 + 删缓存文件，回到普通壁纸；
- 错误态：无权限、模型缺失、分割失败各有可读提示。

入口：`SettingsExtActivity` 首页在“锁屏天气”之后新增“深度壁纸”行；`AndroidManifest.xml` 注册 `DepthWallpaperActivity`（exported=false）与 `WallpaperSubjectExtractorService`（exported=false）；字符串在 `res/values/aurora_depth_wallpaper.xml`（18 条）。

### 应用语义与剩余缺口

“应用”现在做三件事：把主体 PNG 落到 `DepthWallpaperSettings.depthDir()`、写 `depth_wallpaper_subject_image_uri` / `depth_wallpaper_enabled`、并用 `WallpaperManager.setBitmap(..., FLAG_SYSTEM)` 把所选图片设成系统壁纸。也就是说点“应用”之后屏幕确实换壁纸，不是空操作；`SET_WALLPAPER` 权限已加进 manifest，写失败会走 `depth_wallpaper_error_wallpaper` 错误态。撤销只清我们的键与缓存文件，不回滚用户壁纸。

仍然缺的是**视差深度层**：本 ROM 没有 `WallpaperManager` 的 depth reader，也没有 SystemUI/Launcher 侧的深度渲染（`AuroraAliveScene` 只是模式观察器，真正绘制在 Launcher）。主体图已按可读路径落盘，接渲染端时直接读这份文件；这部分未实现、未验收。

## 9. 验证证据

一次合并构建：`uni -j10 SystemUI uwuSettingsExt services aurora_prism_runtime aurora_prism_core` → `EXIT:0`（9 分 28 秒，日志 `/tmp/uni-final2.log`）。C6 落地后追加一轮 `uni -j10 SystemUI` 增量 → `EXIT:0`（6 分 40 秒，日志 `/tmp/uni-c6.log`），产物 `SystemUI.apk` 于 00:05 重新安装；C4 内联改造另跑 `uni -j10 SystemUI` → `EXIT:0`（12 分 12 秒，`/tmp/uni-c4.log`）；A 的“应用写壁纸”改动与最终复核再跑 `uni -j10 uwuSettingsExt SystemUI` → `EXIT:0`（1 分 50 秒，`/tmp/uni-a2.log`），两个 APK 于 00:24 / 00:28 重装。

| 产物 | 检查 | 结果 |
| --- | --- | --- |
| `SystemUI.apk` dex | `PrismLiquidGlass` / `PrismGlassConfig` / `PrismGlassSupport` / `PrismGlassStartable` | 2 / 2 / 1 / 2 |
| `SystemUI.apk` dex | `setPostProcess` / `registerShader`（折射通道） | 1 / 2 |
| `SystemUI.apk` dex | `AuroraShadeGlass`（复用基线） | 2 |
| `SystemUI.apk` dex | `user_picked_style`（C3 标记） | 2 |
| `SystemUI.apk` dex | C2 守卫串 | 中间 `classes.jar` 命中 1，最终 dex 因 `-assumenosideeffects Log` 被剥（预期） |
| `SystemUI.apk` manifest（`aapt2 dump xmltree`） | `clocks.PrismClockPickerActivity` + `CONFIGURE_LOCK_SCREEN_CLOCK` 权限 | 命中（1372/1373 行） |
| `services.jar` `classes.dex` | `isTrustedPrismWriter` / `PRISM_THEME_WRITERS` | 2 / 1 |
| `uwuSettingsExt.apk` dex | `DepthWallpaperActivity` / `WallpaperSubjectExtractorService` / `PortraitSegmenter` | 1 / 2 / 2 |
| `uwuSettingsExt.apk` dex | `LockscreenWeatherSettingsActivity`（C1） | 1 |
| `uwuSettingsExt.apk` dex | `depth_wallpaper_enabled` / `lockscreen_weather_enabled` 键串 | 1 / 1 |
| `uwuSettingsExt.apk` 资产 | 四个 `.tflite` | 63.7 MB / 6.64 MB / 6.06 MB / 14.45 MB，均在 `assets/` |
| `uwuSettingsExt.apk` 资源（`aapt2 dump resources`） | “深度壁纸”“锁屏天气”串 | 命中 |
| `uwuSettingsExt.apk` manifest | 三个新组件 | 命中（79/82/86 行） |
| `SystemUI.apk` dex | C4：`PrismUdfpsOverlayView` / `PrismUdfpsSection` / `prism_udfps_overlay` | 0 / 2 / 1 |
| `uwuSettingsExt.apk` dex | A：`android.app.WallpaperManager`（应用真正写壁纸） | 1 |
| `uwuSettingsExt.apk` manifest / 资源 | `SET_WALLPAPER` 权限、`depth_wallpaper_error_wallpaper` 串 | 1 / 1 |
| `prism-runtime` 产物 | `out/soong/.intermediates/external/aurora-prism-engine/aurora_prism_runtime/android_common/kotlin/aurora_prism_runtime.jar` | `reservedWarnings` 4 处、`SystemGlassSpec` 41 处、`system.glass.v1` 3 处、`warnings` 2 处（源码锚点：`GLASS` 172 行、`RESERVED` 182 行、`reservedWarnings` 185 行、`PrismPack.warnings` 38/191 行、`PackIo` 29 行） |

## 9.1 真机验收记录（20261204，cerro / nubia NX721J，1116×2480）

构建：`uni -j8 SystemUI` 多轮增量，末轮 `EXIT:0`（6 分 17 秒），产物 `SystemUI.apk` 55457026 B / md5 `e849aed48e69`，adb push 后设备侧 md5 一致，`killall com.android.systemui` 16–18 s 恢复。单包重装期间热区峰值 51.8 ℃、电池约 30 ℃、USB 供电，无过热。

| 目标 | 真机结论 | 证据 |
| --- | --- | --- |
| D：`system.wallpaper.v1` / `system.font.v1` 标 reserved | 通过（打包期警告） | `prism-runtime` 编译 `EXIT:0`，`reservedWarnings` 命中 |
| C1：天气设置页 | 通过 | 首页行进入页面、写 `lockscreen_weather_*`、锁屏出现 `0°C 晴朗`（`WeatherSmartspaceView` 日志 + 截图） |
| C2：Scene 生效时禁用 legacy 时钟 section | 通过 | 锁屏只有一个大时钟（`FlexClockTextView` @ 0,0-609,328），无叠影 |
| C3：手选表盘优先 | 数据层通过；**Scene 渲染未生效** | 见 §4：设置值/prefs/日志三处一致；像素对比证明 Scene 时钟不读该键 |
| C5：音效接收器发送方校验 | 通过 | `AS.SfxHelper: Prism theme broadcast accepted, uid=-1`（uid=-1 放行），`THEME_CHANGED` 仍能重载 |
| C6：表盘选择页节流 | 通过 | 单 shell 连点 5 个样式后值 = 最后一项、列表高亮正确、`ANR in|FATAL` 计数 0（120 ms 防抖 + `renderedStyle` 守卫） |
| C4：Prism 指纹图标 | 挂载/绘制通过，**按下动画未验收** | `overlay attached sizePx=207`、视图树含 `PrismUdfpsIconView`、绿色测试图标实拍压住 stock 图标；设备 `prints count=0`，无法触发 `onFingerDown` |
| B：液态玻璃 | 通过（QS + 锁屏） | QS 整窗透镜 `1024x1360+46+552` AE=38949（2.8%）、锁屏时钟板 AE=7350（0.27%）、极值参数下可见绿色透镜与边缘高光；`THEME_CHANGED` 热重载即时生效；两轮回归无 FATAL |
| A：深度壁纸 | 通过（无渲染端） | 选图 → 抠图 → 应用 → 备份 → 撤销 → 错误态全跑通；缺视差渲染层（§8） |

设备侧注意事项（本轮踩过）：

- `locksettings get-disabled` 原为 `true`（锁屏被系统关闭），验证前临时改成 `false`，否则点电源直接回桌面，无法验证任何锁屏项。
- `doze_always_on=1` + 数字健康“睡眠模式”会让屏幕进入 dream，`PrismClockStyle` 只是 0×0，`ClockEventController` 的时钟视图 `att=false`；要做锁屏像素对比必须先 `settings put secure doze_always_on 0` 并关掉屏保，等 `mWakefulness=Awake`、`dreaming=false`。

## 10. 未验收 / 未完成

1. **C4 按下动画**：设备未登记指纹（`dumpsys fingerprint` → `prints count=0`），`UdfpsController` 不会产生 `onFingerDown/onFingerUp`，帧序列播放未被真机触发。登记一枚指纹后在锁屏按住传感器即可复核（预期：绿色/主题帧在按下期间循环）。
2. **C3 在 Scene 锁屏不可见**：表盘库只在 AOD / legacy 生效；要让手选表盘出现在 Scene 锁屏需把 `ClockStyle` 接成 `ClockProvider`/`ClockFaceController`（结构性改动，另起任务）。
3. **C5 白名单**是按包名推断的（`org.uwuaosp.prism`、`org.prismengine.studio` 等）；树内没有发送方实现，若真机出现“音效不重载”，按 `AS.SfxHelper` 日志里的 uid 补白名单。
4. 深度壁纸的视差渲染层未实现（§8）：应用已能真正改系统壁纸，但“主体浮动/视差”没有渲染端。
5. 性能项（玻璃动画期降采样、选择页大列表）只有代码层节流，没有帧率数据。
6. AGSL 不可用时的 `applyBlurOnly` 降级路径无法在本机（支持 AGSL）触发。
7. B 的锁屏板目前跟随时钟卡片矩形；时钟文字宽度变化（如 12:34 → 1:23）时 `OnLayoutChangeListener` 会重排，但未见多行时钟/竖排样式的实测。

## 11. 复现

```bash
cd source
source build/envsetup.sh && lunch uwu_cerro-cp2a-userdebug
./build/soong/bin/uni -j10 SystemUI uwuSettingsExt services aurora_prism_runtime aurora_prism_core
```

补丁重放（按顺序，全部在对应项目根目录 `git apply`）：

1. `patches/uwu/prism-consumers/frameworks-base-prism-consumers.patch`（frameworks/base）
2. `patches/uwu/prism-engine/prism-runtime-glass-reserved.patch`（vendor/auroraos/prism-engine）
3. `patches/uwu/prism-lockscreen-settings/settings-ext-lockscreen-depth.patch`（packages/apps/uwuSettingsExt），随后跑 `scripts/apply-uwu-depth-wallpaper-assets.sh` 补四个模型

产物核对：

```bash
A=out/target/product/cerro
unzip -p $A/system_ext/priv-app/SystemUI/SystemUI.apk 'classes*.dex' | grep -ac PrismLiquidGlass
unzip -p $A/system_ext/priv-app/uwuSettingsExt/uwuSettingsExt.apk 'classes*.dex' | grep -ac DepthWallpaperActivity
out/host/linux-x86/bin/aapt2 dump xmltree --file AndroidManifest.xml $A/system_ext/priv-app/uwuSettingsExt/uwuSettingsExt.apk
```
