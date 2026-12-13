# 多样式音量面板与可自定义电源菜单（Prism 引擎深度接入）

| 项 | 内容 |
|----|------|
| 状态 | 已实现 / 增量 OTA 编译通过（待真机验收） |
| 日期 | 2026-12-06 |
| 上游来源 | PenguinOS（`reference/upstreams/penguin/`，Apache-2.0）、RisingOS（`reference/risingos/`，Apache-2.0） |
| 适用基线 | uwuAOSP 17.0.182（`source/`）+ Aurora Prism Engine（`vendor/auroraos/prism-engine/`、`vendor/auroraos/prism-studio/`） |
| 开关与默认值 | 音量面板默认 `DEFAULT`（原生 AOSP，零侵入）；电源菜单默认 `compose_grid`（支持一键切回原生 `aosp_lite`）；所有 Prism 玻璃与参数可随时关闭并恢复默认 |

---

## 1. 目标与总体架构

本次为 AuroraAOSP 引入两项高可定制系统交互能力，并与 **Prism Engine**（主题包通道 + Kyant0 液态玻璃光学管线 + Prism Studio 实时调节）以及 **uwuSettingsExt** 原生设置界面深度整合：

1. **PenguinOS 多样式音量面板**：完整移植 PenguinOS 的 5 种音量面板样式（原生 AOSP、`Expandable` 胶囊展开、`One UI` 卡片、`MyUI` 细轨卡片、`ColorOS` 液态玻璃灵动条），保留 AuroraAOSP 既有的**单应用音量滑条（`VolumeDialogSliderType.App`）**，并新增左右侧位置、自动隐藏超时、圆角/宽窄/垂直偏置、ColorOS 键按缩放动效开关、自定义填充/轨道色与 Prism 液态玻璃独立光学覆写。
2. **RisingOS / EvolutionX 可自定义电源菜单**：完整移植 RisingOS 的 Compose 交互式网格电源菜单（拖拽排序、1–4 列 × 1–3 行实时缩放磁贴、就地增删动作、滑动确认、独立横竖屏布局记忆），补齐 EvolutionX / Lineage 风格的全部常用动作与高级重启项（含手电筒、长按区域截屏、重启 SystemUI、Fastboot、Recovery、Bootloader、Download、锁屏电源菜单保护等），去除对 `lineage-sdk` 的外部依赖，修复上游多项缺陷，并深度接入 Prism 液态玻璃与可编程样式参数。

### 统一数据流（Prism + Settings 双层配置）

```
.prism 主题包 / Prism Studio 实时调节
        │
        ▼ (PrismSystemBridge 原子写入 /data/system/prism/active/)
  glass.json          volume_panel.json          power_menu.json
  (volumePanel /      (style, timeoutMs,         (style, columns,
   powerMenu 独立      side, cornerRadius,        slideToConfirm,
   光学覆写)           colors, slimAnim...)       dimAlpha, glass...)
        │                      │                         │
        ▼                      ▼                         ▼
  PrismGlassConfig     PrismSystemTheme          PrismSystemTheme
        │                      │                         │
        └──────────┬───────────┴────────────┬────────────┘
                   ▼                        ▼
     Settings.Secure / Settings.System 用户显式覆盖（uwuSettingsExt）
                   │                        │
                   ▼                        ▼
      SystemUI VolumeDialog        SystemUI GlobalActionsDialogLite
      (StyledVolumePanelLook)      (AuroraPowerMenuComposeDialog)
```

- **优先级规则**：`safe_mode.flag` 存在时 Prism 通道静默回退；正常状态下，用户在 `uwuSettingsExt` 中显式设置的 `Settings.Secure` 偏好优先于主题包默认值（`UNSET` 时继承当前 Prism 主题声明），确保**既能随 `.prism` 主题一键换肤，又能独立微调且可一键重置**。

---

## 2. 模块一：PenguinOS 多样式音量面板

### 2.1 上游源码与依赖清单（`reference/upstreams/penguin/`）

