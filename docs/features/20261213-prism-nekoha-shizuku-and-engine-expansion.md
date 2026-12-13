# Prism 引擎全通道能力扩展与猫羽雫（Nekoha Shizuku）主题设计

> 日期：2026-12-13
> 参考基线：`/data/AuroraAOSP/猫羽雫 miui.exe`（MIUI 12）与 `/data/AuroraAOSP/猫羽雫 澎湃 300 以上系统使用.exe`（HyperOS 300+）

## 1. 目标与原则

参照两份小米「猫羽雫」主题的全部可定制项，在不违背 **Prism Engine** 初衷（声明式 Schema、内容寻址静态资源、强边界校验、Fail-open 安全降级、零可执行载荷、`safe_mode.flag` 一键熔断）的前提下：

1. 修复 Prism 引擎与系统消费端现存的协议断层与激活缺陷；
2. 补齐小米主题可改、但 Prism 尚未支持的关键系统通道（开机动画、息屏动画/图文 AOD、桌面 4×2 主题时钟小组件、图标统一框/遮罩、锁屏图形时钟数字与贴纸、音量/电源/电池条/挖孔光环/灵动胶囊的 `.prism` 协议编解码）；
3. 升级旧版 MTZ 导入器（`MtzToPrismConverter`），使任意明文小米 `.mtz` 主题都能直接利用新增能力；
4. 构建完整、高还原度的 **猫羽雫（Nekoha Shizuku）Prism 主题包**（`nekoha-shizuku`），内置于 `AuroraPrismStudio` 并在根目录产出独立可分享的 `.prism` 包。

---

## 2. 小米猫羽雫主题全量盘点 vs Prism 能力对照

| # | 小米主题模块 | 具体定制内容 | Prism 现状 | 本轮方案（按 Prism 初衷） |
|---|---|---|---|---|
| 1 | 全局配色 / 控件 / 材质 | 冰蓝主色 `#82C0F9` / `#4E8FED` / `#34BDE2`、浅天蓝浅色卡片、圆润 MIUIX 控件 | `tokens.json`、`archetype.json`、`motion.json`、`properties.json`、AGSL shader 已支持 | 编写 `nekoha-shizuku` 完整设计语言 + `nekoha_sheen.agsl` 珠光冰蓝着色器 + 可调属性 |
| 2 | 单应用定制（Settings / Contacts / MMS / Launcher / SystemUI） | 各应用 `theme_values.xml` 色彩与背景 | `apps/<pkg>/tokens.json` 已支持 | 为 `com.android.settings`、`com.android.dialer`、`com.android.contacts`、`com.android.messaging`、`com.android.mms`、`com.android.systemui`、`com.android.launcher3`、`org.prismengine.studio` 生成定向覆写 |
| 3 | 壁纸（`wallpaper/` + `miwallpaper`） | 桌面壁纸与锁屏壁纸（猫羽雫原画） | `PrismSystemBridge.applyWallpaper()` 已实现，但 `SystemCapabilities.RESERVED` 仍误标 `WALLPAPER` 与 `FONT` 为未实现 | 移除 `RESERVED` 误标；在主题包声明 `system/wallpaper.json`（桌面 + 锁屏独立壁纸） |
| 4 | 桌面图标（`icons` 142 个 + `transform_config.xml`） | 142 个定制应用图标 + 统一图标规范 | `system/icons.json` + `PrismLauncherIcons` 已接入，但 `PackIo` 限制过小（`MAX_PACK=32MiB`, `MAX_ENTRIES=256`），LRU 缓存仅 16 项 | 放宽安全边界（`MAX_PACK=96MiB`, `MAX_ENTRIES=1024`, `SystemIconsSpec` 上限 1024，缓存扩至 128）；`SystemIconsSpec` 新增可选 `iconScale` / `iconBackgroundColor` / `iconFrame` 声明；全量收录 142+ 图标（WebP 压缩）并补充 AOSP 包名映射 |
| 5 | 系统图标（`com.android.systemui` + `miui.systemui.plugin`） | 状态栏 Wi-Fi/信号/电量/蓝牙、导航栏三键、QS 开关、亮度/音量图标、清除全部 | `PrismIconRegistry` 存在**致命死锁缺陷**：`sActive` 初始为 `false`，`isActive()` 直接返回 `sActive`，`load()` 在 `!sActive` 时早退从不调用 `maybeRefresh()`，导致系统图标永远无法激活 | 修复 `PrismIconRegistry.isActive()` / `maybeRefresh()`（参照 `PrismLauncherIcons` 2s 节流首次探测）；按 AOSP SystemUI 真实资源名映射状态栏、导航栏、QS、亮度、音量图标 |
| 6 | 屏下指纹（`finger_image_*`） | 猫羽雫屏下指纹静态图标与光环 | `system/udfps.json` + `PrismUdfpsSection` / `PrismUdfpsOverlay` 已接入 | 收录指纹图标及光环帧到 `system/udfps.json` |
| 7 | 控制中心头图与液态玻璃 | 控制中心头部与半透明冰蓝玻璃卡片 | `system/qs_header.json` + `system/glass.json` 已接入 | 裁剪制作猫羽雫 QS 头图 + 配置 HyperLight 冰蓝液态玻璃参数 |
| 8 | **开机动画（`boots/bootanimation.zip`）** | 1080×2400 @ 24fps 48 帧猫羽雫开机动画 | **缺失** | **新增 `system.bootanimation.v1` + `system/bootanimation.json`**：`PackIo` 允许受限 `.zip`（校验 `desc.txt` 与纯图帧、禁止路径穿越、上限 32MiB）；`PrismSystemBridge` 以 `ZIP_STORED` 规范重封装并暂存到 `/data/system/prism/active/bootanimation.zip`；`BootAnimation.cpp` 在非 safe_mode 下优先加载该路径；SELinux `prism_theme.te` 授予 `bootanim` 只读权限 |
| 9 | **息屏显示 AOD（`aod` 120 帧动画 + 数字）** | 4 秒播放一次的猫羽雫 WebP 动画 + 定制息屏数字 | 仅 `system/motion.json` 有 `ambientAod`（壁纸调暗策略），无图文/帧动画通道 | **新增 `system.aod.v1` + `system/aod.json`**：声明 `image`、`animationFrames`（上限 60 帧，支持 `loop=false` 播放一次后定格省电）、`frameDurationMs`、`clockDigits`、`accentColor`、`imageSizeDp`、`positionYFraction`；桥接暂存到 `/data/system/prism/active/aod/`；SystemUI `PrismSystemTheme.aod()` + `PrismAodOverlay` 接入 Doze 生命周期 |
| 10 | **桌面 4×2 时钟小组件（`clock_2x4`）** | 猫羽雫 4×2 卡片背景（`1.png`）+ 定制数字贴图（`time_0..9`, `time_dot`） | **缺失** | **新增 `system.clock_widget.v1` + `system/clock_widget.json`**：归一化坐标与数字贴图声明；桥接暂存到 `/data/system/prism/active/clock_widget/`；在 `AuroraPrismStudio` 内新增原生 `PrismClockWidgetProvider`（4×2 `AppWidgetProvider`），监听 `THEME_CHANGED` 与分钟更新自动切换主题皮肤 |
| 11 | **锁屏图形时钟与视觉装饰（`lockscreen`）** | 定制锁屏数字贴图、色调与角标 | `system/lockscreen.json` 已有 `widgets` 与 `clock(clockId, seedColor, style)` | 向后兼容扩展 `LockScreenClockSpec`：新增可选 `digitImages`（`0..9`、`colon`）与 `accentImage`，桥接暂存到 `/data/system/prism/active/lockscreen/`，保持旧包完全兼容 |
| 12 | 音量面板 / 电源菜单 / 电池条 / 挖孔光环 / 灵动胶囊 | 控制中心音量条、色彩与圆角统一 | `PrismSystemTheme` 与 `PrismSystemBridge` / SystemUI 均已定义数据结构，但 **`PackIo.SYSTEM_DOC_PATH`、`SystemCapabilities` 与 `compileSystemTheme()` 漏接**，`.prism` 包无法声明 | 补齐 `system.volume_panel.v1`、`system.power_menu.v1`、`system.battery_bar.v1`、`system.cutout_ring.v1`、`system.dynamic_bar.v1` 的校验与编译，并在猫羽雫主题中统一配置冰蓝配色 |

