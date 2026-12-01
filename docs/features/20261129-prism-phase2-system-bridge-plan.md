# PrismEngine Phase 2 规划：系统级主题桥接（图标 / 音效 / 触感 / QS 顶部图 / UDFPS / 字体 / 壁纸）

> **日期**：2026-11-29  
> **前置基线**：Phase 1（PrismEngine 内置 + `SystemContracts` 协议 + `uwuComposeSettingsLib` 统一接入 + `Settings` 主页 `PrismShell` 投影）  
> **架构约束**：全仓 Apache-2.0（零 GPL）、免 Root / 免 Xposed、声明式 `.prism` 单一数据源、未启用时零开销、异常由 `SafeBootGuard` 一键回退。

---

## 0. 前置清障（Phase 1 编译收尾，优先处理）

在启动 Phase 2 代码前，需先解决 Phase 1 后台构建（`aurora-uwu-build-20261129-031932-135354`）暴露的唯一编译阻塞项：

- **根因**：`external/aurora-prism-engine/prebuilts/material-kolor-android.aar`（v5.0.1）由 Kotlin `2.4.0` 编译，而 uwuAOSP 17 的 `external/kotlinc` 期望 Kotlin metadata `2.2.0`，导致 `aurora_prism_core` 编译 `RecipeSurface.kt` 时无法解析 `rememberDynamicColorScheme`。
- **推荐修复**：在 `prism-core` 中移除对外部预编译 `material-kolor-android.aar` 的依赖，直接用纯 Kotlin 实现轻量的 `resolveSeedColorScheme(seedColor, isDark, isAmoled)`（约 80 行 HCT/Material3 调色板生成逻辑，或直接桥接 AOSP 内置 `monet`），彻底消除第三方 Maven AAR 与 AOSP `kotlinc` 版本的耦合，然后复跑 Phase 1 全部 11 个模块编译并确认全绿。

---

## 1. Phase 2 总体架构：单一特权分发面 + 6 条原生通道

Phase 2 的核心原则是**不污染 `:prism-core`**、**不安装多个互相打架的主题 App/静态 RRO APK**，而是建立单一的“协议解包 → 受控只读目录 → 原生系统服务消费”管线：

```text
AuroraPrismStudio（导入完整 .prism 或单项混搭：字体/图标/音效/QS图/指纹/触感/壁纸）
        │
        ▼  原子写入 + 校验
/data/system/prism/
├── active.prism                 # 完整未加密 .prism 归档（供 Compose 应用跨进程读取）
├── safe_mode.flag               # 紧急安全回退标记（存在时所有通道立即退回系统默认）
└── active/                      # PrismSystemBridge 解包出的受控只读资产视图（供非 Compose 系统服务零解析读取）
    ├── generation.txt           # 单调递增版本号，供快速缓存失效检查
    ├── icons/
    │   ├── system_map.json      # <targetPackage>/<drawableName> -> 相对路径
    │   ├── launcher_map.json    # <packageName> -> 相对路径
    │   └── *.png / *.webp
    ├── audio/
    │   ├── effects.json         # SoundEffectsHelper 音效键 -> 绝对路径
    │   └── *.ogg
    ├── haptics.json             # 交互原语 + 来电/通知波形
    ├── qs_header/
    │   ├── config.json          # 单图 / daylight 四时段 / heightDp / scrimAlpha / blurRadiusDp
    │   └── *.webp / *.png
    ├── udfps/
    │   ├── config.json          # icon / animationFrames / frameDurationMs / sizeDp
    │   └── *.png / *.webp
    └── wallpaper/
        └── *.webp / *.png
        │
        ▼  发送 org.prismengine.action.THEME_CHANGED（携带 generation）
┌───────────────────────────┬───────────────────────────┬───────────────────────────┐
│ frameworks/base (Core)    │ frameworks/base (Services)│ SystemUI & Launcher3      │
│ · ResourcesImpl 图标拦截   │ · SoundEffectsHelper 音效 │ · ShadeHeader QS 顶部图    │
│ · FontManager 字体更新     │ · RingtoneManager/Global  │ · DeviceEntry/UDFPS 图标   │
│                           │ · Vibrator 触感/波形解析   │ · Launcher3 桌面图标映射   │
└───────────────────────────┴───────────────────────────┴───────────────────────────┘
```

