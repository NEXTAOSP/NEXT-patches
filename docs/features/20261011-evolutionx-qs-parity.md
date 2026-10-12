# EvolutionX QS settings parity (framework = 3)

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-10-11 |
| 开关 | `AURORA_QS_STYLE=1`、`PLASMA_QS_EVO_DUAL=1`、`PLASMA_QS_SLIDERS=1`（Material 面板） |
| 上游基线 | VoltageOS 17（`source/`） |

## 1. 用户能看到什么

- Plus → 快速设置 → **QS 框架 = EvolutionX** 时，**EvolutionX 选项** 分类与 EvoX 设置页结构对齐：
  - **Dual shade**（竖屏/横屏 Separate/Combined，既有 xor）
  - **界面**：单色调 QS、磁贴 alternate 色、媒体播放器显示策略、squiggle、紧凑媒体
  - **亮度滑块**：显示时机、音量滑块、滑块形状/位置、滑块触感、自动亮度、铃声模式
  - **布局**：`qs_widget_*` 面板（默认 **false**，与 EvoX 一致）、经典/卡片、磁贴形状/图标/标签/动画、行列布局、磁贴触感
  - **页脚**：流量用量、编辑/电源/设置按钮显示
- **InfinityX（fw=1）** 与 **EvolutionX（fw=3）** 共用同一套 `qs_panel_style` / `qs_tile_*` Compose 读取逻辑（不再仅门控 fw==1）。

## 2. 真相源

| 角色 | 路径 |
|------|------|
| Settings UI | `vendor/auroraos/personalizations/`（`aurora_quicksettings.xml`、`QuickSettings.java`、strings/arrays） |
| QS 样式门控 | `vendor/auroraos/systemui/qs-style/AuroraQsStyle.kt`、`LargeTileSpanRepository.kt` |
| SystemUI 消费者 | `vendor/auroraos/systemui/qs-style/patches/patch_qs_evo_prefs_consumers.py` |
| 触感 helper | `vendor/auroraos/systemui/qs-style/TileHaptic.kt`（磁贴 + `qs_brightness_slider_haptic`） |
| Material 竖滑条 | `vendor/plasmaos/systemui/.../MaterialVerticalBrightnessSlider.kt` |
| apply | `scripts/apply-aurora-qs-style.sh`（末尾调用 `patch_qs_evo_prefs_consumers.py`） |

```bash
bash scripts/apply-aurora-qs-style.sh
bash scripts/apply-aurora-system.sh   # Personalizations → Settings
```

## 3. SystemUI 已接线

| 设置键 | 消费者 |
|--------|--------|
| `qs_footer_show_edit` | `Toolbar.kt`、`PaginatedGridLayout.kt` |
| `qs_footer_show_settings` / `qs_footer_show_power_menu` | `Toolbar.kt`、`FooterActions.kt` |
| `qs_tile_haptic` | `Tile.kt`（`rememberTileHaptic` + MSDL 门控） |
| `qs_tile_animation_style` | `Tile.kt` + `TileToggleAnimation.kt` |
| `qs_brightness_slider_haptic` | `MaterialVerticalBrightnessSlider.kt` |
| `single_qs_tone_enabled`（fw=3） | `rememberDualTargetSingleTone()` → Infinity 磁贴着色路径 |
| `qs_tile_alternate_color` | `CustomColorScheme.kt`（既有） |
| `qs_show_brightness_slider` / `qs_brightness_slider_position` | `QSFragmentCompose.kt`（Secure，既有） |
| `qs_show_volume_slider`（System，0/1/2 = 仅亮度/双滑块/仅音量） | `BrightnessSliderContainer` + `EvoQsVolumeSlider.kt`；`MaterialControlPanel` |
| `qs_brightness_slider_shape`（0–3） | `rememberEvoSliderShapeMode` → 圆角；Material 竖条 rounded |
| `qs_show_ringer_mode` | `EvoQsVolumeSlider` 铃声按钮；Material 竖条长按门控 |
| `qs_show_auto_brightness` | `BrightnessSlider.kt`（既有 Secure） |
| `qs_show_data_usage` | `BuildNumber.kt`（页脚流量） |
| `notification_bg_alternate_color` | `NotificationBackgroundView`（surfaceEffect2 / SurfaceContainerHighest） |
| 锁屏 QS / `qstile_requires_unlocking` | Plus Evolution 分类 XML（Secure） |

## 4. 仍偏弱 / 依赖 Settings 注入

| 键 | 说明 |
|----|------|
| `qs_show_media_player` | Secure 列表语义已改为 Hide/Top/Bottom；Compose 媒体栏完整位置策略仍依赖既有 Media 宿主 |
| `status_bar_custom_header` | 链到 `QsHeaderImageSettings`；需 Settings 包含 Alpha fragment |
| Settings UI 文案 | 改 `vendor/auroraos/personalizations` 后须重编 Settings 并刷入 system_ext（禁止热推 Settings.apk） |

## 5. 验证

```bash
grep -r aurora_qs_evo_interface vendor/auroraos/personalizations
grep EvoX QS pref consumers source/frameworks/base/packages/SystemUI -r
python3 vendor/auroraos/systemui/qs-style/patches/patch_qs_evo_prefs_consumers.py source/frameworks/base  # 二次应 already
```

修改 Evolution 分类 XML/Java 后须 **刷入 system_ext Settings**（禁止 cerro 热推 Settings.apk）。SystemUI 改动：`m SystemUI` + 热推 + `watch-systemui-stability.sh`。