---

## 3. 安全与架构边界

1. **只存静态资源，不执行脚本**：不引入小米 MAML XML 脚本虚拟机；AOD、锁屏、桌面时钟全部采用 Prism 声明式 JSON（帧序列、归一化位置、数字贴图映射、色彩与时长上限），所有数值在运行时和消费端双重 clamp。
2. **开机动画安全校验**：`PackIo` 校验 `.zip` 仅包含 `desc.txt`、`.png`/`.jpg`/`.webp`/`.wav`（无 `..` 路径穿越、无嵌套可执行文件、条目数 ≤ 512、解压后有界）；`PrismSystemBridge` 落地时强制 `ZIP_STORED` 以满足 AOSP `BootAnimation.cpp` 要求；`restoreDefaults()` 自动清除暂存文件，回退系统原版开机动画。
3. **Fail-open 与熔断**：所有新增通道（`bootanimation`、`aod`、`clock_widget`、`icons`）均检查 `/data/system/prism/safe_mode.flag`，存在即立即退回 AOSP 原生实现。

---

## 4. 改动范围与验证计划

- **Prism Runtime**：`vendor/auroraos/prism-engine/prism-runtime/`（`SystemContracts.kt`、`PackIo.kt`）→ 同步至 `source/external/aurora-prism-engine/`
- **Prism Bridge / Studio / Importer**：`vendor/auroraos/prism-studio/`（`PrismSystemBridge.kt`、`MtzToPrismConverter.kt`、`PrismClockWidgetProvider.kt` + widget layout/xml/manifest、`prism-studio/themes/nekoha-shizuku/`）→ 同步至 `source/external/aurora-prism-studio/`
- **AOSP 消费端与策略**：
  - `source/frameworks/base/core/java/android/content/res/PrismIconRegistry.java`（修复激活死锁 + 扩容缓存）
  - `source/frameworks/base/cmds/bootanimation/BootAnimation.cpp`（支持 `/data/system/prism/active/bootanimation.zip`）
  - `source/vendor/uwu/sepolicy/private/prism_theme.te`（授予 `bootanim` 读取权限）
  - `source/frameworks/base/packages/SystemUI/src/com/android/systemui/prism/PrismSystemTheme.kt` & `PrismAodOverlay.kt`（读取 `aod` 与 `lockscreen` 扩展并接入 `DozeService`）
  - `source/packages/apps/Launcher3/src/com/android/launcher3/icons/PrismLauncherIcons.kt`（扩容 LRU 缓存）
- **独立产物**：在 `/data/AuroraAOSP/nekoha-shizuku.prism` 导出可直接导入/分享的猫羽雫 `.prism` 主题包，并同步打包进 `AuroraPrismStudio` 的 `bundled-themes/nekoha-shizuku.prism`。
- **验证**：
  - Python 端到端校验脚本验证 `.prism` ZIP 结构、SHA-256、所有 JSON schema 边界；
  - 编译验证 `AuroraPrismStudio`、`framework`、`SystemUI`、`bootanimation`、`Launcher3QuickStep`（检查退出状态与产物 dex/binary 符号）。
