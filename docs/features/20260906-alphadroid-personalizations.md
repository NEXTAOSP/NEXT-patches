# AlphaDroid 个性化 / 自定义

| 项 | 内容 |
|----|------|
| 状态 | **已接通并可重放**；`voltage_cerro` bacon 成功（2026-09-07，约 50:48） |
| 日期 | 2026-09-06（出包 2026-09-07） |
| 开关 | `AURORA_ALPHADROID_PERSONALIZATIONS=1` |
| 上游基线 | AlphaDroid `alpha-16.2`（Lineage/crDroid + Axion）→ VoltageOS 17 / cerro |

## 1. 用户能看到什么

- 设置首页 **Alpha settings** 入口（与 Plasma Plus 并存）
- **AlphaSettings** 分类：状态栏 / QS / 按键 / 锁屏 / 通知 / 声音 / 杂项 / About
- **AlphaVisuals**：Compose 主题中心（图标包、电池/信号/Wi‑Fi 样式、充电动画、返回手势、Monet、UI Styles）
- SystemUI：**Dynamic Bar**、**Edge Light**、**UI Styles**（亮度/音量/QS 滑条风格）+ ThemeEngine 服务

边界：不整包替换 Settings / SystemUI；不覆盖 Rising 电源菜单与 Plasma Plus 既有页。

## 2. 为什么做成补丁

- `source/` 可被 sync 覆盖；真相源在 `vendor/auroraos/alphadroid/`
- 对照树：`reference/alphadroid/`（浅克隆，不进编译产物）

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| 真相源 | `vendor/auroraos/alphadroid/` |
| apply | `scripts/apply-aurora-alphadroid.sh` |
| 挂载 | `scripts/apply-cerro-lunaris-build.sh` → `patch_run AURORA_ALPHADROID_PERSONALIZATIONS` |
| 开关 | `docs/aurora-patch-toggles.md` |

```bash
bash scripts/apply-all.sh
# 或：SOURCE_DIR=$PWD/source bash scripts/apply-aurora-alphadroid.sh
```

幂等：Settings 入口 / ThemeEngine / Dagger 绑定以 MARKER / 符号存在检测；rsync `--delete` 同步 vendor 副本。

## 4. AOSP 落点

| 路径 | 改动类型 | 说明 |
|------|----------|------|
| `packages/apps/Settings/AlphaSettings/` | rsync | Alpha 设置页源码+资源 |
| `packages/apps/Settings/res-alpha/` | rsync | 图标/样式 |
| `packages/apps/Settings/Android.bp` 等 | python | 编进 Settings APK + Manifest/Gateway/首页磁贴 |
| `packages/apps/AlphaVisuals/` 等 | rsync | 独立特权应用 |
| `lineage-sdk/`、`axion-sdk/` | rsync | PreferenceLib / Compose SDK |
| `vendor/addons/` | rsync | 主题/图标/字体 RRO |
| `frameworks/base/.../ThemeEngine*` | 拷贝+SystemServer | 主题引擎 |
| `frameworks/base/.../Settings.java` | python | Alpha 专用 Secure/System/Global key |
| `SystemUI/.../{alpha,axdynamicbar,edgelight,qs/ax}` | rsync + Dagger + Ax QS patch | 功能实现；Ax QS 仅 framework=2 |
| `SystemUI/.../patch_systemui_ax_qs.py` | python | Rising Ax QS 接线（见 §QS 边界） |
| `SystemUI/.../charging/{AXRipple,AXChargingCircle,WiredChargingRippleController}` | vendor 副本 install | AlphaVisuals 充电动画；Voltage `surfaceeffects.view.ripple.RippleView` import |
| `SystemUI/.../gestural/BackPanel.kt` | `patch_systemui_back_panel.py` | Theme Store 返回手势 STOCK/FILL/CUSTOM_PATH；保留 Voltage `drawDoubleArrow` |
| `SystemUI/.../theme/ThemeOverlayApplier.java` | `patch_systemui_theme_overlay_applier.py` | `back_gesture`/`charging_animation`/`battery_style`→SYSUI；`wifi_icon`/`signal_icon`→android |
| `SystemUI/.../qs/QSHostAdapter.kt` | `patch_systemui_qshost_themeengine.py` | ThemeEngine 变更时刷新 ThemeIcon |
| `SystemUI/.../AudioStreamSliderViewModel.kt` | `patch_systemui_volume_slider_style.py` | `VolumeSliderStyleManager` 注入音量流滑条 |

## 5. 依赖

- `LineagePreferenceLib` + `org.lineageos.platform`（自 Alpha lineage-sdk 补 Android.bp）
- `axion-sdk`：`ax_compose` / `ax_kt` / `ax_platform_hooks` 等
- `vendor/addons`（Alpha `vendor_addons`）
- ThemeEngine AIDL + `ThemeEngineManagerService`

## 6. 验证