| 层级 | 上游路径 | 职责与依赖说明 |
|---|---|---|
| Hook 接口 | `frameworks-base/.../penguin/VolumePanelLook.kt` | 定义 `VolumePanelLooks` / `VolumePanelLook`（`PanelHost`、`SliderHost`、`RingerColors`、`streams`、`cardLayout`、`bindPanel`、`Slider`） |
| DI 绑定 | `frameworks-base/.../penguin/PenguinHooksModule.kt` | `@BindsOptionalOf volumePanelLooks()`，由具体实现模块绑定 |
| 展开状态 | `frameworks-base/.../volume/dialog/domain/interactor/VolumeDialogExpansionInteractor.kt` | `@VolumeDialogScope`，管理 `look` 与 `isExpanded: StateFlow<Boolean>` |
| 对话框宿主 | `VolumeDialog.kt` / `VolumeDialogViewBinder.kt` | 根据 `cardLayout` 切换布局、窗口重力、边距、淡入/滑入动画与左右侧布局 |
| 滑条管线 | `VolumeDialogSlidersInteractor.kt` / `VolumeDialogSlidersViewBinder.kt` / `VolumeDialogSliderViewBinder.kt` | 结合 `isExpanded` 展开/收起多音频流，委托 `look.bindPanel` 与 `look.Slider` |
| 辅助控件 | `VolumeDialogRingerViewBinder.kt` / `VolumeDialogCaptionsButtonViewBinder.kt` / `VolumeDialogSettingsButtonInteractor.kt` / `VolumeDialogSettingsButtonViewBinder.kt` | 卡片样式隐藏响铃抽屉、应用自定义按钮背景与设置跳转 `ACTION_SOUND_SETTINGS` |
| 样式实现 | `systemui/.../volume/VolumePanelStyle.kt`、`StyledVolumePanelLook.kt`、`VolumePanelSlider.kt` | 5 种样式逻辑、LayoutTransition、One UI / MyUI 卡片模糊背景、ColorOS 灵动缩放 |
| 资源文件 | `systemui/res/layout/volume_dialog_{expand_button,oneui,myui}.xml`、13 个 drawable、5 个 values XML | 全部为标准 Android View / Material3 Compose 资源 |

### 2.2 与 AuroraAOSP 基线的差异及适配决策

1. **零外部库依赖**：`EXPANDABLE`、`ONE_UI`、`MYUI` 仅依赖 AOSP SystemUI 原生类（`BackgroundBlurDrawable`、`WindowRootViewBlurInteractor`、`SliderTrack`、`Slider`、`VolumeDialogSliderViewModel`、`VolumeDialogOverscrollViewModel`、`SliderHapticsViewModel`、`Interpolators`、`ActivityStarter`），经核对 AuroraAOSP `source/` 中全部存在且签名一致。
2. **ColorOS 玻璃替换**：PenguinOS 的 `COLOR_OS` 样式依赖其 935 行私有 `LiquidGlass.kt`（`Modifier.cosGlass`）。在 AuroraAOSP 中**不引入重复玻璃实现**，直接替换为 Prism Engine 统一的 `Modifier.prismSurfaceGlass(shape, params)`（基于 Kyant0 方向性菲涅尔高光边缘 + SurfaceFlinger `BackgroundBlurDrawable` + Prism `glass.json` 的 `volumePanelOverride`），实现与 QS / 锁屏一致的光学质感。
3. **保留单应用音量滑条（关键兼容性）**：AuroraAOSP 的 `VolumeDialogSlidersInteractor.kt` 已内置 `Settings.System.SHOW_APP_VOLUME` 与 `VolumeDialogSliderType.App(packageName, label)`，并在 `VolumeDialogSliderStateModel` 中带有 `tintIcon: Boolean = true`（应用图标为 `false` 保留原色）。移植后的 `VolumeDialogSlidersInteractor` 与 `VolumePanelSlider` **完整保留 `VolumeDialogSliderType.App` 列表与 `tintIcon` 逻辑**，在展开态同步显示活跃应用滑条且不破坏图标色彩。
4. **左右侧位置统一**：AuroraAOSP 原生仅通过静态资源 `R.integer.volume_dialog_gravity` 与 `decorView.layoutDirection` 控制左右侧；本次新增 `Settings.Secure` `"volume_panel_on_left"`（`-1` 跟随系统/主题，`0` 右侧，`1` 左侧），同时兼容原生样式与 4 种移植样式，避免左右翻转时布局错位。
5. **自定义超时**：扩展 `VolumeDialogVisibilityInteractor` 支持读取自定义超时（`1500ms–10000ms`，默认跟随系统 `3000ms`）。

### 2.3 五种样式与高自定义参数

