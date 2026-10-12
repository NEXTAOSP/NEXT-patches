# Launcher / 桌面网格可调

| 项 | 值 |
|----|-----|
| 状态 | 已接入 |
| 开关 | 无独立开关；随 `AURORA_SYSTEM`（`config.xml`）、`AURORA_ALPHADROID_PERSONALIZATIONS`（ThemePicker 补丁） |
| 互斥 | `AURORA_LUNARIS_LAUNCHER=1` 整包换桌面时，以 Lunaris 树为准，需单独验证网格 API |

## 行为

- **改行列数**：AlphaThemePicker → 主题 / 应用网格（`AppGridSettingsScreen`），经 `ThemePickerLib` 的 `DefaultShapeGridManager` 访问 Launcher `content://…/grid_control`。
- **长按桌面 → 壁纸**：`wallpaper_picker_package` 指向 `com.android.alpha.themepicker`。
- **Avium 绝招 → 更多桌面设置**：打开 `com.android.launcher3.settings.SettingsActivity`（图标缩放等），不含网格；网格仍在 ThemePicker。
- **大文件夹**：Avium `org/avium/launcher/folder` 未打入 Voltage 桌面（`LAUNCHER_AVIUM_INDEX` 会删掉 `folder/`）；与「改 4×5 / 5×5」无关。

## 真相源

| 路径 | 作用 |
|------|------|
| `vendor/auroraos/launcher3/patches/patch_launcher_grid_customization.py` | `GridCustomizationsProxy`：`is_default` 按 `GRID_NAME` 匹配 |
| `vendor/auroraos/alphadroid/patches/patch_theme_picker_grid_cursor.py` | `DefaultShapeGridManager`：正确读 Cursor 整型 `is_default` |
| `vendor/auroraos/launcher3/res/values/config.xml` | `wallpaper_picker_package` |
| `scripts/apply-cerro-lunaris-build.sh` | 调用 launcher 网格补丁 |
| `scripts/apply-aurora-alphadroid.sh` | 调用 ThemePicker 补丁 |

## 验证

1. `bash scripts/apply-all.sh`
2. 设置 → Alpha 主题 / 壁纸应用 → 应用网格：应列出多种规格且可切换。
3. `adb logcat -s DefaultShapeGridManager`：不应再出现 `Exactly one grid option should have isCurrent = true. Found 0`.

## 相关

- `docs/TROUBLESHOOTING.md` — 2026-09-28 桌面网格
- `docs/features/20260906-alphadroid-personalizations.md`