- apply 后存在：`Settings/AlphaSettings/`、`ThemeEngine.java`、`SystemUI/.../axdynamicbar/`
- `bash scripts/build-cerro.sh va`（或 `scripts/guard-alphadroid-bacon.sh`）产出完整包
- 已验证出包：`source/out/target/product/cerro/voltage-6.0-cerro-20260906-2242-UNOFFICIAL.zip`（~2.7G，OTA `payload.bin`）
- 树内已编入：`AlphaThemePicker` / `AlphaVisuals` / `AxQuickLook` / `AxWallpaperEffects`（`system_ext/priv-app/`）
- `bash scripts/validate-auroraaosp-tree.sh` 通过
- 真机：设置首页 Alpha settings；AlphaVisuals 可开；Edge Light 开关生效
- Dynamic Bar：须在 Alpha 设置里打开（Secure `ax_dynamic_bar_enabled`），且有媒体/计时器等事件；chip 挂在 `StatusBarRoot`（非 cutout 模式）
- 时钟背景 chip / 额外填充：SystemUI 已接 `STATUSBAR_CLOCK_CHIP` 与 `STATUSBAR_EXTRA_PADDING_*`（见 apply 补丁）

## 7. 搜索关键词

`AlphaSettings`、`ThemeEngine`、`AxDynamicBarManager`、`AxDynamicBarChip`、`STATUSBAR_CLOCK_CHIP`、`UiStyleRepository`、`AXRippleView`、`config_backGestureArrowMode`、`ThemeOverlayApplier`、`AURORA_ALPHADROID_PERSONALIZATIONS`

## 8. 已知编译适配（Voltage 17）

- AlphaVisuals Theme Store 样式：须同时具备充电动画文件 + BackPanel arrow modes + ThemeOverlayApplier 分类 + QSHost ThemeEngine 监听（见 apply 后半段）
- Voltage `WiredChargingRippleController` 与 Alpha 差异大（RippleView 包路径、无 percent overlay）→ 整文件用 Alpha 副本并改 `surfaceeffects.view.ripple.RippleView`
- BackPanel：勿整文件替换 Alpha（丢失 Voltage `drawDoubleArrow`）；用 `patch_systemui_back_panel.py` 合并 mode 分支
- `WallpaperEffects`/`WeatherService`：Rain/Snow/Fog/Clouds/Sun 须传 `isPanAndZoomInExtendedWallpaperEffectsEnabled`（与 `WeatherEngine` 一致，默认 `false`）
- SystemUI BatteryBar / QS Header：`STATUSBAR_BATTERY_BAR*`、`STATUS_BAR_CUSTOM_HEADER*` 等须进 curated `settings_keys_by_class.java.txt`（仅 `settings_keys_alpha_only.txt` 不够）
- AlphaSettings 通知灯 / 时钟 / 流量：`NOTIFICATION_LIGHT_PULSE_{CALL,VMAIL}_*`、`STATUSBAR_CLOCK_CHIP`、`NETWORK_TRAFFIC_*` 等同理须进 curated（已批量按引用补齐）
- AlphaSettings `DeviceUtils`：`config_deviceHardwareKeys` 等 Lineage integer/bool 须进 `aurora_alphadroid_lineage_{extras,symbols}.xml`
- SettingsGateway：Alpha `SmartPixels` 与 PowerHub 同名冲突 → ENTRY 用 FQCN，勿 single-import
- Settings aapt：补 `homepage_indigo_*`；`doze_always_on_title` 别名到 `title2`
- AlphaThemePicker：上游缺 `mipmap/ic_launcher` → 自备 anydpi-v26 自适应图标
- UI Style：`InternalR.string.ui_style_*` / `ic_ui_style` 在 `vendor/.../frameworks/res/`，经 framework hooks sync
- `LineagePreferenceLib`：需 `Settings.*.getString(cr,name,def)`（`patch_settings_getstring_default.py`）与 `android.permission.MANAGE_REMOTE_PREFERENCES`（Manifest 勿写裸 label/description）
- Ui Style Dagger：勿在 `ReferenceSystemUIModule` 再 `@Provides UiStyleRepository`（与 `@Inject` 冲突）；StyleManager 用 `@SysUISingleton`；`UiStyleRepository` 注入 `@Main ConfigurationController`
- `MetricsEvent.ALPHA`：`patch_metrics_alphadroid.py` 注入 `LINEAGE=3000` / `ALPHA=4000`（对齐 Alpha `alpha-16.2`）
- Soft-restart：Voltage 已有 title/message；仅补 `systemui_restart_yes/not_now/process`（`aurora_alphadroid_restart_*`）
- AxClock / AlphaThemePicker：真相源 `vendor/.../SystemUI/customization`（排除 AnimatableClockView/DefaultClock/根目录 FlexClock）；`res/values/axion_dimens.xml` 等；CustomizationLib 加 Compose + `axquicklook-client`
- Plugin clocks：勿全量 Alpha 覆盖（会把 `onTargetRegionChanged(VRect)` 改成 `Rect?` 弄坏 FlexClock）；只拷 `ClockData` 等数据模型 + `patch_plugin_clock_ax_events.py` 扩展默认钩子；`AxClockFaceController` 用 Voltage `VRect` / `.view.DefaultClockFaceLayout`
- `MANAGE_REMOTE_PREFERENCES`：framework Manifest 须带 `@hide`，否则 checkapi 与 `core/api/current.txt` 冲突（PreferenceLib 已用字符串常量）
- ThemeEngine sepolicy：`theme_engine` 须映射到 `theme_service`（`vendor/auroraos/alphadroid/sepolicy/service_contexts`），否则 system_server 启动服务时 SELinux deny → 崩溃循环卡第二屏。`voltage_cerro` 走 `plasma_branding.mk`，必须在那里 inherit `vendor/auroraos/product/alphadroid.mk`（只写在 `aurora_branding.mk` 不会进包）。Voltage 自带的 lineagehardware/livedisplay/health/globalactions 已有 `service_contexts`，同类问题目前只缺 `theme_engine`。
- AlphaVisuals 生效依赖：`ThemeIconController` + `ThemedBattery*` + `patch_systemui_alpha_visuals.py`（UnifiedBattery / Wifi / Mobile / battery_bar / QS LocalProvider / QSTileStyleWrapper）
- Plus QS 框架互斥：`Settings.System.aurora_qs_framework`（0=AOSP / 1=InfinityX / 2=Rising-Alpha）；Infinity 钩子仅 framework=1，Alpha UI Styles 仅 framework=2
- UI Styles 表面：`patch_systemui_alpha_uistyles_surfaces.py` 接线亮度条 + 音量对话框（不仅 QS 磁贴）；StyleManager 在 framework≠2 时 `getRenderer()=null`
- 时钟 chip / 额外填充：`patch_systemui_clock_chip_padding.py`（`HomeStatusBarViewBinder` + `Clock.setStaticColor` + Phone/Keyguard padding + `sb_date_bg*.xml`）
- Dynamic Bar 状态栏 chip：`patch_systemui_statusbar_axdynamicbar.py`（注入 `AxDynamicBarChip` 到 `StatusBarRoot`）；锁屏 chip / indication suppress 仍未完整移植
- 详情见 `docs/TROUBLESHOOTING.md`（2026-09-06/07 Alpha 条目）