| 样式值 | 名称 | 形态 | 特色能力 |
|---|---|---|---|
| `0` | `DEFAULT`（原生 AOSP） | 竖列 | 原生 MD3 Expressive，仍支持自定义左右侧、超时与 Prism 玻璃增强 |
| `1` | `EXPANDABLE`（胶囊展开） | 竖列 | 半透明胶囊无滑块轨道 + 底部展开按钮 + 多流弹性滑入 + 自定义响铃按钮 |
| `2` | `ONE_UI`（卡片） | 悬浮卡片 | 折叠单胶囊 + 顶部三点；展开居中大卡片，带标题、字幕/设置栏与音频流标签 |
| `3` | `MYUI`（极简细轨） | 悬浮卡片 | 明暗自适应磨砂卡片 + 5dp 极细轨道 + 图标下置 + 展开含通知流与“完成”胶囊 |
| `4` | `COLOR_OS`（液态灵动条） | 竖列 | Prism 液态玻璃药丸 + 连续按键收缩贴边灵动动效 + 触摸拖动弹性加宽（均支持独立开关） |

#### Settings / Prism 配置键（音量面板）
- `Settings.Secure`:
  - `aurora_volume_panel_style`（int，默认 `-1` = 跟随 Prism 主题 / `0` 原生，`0..4`）
  - `volume_panel_on_left`（int，默认 `-1` = 跟随系统/主题，`0` 右，`1` 左）
  - `aurora_volume_panel_timeout_ms`（int，默认 `0` = 跟随主题/系统，有效 `1500..10000`）
  - `aurora_volume_panel_glass`（int，默认 `-1` = 跟随 Prism， `0` 关，`1` 开）
  - `aurora_volume_panel_corner_dp`（int，默认 `0` = 样式默认，`4..36`）
  - `aurora_volume_panel_cos_slim`（int，默认 `1`，ColorOS 连按收缩动效）
  - `aurora_volume_panel_cos_widen`（int，默认 `1`，ColorOS 拖动加宽动效）
- Prism 通道：`/data/system/prism/active/volume_panel.json`（`SystemVolumePanelSpec`）+ `glass.json` 中的 `volumePanel` / `volumePanelOverride`。

---

## 3. 模块二：RisingOS / EvolutionX 可自定义电源菜单

### 3.1 上游源码与依赖清单（`reference/risingos/`）

| 组件 | 上游路径 | 说明 |
|---|---|---|
| Compose 交互网格 | `frameworks_base/.../globalactions/compose/GlobalActionsComposeDialog.kt` | 4 列可拖拽排序、可缩放（1..4 列 × 1..3 行）、就地增删磁贴、滑动确认、高级重启子菜单、横竖屏独立 JSON 布局持久化 |
| 对话框切换 | `frameworks_base/.../globalactions/GlobalActionsDialogLite.java` | 通过 `Settings.Secure` `"global_actions_use_compose_dialog"` 切换 Compose / Legacy |
| 动作配置 | `lineage-sdk/.../LineageGlobalActions.java`、`PowerMenuConstants.java`、`LineageParts/.../PowerMenuActions.java` | 依赖 `lineage-sdk` 系统服务与 `LineageSettings.Secure.POWER_MENU_ACTIONS` |
| 锁屏与样式 | `Personalizations/.../rising_settings_lockscreen.xml`、`vendor_addons/themes/powermenu/` | `lockscreen_enable_power_menu`（AuroraAOSP 已有）；RRO 仅对旧 XML 生效 |

### 3.2 与 AuroraAOSP 基线的差异与上游缺陷修复

AuroraAOSP 已具备以下原生/定制能力，无需重复造轮子：
- `Settings.System.LOCKSCREEN_ENABLE_POWER_MENU`（`PhoneWindowManager` 与 `Settings` 已完整接入）
- `Settings.System.ADVANCED_REBOOT`（`Settings/res/xml/power_menu_settings.xml` 与 `GlobalActionsDialogLite.shouldShowRestartSubmenu` 已接入）
- `RestartSystemUIAction`、`RestartRecoveryAction`、`RestartBootloaderAction`、`RestartDownloadAction`、`PowerManager.REBOOT_FASTBOOT`
- `GlobalActionsDialogLite` 使用 `ActionsDialogLiteDelegate`（`DialogDelegate<SystemUIDialog>`）