### 1.1 SELinux 与权限边界
- 落点：`source/vendor/uwu/sepolicy/private/`（参考 `/data/OpenMIUI/aosp/sepolicy/prism_theme.te`）。
- 新建类型 `prism_theme_data_file` 标记 `/data/system/prism(/.*)?`：
  - **写权限**：仅 `AuroraPrismStudio`（`platform_app` / 独立 domain）与 `system_server`（救援/清理）。
  - **只读权限**：`system_server`（`AudioService`/`VibratorManagerService`）、`system_ui`、`priv_app`、`platform_app` 及普通 `appdomain`（仅限读取 `icons/` 中公开资源或通过 `ResourcesImpl` 加载）。
- `AuroraPrismStudio` 增补特权白名单权限：`UPDATE_FONTS`、`WRITE_SECURE_SETTINGS`、`SET_WALLPAPER`、`CHANGE_OVERLAY_PACKAGES`（如需要）。

---

## 2. 六大系统通道精确落点与设计（基于 `source/` 实测）

### 2.1 系统字体通道（`system.font.v1`）
- **现状基础**：`packages/apps/uwuPrism/src/org/uwuaosp/prism/PrismFontPreferences.kt` 已验证 `FontManager` + `UPDATE_FONTS` 可用；`PrismPack` 已支持 `TTF/OTF` 校验。
- **Phase 2 实现**：
  - 在 `PrismSystemBridge` 新增 `PrismFontApplier`：解析 `.prism` 中 `tokens.json` 的 `font`（或 `system.font.v1` 声明）指向的 `resources/<sha256>.(ttf|otf)`。
  - 通过 `FontFileUtil.getPostScriptName()` + `FontFileUpdateRequest` + `FontManager.updateFontFamily()` 安装为系统默认无衬线字体族；若新主题未声明字体或触发回退，则调用 `fontManager.clearUpdates()` 还原默认。
  - **收益**：连传统 View 版 Settings、第三方 App、WebView、状态栏时钟等全部系统进程都能同步应用 `.prism` 字体。

