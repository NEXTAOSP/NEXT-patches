# PrismEngine 系统级主题能力选型与适配评估

> **日期**：2026-11-28  
> **适用范围**：AuroraAOSP 集成 PrismEngine（`/data/OpenMIUI/`）时的系统级主题能力选型  
> **架构基准**：`/data/OpenMIUI/docs/prism-engine-architecture.md` · `prism-pack-v1.md` · `prism-aosp-integration.md` · `AGENTS.md`

---

## 1. 评估基准：PrismEngine 的五条设计铁律

判断一个开源 ROM 主题项目是否适合 PrismEngine，不看“功能列表有多长”，而看它是否契合以下五条核心原则：

1. **许可纯净（Apache-2.0 红线）**：PrismEngine 全仓（`:prism-core`、`:prism-runtime`、`:prism-studio`）统一 Apache-2.0，可直接进入 AOSP `external/` 或 `packages/`。**严禁引入 GPL 代码**（如 Iconify、Substratum、SukiSU Manager 派生代码）。
2. **声明式数据驱动，拒绝枚举堆砌**：PrismEngine 主张“宿主写语义、主题定架构”。凡是靠在 SystemUI/Settings 里写死 `style = 0/1/2/3/4` 分支，或在 `vendor_addons` 里预编译几十个静态 RRO APK 拼装的方案，都违背动态 `.prism` 包理念。
3. **动态包上传与跨进程热更**：用户上传一个 `.prism` 包（含 `resources/<sha256>.*`）即可原子替换 `/data/system/prism/active.prism` 并跨进程生效，无需重编系统镜像、无需 Root。
4. **沙盒安全、零捕获 120fps 与可回退**：主题包只允许声明式 JSON、有界字节码与静态媒体资源（PNG/WebP/TTF/OTF/OGG 等），**禁止可执行 DEX / SO / Xposed Hook / Magisk 模块**；异常时由 `SafeBootGuard` 一键退回内置 MD3E 基线。
5. **单一收口，复用 AOSP 原生系统服务**：不把 5 套互不兼容的自定义 Settings 页面和外部独立 APK（如 OmniStyle）硬塞进系统，而是由 Prism 特权桥接层统一解析 `.prism` 包，分发给 AOSP 原生系统服务（`ThemeEngine`、`FontManager`、`SoundEffectsHelper`、`RingtoneManager`、`VibratorManager`、`WallpaperManager`、`SystemUI`）。

---

## 2. 选型总览矩阵

| 能力领域 | 最契合 Prism 的参考项目 | 契合度 | 采纳策略 | 不推荐直接照搬的方案 |
|---|---|---|---|---|
| **底层资源引擎 & 主题分发** | **AxionOS `ThemeEngine`** + **AlphaDroid `AlphaVisuals`** | ★★★★★ | **直接借鉴架构**（Apache-2.0）：将 `ThemeEngineManagerService` 改造为消费 `.prism` 内容寻址资源 | Substratum（GPL + 需设备端编译 APK）、Iconify（GPL + Root/Xposed） |
| **用户上传自定义字体** | **AxionOS `ExternalFontInstaller`**（RisingOS 有完整移植） | ★★★★★ | **直接复用机制**（Apache-2.0）：基于 AOSP 原生 `FontManager.updateFontFamily()`，无缝对接 `.prism` 内 `TTF/OTF` | 静态 `vendor_addons` 字体 RRO 包、Magisk `custom_font_installer` |
| **系统整体图标包（可上传）** | **AxionOS `ThemeEngine`** + **AOSP `FabricatedOverlay`** | ★★★★☆ | **动态拦截/注入**：以 `ThemeEngine` 按语义名/资源名重定向，直接加载 `.prism` 图标资源 | uwuAOSP 静态编译 PUI RRO（无法用户上传更换）、Iconify 动态编译方案 |
| **QS 面板样式修改** | **PrismEngine 自研（Compose QS / 语义槽位）** + 参考 **AlphaDroid** 参数化项 | ★★★★☆ | **契合度分水岭**：传统 XML QS 仅保留少量透明/模糊/形状桥接；长期走 Compose QS 接入 `:prism-core` 实现拓扑级变形 | RisingOS `qs_panel_style` / `qs_tile_ui_style` 硬编码枚举 + 几十个静态 RRO |
| **QS 顶部图片** | **AlphaDroid / crDroid `QsHeaderImageSettings` 本地选图通路** | ★★★★☆ | **仅取 `file_header_select` 本地图片渲染链**，图片收进 `.prism` 的 `resources/` | `OmniStyle` 独立 APK（多装一个无用静态图包 App，违背单一收口） |
| **全场景系统音效** | **AOSP `SoundEffectsHelper` + `Settings.Global` + `RingtoneManager`**（参考 RisingOS 锁屏/解锁配置） | ★★★★★ | **原生扩展最干净**：`SoundEffectsHelper` 加一层 Prism 音效目录覆写 + `SoundPool` 热重载，统一收口所有音效 | 靠 Xposed Hook SystemUI 改音效、或只改铃声不管点击/锁屏音效 |
| **指纹图标与动画（UDFPS）** | **AlphaDroid / RisingOS `UdfpsIconPicker` 渲染链** + **AxionOS `AxThemeStore` 动画思路** | ★★★★☆ | **去静态包、改文件流加载**：图标读 `.prism` 矢量/PNG，动画优先接入 Prism `Motion VM` 或轻量帧序列 | 预编译塞满 `vendor_addons` 的静态 UDFPS 资源 APK |
| **振动与触感效果** | **AOSP `VibrationEffect.Composition` / `createWaveform`** + 参考 **RisingOS `haptics_settings`** | ★★★★★ | **声明式 `haptics.json`**：把波形与线性马达原语做成 `.prism` 能力项，替代写死枚举 | crDroid/EvoX 仅支持来电单一项 `ms,ms,ms` 字符串 |
| **桌面图标包 & 壁纸** | **AOSP `WallpaperManager`** + **Launcher3 图标包接口** | ★★★★★ | **原生桥接**：`.prism` 声明壁纸与桌面图标映射，应用时一键同步到系统原生服务 | 另起炉灶重写壁纸服务 |