本次移植同步修复 RisingOS 上游的 **6 处已知问题**：
1. **零 `lineage-sdk` 依赖**：直接使用 `Settings.Secure` `"aurora_power_menu_actions"`（`|` 分隔）保存启用的动作列表，在 `GlobalActionsDialogLite` 监听变更并驱动 Compose 与 Legacy 两种模式。
2. **补齐全部常用动作与高级重启**：
   - 主动作集：`emergency`、`power`、`restart`、`lockdown`、`screenshot`（**单击全屏截屏 + 长按区域截屏**）、`airplane`、`silent`（声音/震动/静音切换）、`torch`（手电筒，通过 `CameraManager.setTorchMode`）、`settings`、`bugreport`、`users`、`logout`、`lock`、`standby`。
   - 高级重启集：`System`、`SystemUI`（重启界面）、`Recovery`、`Bootloader`、`Fastboot`、`Download`；统一通过 `mWindowManagerFuncs.reboot(false, reason)` 触发（保证 `ShutdownUi` 进度提示正常，且补齐 `REBOOT_FASTBOOT` 进度文案）。
3. **统一高级重启开关**：Compose 对话框改为读取 AuroraAOSP 已有的 `Settings.System.ADVANCED_REBOOT`（并支持 `aurora_power_menu_advanced_reboot_secured` 锁屏保护开关）。
4. **修复长按回调未绑定**：将 `onActionLongClick` 正确绑定到 Compose 磁贴（非编辑模式下支持长按区域截屏等操作，编辑模式下长按拖拽排序）。
5. **完整本地化**：所有标题、按钮、滑动确认提示抽取至 SystemUI `strings.xml` + `values-zh-rCN/strings.xml`，消除硬编码英文。
6. **深度接入 Prism 引擎**：支持 `glass.json` 的 `powerMenu` / `powerMenuOverride`（窗口背景模糊 + 磁贴/容器 Kyant0 液态玻璃边缘高光与色彩）、Prism `power_menu.json`（列数 2–4、圆角、背景遮罩透明度、滑动确认开关、允许就地编辑开关、视觉风格预设 `prism_glass` / `expressive` / `minimal_outline`）。

#### Settings / Prism 配置键（电源菜单）
- `Settings.Secure`:
  - `global_actions_use_compose_dialog`（int，默认 `1`，`1` = Compose 交互网格，`0` = 原生 AOSP）
  - `aurora_power_menu_actions`（string，默认 `emergency|power|restart|lockdown|screenshot|torch|airplane|silent`）
  - `aurora_power_menu_style`（int，默认 `-1` = 跟随 Prism， `0` = Prism 液态玻璃，`1` = MD3 Expressive，`2` = 极简描边）
  - `aurora_power_menu_columns`（int，默认 `0` = 跟随主题/默认 `4`，有效 `2..4`）
  - `aurora_power_menu_slide_confirm`（int，默认 `-1` = 跟随主题/默认 `1`）
  - `aurora_power_menu_show_edit`（int，默认 `-1` = 跟随主题/默认 `1`）
  - `aurora_power_menu_glass`（int，默认 `-1` = 跟随 Prism，`0` 关，`1` 开）
  - `aurora_power_menu_corner_dp`（int，默认 `0` = 跟随主题/默认 `24`，`8..36`）
  - `aurora_power_menu_dim_pct`（int，默认 `-1` = 跟随主题/默认 `40`，`0..85`）
  - `aurora_power_menu_advanced_reboot_secured`（int，默认 `0`，锁屏是否允许高级重启）
- 复用已有 `Settings.System`: `advanced_reboot`、`lockscreen_enable_power_menu`。
- Prism 通道：`/data/system/prism/active/power_menu.json`（`SystemPowerMenuSpec`）+ `glass.json` 中的 `powerMenu` / `powerMenuOverride`。

---

## 4. Prism Engine 扩展与设置入口

### 4.1 Prism Engine 通道扩展
- `vendor/auroraos/prism-engine/prism-runtime/.../SystemContracts.kt`：
  - `SystemGlassSpec` 新增 `volumePanel: Boolean = true`、`powerMenu: Boolean = true`、`volumePanelOverride: GlassSurfaceOverride? = null`、`powerMenuOverride: GlassSurfaceOverride? = null`。
  - 新增 `SystemVolumePanelSpec` 与 `SystemPowerMenuSpec`，挂入 `PrismSystemTheme`。
- `vendor/auroraos/prism-studio/prism-system-bridge/.../PrismSystemBridge.kt`：
  - 新增 `readActiveVolumePanel()` / `writeActiveVolumePanel()`、`readActivePowerMenu()` / `writeActivePowerMenu()`，并在 `stageSystemAssets()` 同步导出 `volume_panel.json` / `power_menu.json`。
- `vendor/auroraos/prism-studio/prism-studio/.../StudioModel.kt` & `StudioActivity.kt`：
  - 在「玻璃与动画」页新增音量面板与电源菜单的实时液态玻璃开关、样式与核心参数调节，实时写入 `/data/system/prism/active/` 并广播刷新。