### 2.2 全场景系统音效通道（`system.audio.v1`）
- **三层覆盖，全部走 AOSP 原生路径**：
  1. **来电 / 通知 / 闹钟**（`ringtone` / `notification` / `alarm`）：
     - 将 `.ogg` 写入受控音频目录并通过 `MediaStore` / `RingtoneManager.setActualDefaultRingtoneUri()` 应用；首次覆盖前把用户原有的默认 URI 持久化到 `prism_backup.json`，切换无音效主题或一键还原时精准恢复。
  2. **锁屏 / 解锁 / 信任解锁 / 充电**（`lock` / `unlock` / `trusted` / `charging` / `wirelessCharging`）：
     - 写入 `Settings.Global` 对应键（`lock_sound`、`unlock_sound`、`trusted_sound`、`charging_sounds_enabled`、`wireless_charging_started_sound`），指向 `/data/system/prism/active/audio/*.ogg`。
  3. **点击 / 按键 / 导航 / 返回 / 删除等全部 UI 交互音效**（`effects` 映射表）：
     - **精确修改点**：[SoundEffectsHelper.java](file:///data/AuroraAOSP/source/frameworks/base/services/core/java/com/android/server/audio/SoundEffectsHelper.java)
     - 在 `loadSoundAssetDefaults()` / `loadSoundAssets()` 加载 `Resource` 文件路径前，增加 `PrismAudioEffectsOverlay` 读取 `/data/system/prism/active/audio/effects.json`（按 `FX_KEY_CLICK` → `click`、`FX_KEYPRESS_STANDARD` → `keypress_standard` 等标准键映射）。
     - 在 `AudioService` 注册 `org.prismengine.action.THEME_CHANGED` 接收器，仅当 `audio/effects.json` 的 `generation` 变化时触发 `unloadSoundEffects()` + `loadSoundEffects()` 热重载 `SoundPool`。
     - 若文件缺失、损坏或存在 `safe_mode.flag`，自动无感回退到 `/product/media/audio/ui/` 原生音效。

### 2.3 声明式触感与振动通道（`system.haptics.v1`）
- **交互触感原语**（`interactions`：`click`、`toggle`、`qs_tile`、`slider`、`back_gesture`、`udfps_success`、`udfps_error`）：
  - 在 `frameworks/base` 提供轻量 `PrismHapticsResolver`：读取 `/data/system/prism/active/haptics.json`，将 `HapticPrimitiveStep`（`CLICK`/`TICK`/`LOW_TICK`/`THUD`/`SPIN`/`QUICK_RISE`/`QUICK_FALL`/`SLOW_RISE` + `scale` + `delayMs`）编译为 `VibrationEffect.Composition`。
  - **硬件能力检测与降级**：调用 `Vibrator.areAllPrimitivesSupported()`；若目标设备马达不支持某个原语，自动降级为 `VibrationEffect.createPredefined(EFFECT_CLICK/TICK)` 或 `createOneShot()`，绝不写死机型假设。
  - 在 SystemUI 的 QS 磁贴、亮度/音量滑块、返回手势和 UDFPS 反馈点优先查询 `PrismHapticsResolver.resolve(eventKey)`，未配置时保持原生触感不变。
- **来电 / 通知自定义波形**（`ringtoneWaveform` / `notificationWaveform`）：
  - 编译为 `VibrationEffect.createWaveform(timingsMs, amplitudes, repeat)`，接入来电与通知默认振动解析路径（未配置时保持原生）。

### 2.4 系统整体图标包热替换（`system.icons.v1`）
- **精确修改点**：
  - 新增 `frameworks/base/core/java/android/content/res/PrismIconRegistry.java`（进程内只读缓存，基于 `generation.txt` 按需刷新）。
  - 在 [ResourcesImpl.java](file:///data/AuroraAOSP/source/frameworks/base/core/java/android/content/res/ResourcesImpl.java) 的 `loadDrawableForCookie()` / `loadDrawable()` 入口加 1 个极简快速判断：
    - 未启用图标覆写时：单次 `volatile boolean` 判断直接跳过，**零分配、零 I/O**。
    - 启用图标覆写时：用 `getResourcePackageName(id) + "/" + getResourceEntryName(id)` 查内存哈希表，命中则从 `/data/system/prism/active/icons/` 解码 `BitmapDrawable`（带密度缩放与 LRU 缓存）返回。
- **覆写范围**：
  - `android`、`com.android.systemui`（状态栏 Wi-Fi / 信号 / 电池图标、QS 磁贴图标）、`com.android.settings`（设置二级图标）全部免编译 APK 热替换，彻底替代静态 PUI RRO。
  - `launcher` 映射表由 `Launcher3` 直接读取 `/data/system/prism/active/icons/launcher_map.json` 覆写桌面图标，无需额外安装图标包 APK。
- **安全与回退**：仅支持 PNG/WebP（禁止外部 XML/DEX），单图解码异常自动回退原生资源；切回默认或触发 `safe_mode.flag` 时立即清空内存表并通知配置刷新。

### 2.5 QS 顶部图片 & QS 样式参数（`system.qs_header.v1`）
- **精确修改点**：
  - [ShadeHeaderController.kt](file:///data/AuroraAOSP/source/frameworks/base/packages/SystemUI/src/com/android/systemui/shade/ShadeHeaderController.kt) 与 [ShadeHeaderViewModel.kt](file:///data/AuroraAOSP/source/frameworks/base/packages/SystemUI/src/com/android/systemui/shade/ui/viewmodel/ShadeHeaderViewModel.kt)
- **实现方式**：
  - 不引入 `OmniStyle` 独立 APK，完全由 `PrismQsHeaderController` 监听 `ACTION_THEME_CHANGED` 读取 `/data/system/prism/active/qs_header/config.json`。
  - 支持单图（`image`）与按时段自动切换（`daylight`：`morning` 06-12 / `afternoon` 12-18 / `evening` 18-22 / `night` 22-06），并消费 `heightDp`、`scrimAlpha`、`blurRadiusDp`（未开启时视图保持 `GONE`，0 额外绘制开销）。
  - **QS 面板样式参数**：读取 `.prism` 的 `apps/com.android.systemui/tokens.json`（圆角、不透明度、模糊强度），联动现有 `BlurUtils.kt`；不堆叠 RisingOS 式硬编码 `qs_panel_style` 枚举。

### 2.6 UDFPS 指纹图标与轻量动画（`system.udfps.v1`）
- **精确修改点**：
  - [DeviceEntryIconViewBinder.kt](file:///data/AuroraAOSP/source/frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/ui/binder/DeviceEntryIconViewBinder.kt)
  - [AlternateBouncerUdfpsViewBinder.kt](file:///data/AuroraAOSP/source/frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/ui/binder/AlternateBouncerUdfpsViewBinder.kt)
- **实现方式**：
  - 指纹图标：从 `/data/system/prism/active/udfps/` 加载静态 PNG/WebP 并按 `sizeDp` 适配；支持用户单独上传自定义图片。
  - 指纹按压动画：支持最多 48 帧的轻量帧序列（`animationFrames` + `frameDurationMs`）或基于 `motionFunction` 的轻量 Canvas 脉冲/波纹动效；熄屏 AOD 态默认关闭动效以保护功耗与防烧屏。

### 2.7 系统壁纸同步（`system.wallpaper.v1`）
- 在 `PrismSystemBridge` 中调用 `WallpaperManager.setBitmap(..., FLAG_SYSTEM / FLAG_LOCK)` 同步 `.prism` 内的桌面/锁屏壁纸，并支持在应用前勾选是否覆盖当前壁纸（避免破坏用户正在使用的 `AuroraAliveWallpaper` 动态壁纸）。

---

## 3. `:prism-studio` 单项混搭工作流

为了满足“既能整包换主题，也能单独上传一个字体/图标包/音效/QS 顶部图/指纹图标”的需求，在 `AuroraPrismStudio` 新增「系统自定义 / 混搭」分区：

- 用户任意上传单项资产（`.ttf`/`.otf`、图标 ZIP、`.ogg`、PNG/WebP）时，Studio 不直接零散写系统配置，而是将其合并到当前草稿 `.prism` 的对应 `system/*.json` 与 `resources/<sha256>.*`，再走同一条 `PrismSystemBridge.apply(pack)` 通路原子提交。
- **优势**：
  - 混搭结果可一键导出为新的 `.prism` 包分享或备份；
  - 任意单项均可独立“恢复默认”，全系统也可一键“全部还原”；
  - 所有异常均受同一套 `SafeBootGuard` 保护。

---

## 4. 分批实施里程碑与验收计划

为控制改动半径、保证每批都能独立编译和真机验证，Phase 2 拆分为 4 个递增批次：

| 批次 | 内容范围 | 主要落点 | 验收标准 |
|---|---|---|---|
| **2A（清障 + 底座）** | 修复 Phase 1 `material-kolor` Kotlin metadata 问题；建立 `PrismSystemBridge` + `/data/system/prism/active/` 解包器 + SELinux 策略；打通 **字体** + **壁纸** + **铃声/锁屏/解锁/充电音效** | `vendor/auroraos/prism-engine`、`prism-studio`、`vendor/uwu/sepolicy/private/` | Phase 1 全部 11 模块编过；真机验证换字/换壁纸/换锁屏解锁音及一键还原 |
| **2B（全音效 + 触感）** | `SoundEffectsHelper` UI 点击音效热重载钩子；`PrismHapticsResolver` 触感原语与来电波形接入 | `frameworks/base/services/core/.../SoundEffectsHelper.java`、`AudioService`、SystemUI Haptics | 切主题后点击/按键/返回/QS 磁贴音效与触感实时变化，恢复默认无残留 |
| **2C（系统图标热替换）** | `PrismIconRegistry` + `ResourcesImpl` 零开销拦截路径 + `Launcher3` 桌面图标映射；支持导入 PUI 风格图标 ZIP | `frameworks/base/core/java/android/content/res/`、`packages/apps/Launcher3` | 上传自定义图标包后，状态栏/QS/设置二级图标/桌面图标热替换生效，120Hz 滚动无掉帧 |
| **2D（QS 顶部图 + UDFPS）** | SystemUI `ShadeHeader` 顶部图（含 Daylight 四时段）+ `DeviceEntryIcon` 自定义指纹图标与轻量动效 + Studio 混搭 UI 收口 | `frameworks/base/packages/SystemUI`、`AuroraPrismStudio` | 真机验收 QS 顶部图/暗角/高度调节、UDFPS 图标与按压动效、熄屏 AOD 正常、崩溃熔断回退通过 |

所有 `frameworks/base` 与 `vendor/uwu` 改动均按 AuroraAOSP 规范固化为独立可重放补丁（`patches/uwu/prism-bridge-2a` ～ `2d` + `series.json` + 应用脚本），不将改动遗留在临时编译树中。
