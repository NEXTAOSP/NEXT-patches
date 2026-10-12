# InfinityX QS 面板自定义样式

| 项 | 内容 |
|----|------|
| 状态 | Plus 设置 + Voltage 钩子 + Infinity **模块行**（媒体/亮度/音量/连接）已接入；整包 dump 仍关（`QS_INFINITY=0`） |
| 日期 | 2026-08-27（2026-10-03 补模块行 / 常规项 / 磁贴色） |
| 开关 | `AURORA_QS_STYLE=1`（SystemUI 钩子 + 选择性拷贝 Infinity 模块）；设置页随 `AURORA_PERSONALIZATIONS`；`QS_INFINITY=0` |
| 上游基线 | VoltageOS 17（`source/`）；对照 `reference/feature-mirrors/infinityx/` |

## 1. 用户能看到什么

- **设置路径**：设置 → AuroraAOSP Plus! → 快速设置
- **面板预设**（`infinity_revamped_qs`）：原生 / Infinity X / HyperOS / OxygenOS。选 HyperOS / 原生 / Infinity X 会打开横屏分栏（`qs_split_shade=1`）；OxygenOS 强制关分栏（`=0`）。**禁止**对 STOCK/Infinity 写 `0`——会破坏原生横屏 QS|通知左右分离（见 `docs/TROUBLESHOOTING.md` 2026-09-28 条目）
- **预设模块行**（`aurora_qs_framework=1` 且预设≠原生）：展开 QS 显示 `InfinityQSModule`（媒体 + 竖向亮度/音量；HyperOS 另有连接胶囊；OxygenOS 连接+滑动切媒体/滑块）。QQS 上 Infinity X / OxygenOS 同样显示模块行；非原生预设下隐藏 Stock 媒体卡
- **QS 框架**（`aurora_qs_framework`）：AOSP / InfinityX / Rising-Alpha 三选一互斥；仅选 InfinityX 时本页 Infinity 选项可用；Rising 走 AlphaVisuals UI Styles；AOSP 走 Voltage 原生设置
- **常规（Infinity 分类）**：蓝牙磁贴对话框、备用磁贴色、双目标单色、单色 QS、磁贴渐变
- **媒体 / 亮度**：紧凑媒体、波形进度、squiggle；Infinity 亮度样式/触感/渐变（作用于 `InfinityBrightnessModule`）
- **页脚开关**：编辑 / 电源 / 设置（Settings 已暴露；Voltage `FooterActions` 消费待续）
- **磁贴样式**（`qs_panel_style`）：卡片 / 经典（经典 = 全部走 icon-only）
- **卡片外形**（`qs_tile_shape`）：动态 / 正圆 / 圆角方 / 方圆
- **经典图标轮廓**（`qs_tile_icon_shape`）：circle、squircle 等字符串，clip `SmallTileContent`
- **横屏分屏快速设置**（`qs_split_shade`，默认开）：AOSP 横屏左右分栏（`SplitShadeStateControllerImpl`）
- **竖屏分屏快速设置**：已撤回（2026-10-05）。做法与撤回前源码在 `backups/portrait-qs-split-20261005/`。竖屏恢复 Voltage 默认整页下拉（通知+QS 叠在一起）。
- **QS/Shade 通知堆叠背景**：已强制去掉（横竖屏、全部面板样式）。设置项 `aurora_land_notif_scrim` 已删除。`patch_land_notif_scrim_toggle.py` 在 `UNLOCKED`/`SHADE_LOCKED` 把 `mNotificationsScrim` alpha=0 并 GONE；锁屏 KEYGUARD/AOD 仍用原 scrim。
- **隐藏标签、列数、QQS 行数**（标签/列数等仍在 Infinity 分类内）
- **仍不做 / 待续**：页眉图与页眉时钟布局、`ClassicTileContent` 图标下方标签、dual-tone/qsmedia Overlay、页脚按钮真正隐藏、`qs_tile_haptic` 覆盖 Voltage `TileHapticsViewModel`。Voltage 17 infinite grid **不读** `qs_tiles_rows`。模糊半径仍走 Voltage Monet `shade_blur_radius`

## 2. 为什么做成补丁