## QS / UI Styles 边界（重要）

- **UI Styles**（`ui_style`）：磁贴/亮度/音量表面 overlay + `LocalAlphaColorScheme`，**不是**整面板换皮
- **Ax QS**（`qs/ax/`，`ax_qs_*`）：Alpha 真正的 QS 面板布局；已接入 Voltage，**仅** `Settings.System.aurora_qs_framework == 2`（Rising/Alpha）时走 `AxQsMixedGrid` / `AxQsEditUi`
- 真相源：`vendor/auroraos/alphadroid/frameworks/base/packages/SystemUI/.../qs/ax/` + compose helpers
- Apply：`scripts/apply-aurora-alphadroid.sh` → `patches/patch_systemui_ax_qs.py`
- **Shell 升级（幂等）**：`upgrade_ax_fragment_shell` + `upgrade_tile_ax_rendering` — Ax `PlasmaAxQsTile`（span/`AxLargeTileContent`/`QSTileStyleWrapper`）、`rememberQSTileShape()`→`QS_TILE_ICON_SHAPE`、STL `axQsEntrance`+`shouldComposeLiveAxQs` scene gate、跳过 Ax 路径 Voltage `FooterActions`、QQS/QS `quickSettingsContentTopPadding()`
- **Shade header**：禁用 `QuickSettingsStatusOverlayHeader` / `AxQuickSettingsHeader` 叠层；保留 Voltage `CollapsedShadeHeader`（拉开时钟展开变大）。`useOverlayShadeHeader()=false`。双头会错位重叠。
- **Ax 顶空位**：仅 `aurora_qs_framework==2` 时在 QS 内容前加 clearance（`qs_panel_padding_top - ax_qs_offset_reduction + ax_qs_header_clearance_extra(12dp)`）；非 Ax 样式不加，避免 Voltage 面板多一块空。
- **Ax 日期 → 签名**：`Settings.System.aurora_ax_qs_signature`；空则仍显示日期。编辑模式（`AxQsEditUi`）顶部可点改。
- 空白页修复：所有 `lineageos.preference.*` XML → Alpha preference；见 TROUBLESHOOTING 2026-09-07
- Dynamic Bar chip：`ax_dynamic_bar_enabled=1` + `cutout_ring_enabled=0` + 活跃 island 事件；见 TROUBLESHOOTING 2026-09-08
- Volume UI Styles：须 `VolumeSliderStyleManager` 在 `AudioStreamSliderViewModel`（`patch_systemui_volume_slider_style.py`）
- ThemeEngine live refresh：QSHost listener + wifi/mobile `registerRefreshCallback`