---

## 3. 逐项深度评估与取舍理由

### 3.1 底层主题引擎与主题商店：选 AxionOS `ThemeEngine` + `AlphaVisuals`，弃 Iconify / Substratum

- **为什么高度契合**：
  - 本地源码 [ThemeEngine.java](file:///data/AuroraAOSP/reference/alphadroid/frameworks_base/core/java/android/content/res/ThemeEngine.java) 与 [ThemeEngineManagerService.java](file:///data/AuroraAOSP/reference/alphadroid/frameworks_base/services/core/java/com/android/server/theme/ThemeEngineManagerService.java) 均为 **Apache-2.0**，运行在 `system_server` 内，免 Root、免 Xposed，且支持按类别（`android`、`systemui`、`settings`、`wifi_icon`、`signal_icon`、`battery_style`、`font` 等）统一管理。
  - [AlphaVisuals](file:///data/AuroraAOSP/reference/alphadroid/AlphaVisuals) 本身就是纯 Jetpack Compose 编写的主题商店（借鉴自 `AxThemeStore`），其目录结构、预览模型、Monet 联调可以直接作为 `:prism-studio` 商店页的参考。
- **为什么不能直接照搬**：
  - `AlphaVisuals` / `AxThemeStore` 本质上仍是**传统 RRO Overlay 管理器**（依赖 `OverlayManager` 开关预装或下载的静态 APK），无法做到 PrismEngine 的布局拓扑重排和 Motion VM。
  - **正确融合方式**：UI 壳与商店交互完全由 `:prism-studio` 自举实现；底层对非 Compose 的传统系统进程（旧 View 体系的 SystemUI 状态栏图标、Settings 图标等），借用 `ThemeEngineManagerService` 的系统服务钩子，直接从 `/data/system/prism/active.prism` 读取资源。
- **明确淘汰**：
  - `Mahmud0808/Iconify`（GPLv3 + 依赖 Magisk/KernelSU/LSPosed，与 Prism 的免 Root 沙盒与 Apache-2.0 红线冲突）。
  - `substratum/substratum`（GPLv3 + 设备端跑 `aapt2` 编译安装大量临时 RRO APK，慢、易残留、升级系统易崩溃）。

---

### 3.2 字体修改：直接采纳 AxionOS `ExternalFontInstaller` 机制

- **本地参考**：[ExternalFontInstaller.kt](file:///data/AuroraAOSP/reference/risingos/Personalizations/src/com/rising/settings/fragments/ui/fonts/ExternalFontInstaller.kt)（版权属 AxionOS，Apache-2.0）。
- **为什么与 PrismEngine 绝配**：
  1. `prism-pack-v1.md` 的 `resources/<SHA-256>.<ext>` **已经原生支持并校验 `.ttf` 和 `.otf`**。
  2. `ExternalFontInstaller` 完全使用 Android 12+ 原生 `FontManager.updateFontFamily()` + `FontFileUpdateRequest` + `FontFileUtil.getPostScriptName()`，不需要 Root，不需要修改 `/system/fonts`，也不需要为每个字体编译一个 Overlay APK（只需系统内置 1 个固定占位字体 Overlay）。
  3. 回退极其干净：`fontManager.clearUpdates()` 一行代码即可恢复默认字体，完美契合 Prism 的 `SafeBootGuard` 紧急回退机制。

---

### 3.3 系统整体图标样式（类 uwuAOSP PUI，支持上传包更换）

- **uwuAOSP PUI 的局限**：uwuAOSP 是把天伞桜 PUI 图标打成**静态编译的 RRO Overlay** 放进系统分区，用户只能在“默认 / PUI”之间二选一，无法上传自己的图标包。
- **契合 PrismEngine 的两种推荐路线**：
  1. **首选：扩展 `ThemeEngine` 资源拦截层**：在 `ThemeEngineManagerService` 中支持从 `/data/system/prism/active/` 解压后的内容寻址目录按 `targetPackage + drawableName`（如 `com.android.systemui/ic_qs_wifi`、`android/ic_settings_*`）直接返回 `Drawable`/`Bitmap`，支持 PNG/WebP/VectorDrawable XML。用户只要在 `.prism` 包里放入 `system_icons.json` + 对应资源即可热切换整套系统图标，**无需生成或安装任何 APK**。
  2. **备选：AOSP 原生 `FabricatedOverlay`**（Android 12+ `OverlayManagerTransaction.Builder().registerFabricatedOverlay()`）：适合覆写纯色、尺寸、整型等标量资源；但对海量位图/矢量图标支持不如 `ThemeEngine` 直接拦截灵活。
- **建议**：标量/颜色用 `FabricatedOverlay` 或 Monet，系统图标（状态栏、QS、设置二级图标）用 `ThemeEngine` 拦截 `.prism` 资源，两者互补且 100% Apache-2.0、免 Root。

---

### 3.4 QS 面板样式修改：警惕“静态枚举陷阱”，走分阶段演进

- **为什么不推荐直接照搬 RisingOS 的 `qs_panel_style`**：
  - RisingOS 的 `qs_panel_style` 和 `qs_tile_ui_style`（[rising_settings_qs.xml](file:///data/AuroraAOSP/reference/risingos/Personalizations/res/xml/rising_settings_qs.xml)）是在 `frameworks_base` 和 `vendor_addons` 里硬编码十几个风格枚举和对应静态 RRO APK。这与 PrismEngine “禁止写死 `themeId`/风格枚举、让主题自己定义架构”的哲学背道而驰，且极难维护、升级 Android 大版本时冲突爆炸。
- **契合 PrismEngine 的两阶段策略**：
  - **短期（兼容现有 SystemUI）**：只采纳 **AlphaDroid** 的**连续参数化能力**（[alpha_settings_quicksettings.xml](file:///data/AuroraAOSP/reference/alphadroid/AlphaSettings/res/xml/alpha_settings_quicksettings.xml) 中的磁贴形状 `qs_tile_icon_shape`、背景不透明度 `qs_panel_scrim_alpha`、模糊强度 `qs_panel_blur_intensity`、圆角/间距），把这些参数映射为 `.prism` 的 `apps/com.android.systemui/tokens.json`，由 SystemUI 订阅 `SystemThemeObserver` 实时消费。
  - **长期（真正的 Prism 形态）**：将 AuroraAOSP 的 Compose QS 面板直接接入 `:prism-core` 语义原语（把 QS 磁贴声明为 `PrismCollection(role = PrimaryControls)` + `toggleItem`/`sliderItem`），这样切换 `win10-metro` 主题时，QS 面板也能直接变成 Metro 磁贴网格 + 3D Tilt，而不是换个圆角框。

---

### 3.5 QS 顶部图片：只取 AlphaDroid 的本地图片渲染链，舍弃 `OmniStyle`

- **为什么舍弃 `OmniStyle`**：`org.omnirom.omnistyle` 是一个塞满静态图片资源的独立 APK，与 PrismEngine 统一由 `.prism` 包承载资源的设计重复且臃肿。
- **采纳部分**：参考 [QsHeaderImageSettings.java](file:///data/AuroraAOSP/reference/alphadroid/AlphaSettings/src/com/alpha/settings/fragments/quicksettings/QsHeaderImageSettings.java) 中 `file_header_select` 到 SystemUI `StatusBarHeaderView` 的渲染链路（高度、暗角/阴影、按时间切换多张图的 Daylight 逻辑），将其数据源改为读取 `.prism` 包的 `system/qs_header.json`（支持单图或按时间段映射多张 `resources/<sha256>.webp`），并支持用户在 Prism Studio 里直接选图覆盖。

---

### 3.6 全场景系统音效（来电、通知、闹钟、锁屏、解锁、点击等）

- **为什么最适合自研桥接而非照搬某个 ROM**：
  - 开源 ROM（如 RisingOS 的 [rising_settings_themes.xml](file:///data/AuroraAOSP/reference/risingos/Personalizations/res/xml/rising_settings_themes.xml#L40-L54)）通常只做了 `lock_sound` / `unlock_sound` 的下拉列表，**覆盖不全且仍依赖预装音频文件**。
  - 而 AOSP 原生音效链路非常干净，只需一个轻量的 `PrismAudioBridge` 即可覆盖全部场景：
    1. **来电 / 通知 / 闹钟**：调用 `RingtoneManager.setActualDefaultRingtoneUri()`，指向主题音频（支持回退到应用前的默认 URI）。
    2. **锁屏 / 解锁 / 信任解锁 / 充电 / 低电量**：写入 `Settings.Global`（`lock_sound`、`unlock_sound`、`trusted_sound`、`charging_sounds_enabled`、`wireless_charging_started_sound` 等），指向 `/data/system/prism/active/audio/*.ogg`。
    3. **点击 / 按键 / 导航 / 返回 / 删除等全部 UI 交互音效**：在 `frameworks/base/services/core/java/com/android/server/audio/SoundEffectsHelper.java` 中增加 1 个轻量钩子——加载音效资产前优先检查 `/data/system/prism/active/audio/effects.json` 映射表，并在收到 `org.prismengine.action.THEME_CHANGED` 时触发 `SoundPool` 热重载。
- **与 `.prism` 协议的契合点**：只需在 `prism-pack-v1` 的静态资源白名单里新增 `.ogg`（建议限制单文件体积，防止主题包膨胀），在 `manifest.json` 增加可选能力 `"system.audio.v1"`，安全且可一键还原。

---

### 3.7 指纹图标与动画（UDFPS）

- **参考项目**：AlphaDroid / RisingOS 的 `UdfpsIconPicker` 与 `UdfpsAnimation`（本地：[UdfpsIconPicker.kt](file:///data/AuroraAOSP/reference/alphadroid/AlphaSettings/src/com/alpha/settings/fragments/lockscreen/udfps/UdfpsIconPicker.kt)、[UdfpsAnimation.kt](file:///data/AuroraAOSP/reference/alphadroid/AlphaSettings/src/com/alpha/settings/fragments/lockscreen/udfps/UdfpsAnimation.kt)）。
- **契合 Prism 的改造方式**：
  - **去掉静态 APK 扫描**：原版实现靠扫描 `vendor_addons` 里预装的 `UdfpsIcons` / `UdfpsAnimations` APK。改为在 SystemUI 的 UDFPS 视图层支持从 `/data/system/prism/active/udfps/` 加载静态 PNG/WebP/VectorDrawable 作为指纹图标。
  - **动画轻量化**：支持帧序列（与 Prism 已验证的 `HoldIcon` 帧序列一致）或由 Prism `Motion VM` 驱动的参数化光效动画（如水波纹、脉冲光环），避免在锁屏引入高耗电的大体积动图。

---

### 3.8 振动与触感效果

- **参考项目**：
  - RisingOS 的分场景触感开关与强度模型（[haptics_settings.xml](file:///data/AuroraAOSP/reference/risingos/Personalizations/res/xml/haptics_settings.xml)）。
  - crDroid / Evolution X 的来电自定义波形（`custom_ringtone_vibration_pattern`）。
- **契合 Prism 的升级设计**：
  - 在 `.prism` 包中定义声明式 `system/haptics.json`（能力门控 `"system.haptics.v1"`），覆盖两类配置：
    1. **交互触感原语**：用 Android 11+ `VibrationEffect.Composition` 原语（`CLICK`、`TICK`、`THUD`、`SPIN`、`QUICK_RISE`、`QUICK_FALL` + 缩放比例与延迟）声明点击、开关拨动、QS 磁贴、亮度/音量滑块、返回手势、指纹成功/失败的触感配方。
    2. **来电/通知波形**：标准毫秒数组 + 振幅数组（`VibrationEffect.createWaveform(timings, amplitudes, repeat)`）。
  - **硬件降级保障**：对不支持 `PRIMITIVE_*` 原语的旧马达设备，自动通过 `Vibrator.areAllPrimitivesSupported()` 检测并降级为标准时长波形，符合 AuroraAOSP“共用能力与硬件能力检测分离”的原则。

---

### 3.9 桌面图标包 & 系统壁纸

- **原生已完备，只需协议收口**：
  - `.prism` 包的 `system/wallpaper.json` 可声明锁屏/桌面静态壁纸（或引用 AuroraAliveWallpaper 场景配置），应用主题时调用 `WallpaperManager` 写入并记录旧壁纸以便还原。
  - 桌面图标包继续复用 Launcher3 现有图标包机制，同时在 `.prism` 的 `icons/launcher/` 中允许主题包直接提供应用图标映射（与 `.mtz` 导入器 `:prism-importers-legacy` 天然互通）。

---

## 4. 对 PrismEngine 架构的边界保护（重要）

把上述系统级能力接入 `/data/OpenMIUI/` 时，**必须守住模块分层边界**，避免把 `:prism-core` 污染成臃肿的“ROM 杂烩”：

```text
:prism-core          ← 保持绝对纯净（无头语义 UI + 零捕获 MD3E 基线），绝不引入任何 SystemUI/Audio/Vibrator/FontManager 依赖
:prism-runtime       ← 扩展 .prism 协议解析与校验（新增可选 capabilities：system.icons.v1 / system.font.v1 / system.audio.v1 / system.haptics.v1 / system.qs_header.v1 / system.udfps.v1）
:prism-system-bridge ← 【新增可选 AOSP 特权桥接模块，仅编译进 ROM】
                        负责将 active.prism 中的系统级声明分发到：
                        · ThemeEngineManagerService（系统小图标/状态栏图标）
                        · FontManager（自定义 TTF/OTF 字体）
                        · SoundEffectsHelper + Settings.Global + RingtoneManager（全套音效）
                        · VibratorManager / SystemUI Haptics（触感与振动波形）
                        · SystemUI（QS 顶部图、QS 参数、UDFPS 图标与动画）
                        · WallpaperManager / Launcher3（壁纸与桌面图标）
:prism-studio        ← 统一管理入口：导入 .prism / 单项混搭（只换字体/只换音效/只换图标包）/ 一键还原默认
```

这样设计有两个关键收益：
1. **第三方 Compose App 零负担**：普通 App 依然只依赖极轻量的 `:prism-core`，完全不受系统级主题能力影响。
2. **支持“整包应用 + 单项混搭”**：用户既可以一键套用完整的 `.prism` 主题，也可以在 Prism Studio 中单独上传一个 `.ttf` 字体、一个图标 ZIP、一张 QS 顶部图或一段锁屏音效——底层全部统一打包/合成为 `/data/system/prism/active.prism` 的覆盖层，**单一数据源、单一回退通路**。

---

## 5. 推荐落地优先级

1. **P0（最干净、立刻见效）**：
   - **自定义字体上传**（复用 AxionOS `ExternalFontInstaller` + `FontManager` API）
   - **QS 顶部图本地选图 + 参数化 QS 样式**（对接 SystemUI 现有 `BlurUtils` / 透明度 / 形状）
   - **壁纸 & 桌面图标包一键同步**
2. **P1（核心差异化能力）**：
   - **全场景自定义音效**（`RingtoneManager` + `Settings.Global` + `SoundEffectsHelper` 热重载钩子）
   - **系统整体图标包热替换**（引入并裁剪 AxionOS `ThemeEngineManagerService`，改为直接读取 `.prism` 图标资源）
3. **P2（精细化感官体验）**：
   - **UDFPS 自定义指纹图标与动画**（支持上传图标 + 轻量动效）
   - **声明式触感与振动效果**（`haptics.json` 驱动 `VibrationEffect.Composition` 与自定义来电波形）
   - **Compose QS 面板接入 `:prism-core`**（实现真正的跨拓扑 QS 变形）