Voltage 自带 Compose `Tile.kt` **不读** `QS_PANEL_STYLE` / 外形 / 经典轮廓。只加 Settings 开关不会变样子。Infinity dump 按 Lunaris/A16 写，**不能**整包叠进 Voltage 17。因此 Settings 写同一批 keys，SystemUI 用 Voltage 文件上的小补丁 + 新文件。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| 设置页 XML / Java | `vendor/auroraos/personalizations/res/xml/aurora_quicksettings.xml`、`aurora_qs_layout_settings.xml`、`…/fragments/QuickSettings.java`、`LayoutSettings.java` |
| 预设写入 | `vendor/auroraos/personalizations/src/com/custom/settings/utils/AuroraOsQsStylePreset.java` |
| Settings 常量 | `vendor/auroraos/frameworks/base/patches/settings_system_constants.snippet` |
| Voltage 钩子 | `vendor/auroraos/systemui/qs-style/`（`AuroraQsStyle.kt`、`QSTileIconShapes.kt`、三个 Repository、`patches/patch_aurora_qs_style.py`、`patch_infinity_qs_modules.py`、`patch_infinity_tile_colors.py`、`patch_bluetooth_tile_dialog.py`） |
| Infinity 模块副本 | `vendor/auroraos/systemui/.../Infinity*Module.kt` + `MediaSessionTrackHelper.kt`（由 `apply-aurora-qs-style.sh` 选择性拷贝） |
| apply | `scripts/apply-aurora-qs-style.sh`（由 `apply-aurora-system.sh` 在 `AURORA_QS_STYLE=1` 时调用） |
| 开关 | `docs/aurora-patch-toggles.md` → `AURORA_QS_STYLE` / `QS_INFINITY` |

干净树重放：

```bash
bash scripts/apply-all.sh
# 或单独：
SOURCE_DIR=$PWD/source bash scripts/apply-aurora-qs-style.sh
```

`apply-aurora-qs-style.sh` 会拷贝 Infinity 模块、打 `QSFragmentCompose` / 磁贴色 / 蓝牙对话框，并注册 `InternetDialogManager` + `AccessPointController`（HyperOS 连接胶囊必需）。

幂等：`cp` 覆盖新文件；python 用 `// AuroraOS: Voltage QS panel style` MARKER 跳过已打过的 hunk；`Settings.java` 用既有 Infinity QS MARKER 刷新常量。

## 4. AOSP 落点

| 路径 | 改动类型 | 说明 |
|------|----------|------|
| `frameworks/base/core/java/android/provider/Settings.java` | snippet | `QS_PANEL_STYLE`、`QS_TILES_COLUMNS` 等 |
| `…/infinitegrid/AuroraQsStyle.kt` | vendor 副本 | `rememberQsClassicStyle` 等 |
| `…/infinitegrid/QSTileIconShapes.kt` | vendor 副本 | 经典轮廓 Path |
| `…/infinitegrid/{InfiniteGridLayout,Tile,CommonTile}.kt` | python | iconOnly / tileRadius / clipShape |
| `…/compose/QuickQuickSettings.kt` | python | QQS iconOnly |
| `…/data/repository/{QSColumns,QuickQuickSettingsRow,LargeTileSpan}Repository.kt` | vendor 副本 | 行列 + classic span=1 |
| `…/QSColumnsViewModel.kt`、`LargeTileSpanInteractor.kt` | python | classicStyle → largeSpan 1 |
| `packages/apps/Settings/Personalizations/` | vendor 副本 | Plus! 快速设置页 |

不要改：`source-lunaris/`、`source-ascp/`。不要把 InfinitySuite APK 编进产品。不要 `QS_INFINITY=1` 叠 dump。

## 5. 实现要点

- 预设 0–3 见 `AuroraOsQsStylePreset`
- 卡片外形值 **不是** 0–3 连号：0 动态、4 正圆、2 圆角方、1 方圆
- 经典轮廓是 **字符串**（`Settings.System.getString`），默认 `circle`
- 行列：`QSColumnsRepository` 读 `qs_tiles_columns(+_landscape)`；QQS 行读 `qqs_tiles_rows`
- 分屏：Voltage 已有 `Settings.System.QS_SPLIT_SHADE`（`SplitShadeStateControllerImpl`）
- 偏好类必须是 `com.voltage.support.preferences.*`

## 6. 上游更新后怎么做

1. Voltage `repo sync`
2. `bash scripts/apply-all.sh`
3. 若 python 锚点找不到：对照 Voltage `Tile.kt` / `InfiniteGridLayout.kt` 更新 `patch_aurora_qs_style.py`，不要改去叠 dump
4. 失败记入 `docs/TROUBLESHOOTING.md`

## 7. 验证

- apply 后：`source/.../AuroraQsStyle.kt` 存在；`InfiniteGridLayout.kt` 含 `rememberQsClassicStyle`
- `Settings.java` 含 `QS_TILES_COLUMNS`
- `bash scripts/validate-auroraaosp-tree.sh`
- 增量 SystemUI：`SKIP_APPLY=1 WITH_POWER_LAYERS=0 JOBS=10 bash scripts/build-systemui-only.sh`（用户点 bacon 才全量）
- 真机：Plus! → 快速设置改预设/卡片经典/外形/列数，下拉 QS 应变。改完可能要等 SystemUI 读 Settings（钩子是 ContentObserver，一般不用重启）

## 8. 搜索关键词

`rememberQsClassicStyle`、`AuroraQsStyle`、`AURORA_QS_STYLE`、`infinity_revamped_qs`、`QS_PANEL_STYLE`

## 9. 相关文档

- `docs/TROUBLESHOOTING.md`：Infinity QS 面板样式
- `docs/infinityx-lunaris-auroraos-layers.md`
- 对照：`reference/feature-mirrors/infinityx/`