- `source/frameworks/base/packages/SystemUI/.../prism/`：
  - `PrismLiquidGlass.kt`：`PrismGlassParams` & `PrismGlassConfig` 新增 `volumePanel` / `powerMenu` 解析与 `paramsForVolumePanel()` / `paramsForPowerMenu()`。
  - `PrismQsElementGlass.kt`：抽离通用 `Modifier.prismSurfaceGlass(shape, params)`，供 QS、音量面板与电源菜单共用。
  - `PrismSystemTheme.kt`：新增 `VolumePanel` / `PowerMenu` 数据类与 `volumePanel()` / `powerMenu()` 缓存读取器。

### 4.2 uwuSettingsExt 设置入口
- 新增 `VolumePanelSettingsActivity.kt`（样式选择 + 左右侧 + 超时滑杆 + 圆角 + Prism 玻璃开关 + ColorOS 动效开关 + 重置默认）。
- 新增 `PowerMenuSettingsActivity.kt`（模式切换 + 视觉风格 + 动作勾选管理 + 高级重启/锁屏保护 + 列数/圆角/遮罩/滑动确认/就地编辑 + Prism 玻璃开关 + 重置布局与默认）。
- 在 `InterfaceSettingsActivity.kt` 与 `AndroidManifest.xml` 中注册入口，保持与现有 Prism / uwuSettingsExt 一致的界面风格。

---

## 5. 源码落点与可重放补丁规划

| 角色 | 路径 |
|---|---|
| 补丁系列 | `patches/uwu/volume-power-prism/{series.json,frameworks-base.patch,uwu-settings-ext.patch}` |
| 重放脚本 | `scripts/apply-uwu-volume-power-prism.py`（支持 `check` / `apply` / `revert`，并同步 `vendor/auroraos/prism-engine` & `prism-studio` 到 `source/external/`） |
| SystemUI 音量面板 | `source/frameworks/base/packages/SystemUI/src/com/android/systemui/volume/`（`VolumePanelLook.kt`、`VolumePanelStyle.kt`、`StyledVolumePanelLook.kt`、`VolumePanelSlider.kt`、`VolumeDialogExpansionInteractor.kt` 及最小化 binder 钩子）+ `res/` 布局/绘制/资源 |
| SystemUI 电源菜单 | `source/frameworks/base/packages/SystemUI/src/com/android/systemui/globalactions/compose/AuroraPowerMenuComposeDialog.kt` + `GlobalActionsDialogLite.java` + `ShutdownUi.java` + `res/values*/strings.xml` |
| SystemUI Prism 桥 | `source/frameworks/base/packages/SystemUI/src/com/android/systemui/prism/{PrismLiquidGlass.kt,PrismQsElementGlass.kt,PrismSystemTheme.kt}` |
| Prism 真相源 | `vendor/auroraos/prism-engine/...`、`vendor/auroraos/prism-studio/...`（同步至 `source/external/aurora-prism-engine` & `source/external/aurora-prism-studio`） |
| 设置应用 | `source/packages/apps/uwuSettingsExt/src/org/uwuaosp/settingsext/{volumepanel,powermenu}/`、`InterfaceSettingsActivity.kt`、`AndroidManifest.xml`、`res/values*/strings.xml` |

---

## 6. 验证计划

1. **静态与补丁重放校验**：检查 `scripts/apply-uwu-volume-power-prism.py check --require-applied`、Kotlin/Java 语法与资源 ID 一致性。
2. **增量 OTA 编译**：终止当前仅编译单分区的后台任务（如仍在运行），使用 `scripts/start-uwu-build.py` 增量编译 `uwu_cerro-cp2a-userdebug` 的 `otapackage`，核对退出状态为 `0` 且产出的 OTA zip 与 SystemUI / uwuSettingsExt / PrismStudio APK 完整。
3. **待真机验收项**：
   - 音量面板：5 种样式切换、左右侧切换、单应用音量滑条并存、One UI / MyUI 展开居中与回弹、ColorOS 连按收缩与拖动加宽、Prism 液态玻璃实时开关与参数生效、恢复默认。
   - 电源菜单：Compose 网格拖拽排序、磁贴缩放、就地增删、横竖屏独立布局持久化、滑动确认、手电筒开关、单击全屏/长按区域截屏、高级重启 6 项（含重启 SystemUI 与 Fastboot）、锁屏显示与高级重启保护、切换回原生 AOSP 模式、Prism 液态玻璃实时调节。
