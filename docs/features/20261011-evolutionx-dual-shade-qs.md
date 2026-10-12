# EvolutionX dual shade QS framework

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-10-11 |
| 开关 | `AURORA_QS_STYLE=1`、`PLASMA_QS_EVO_DUAL=1`（`PLASMA_QS_SLIDERS` 仅 Material 面板） |
| 上游基线 | VoltageOS 17（`source/`） |

## 1. 用户能看到什么

- Plus → 快速设置 → **QS 框架** 新增 **EvolutionX**（`aurora_qs_framework=3`）。
- EvoX 对齐的界面/亮度/布局/页脚项见 [`20261011-evolutionx-qs-parity.md`](20261011-evolutionx-qs-parity.md)。
- 选 EvolutionX 后出现 **EvolutionX 选项**：
  - **竖屏布局** / **横屏布局**：各一项 **分离 / 合并**（`aurora_dual_shade_portrait` / `aurora_dual_shade_landscape`，1=分离，0=合并）。
  - **分离**：左半下拉仅通知，右半仅 QS（xor，直到 shade 完全关闭）；竖屏默认分离，横屏默认合并（与截图一致）。
  - **合并**：经典叠拉通知+QS。
  - Evo **媒体+竖向亮度/音量** 开关（`qs_widget_*`）移入本分类，不再在页面底部常驻。
- 选 EvolutionX 时隐藏 **横屏分屏 QS**（`qs_split_shade`）分类；横屏分离由上述横屏布局项代替。

**边界**：不用 `Secure.dual_shade`、不启用全局 `scene_container`；仅 framework=3 时 SystemUI xor 逻辑生效。

## 2. 为什么做成补丁

- EvoX 上游只有全局 `dual_shade` + `scene_container`，在 Voltage Compose QS 上不可用。
- 可重放 xor 手势已验证于 `backups/portrait-qs-split-20261005/`，改为按方向读 System 键并门控 `aurora_qs_framework==3`。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| Settings UI | `vendor/auroraos/personalizations/`（`aurora_quicksettings.xml`、`QuickSettings.java`、strings/arrays） |
| Settings.System 常量 | `vendor/auroraos/frameworks/base/patches/settings_system_constants.snippet` |
| SystemUI xor | `vendor/auroraos/systemui/qs-style/patches/patch_qs_dual_shade_evo.py` |
| Material 面板门控 | `vendor/plasmaos/systemui/patches/patch_qs_material_control_panel.py`（framework==3） |
| apply | `scripts/apply-aurora-qs-style.sh`（`apply-aurora-system.sh` 在 `AURORA_QS_STYLE=1` 时调用） |
| 开关 | `docs/aurora-patch-toggles.md` → `PLASMA_QS_EVO_DUAL` |

```bash
bash scripts/apply-aurora-qs-style.sh
# 或 bash scripts/apply-aurora-system.sh
```

幂等：`QuickSettingsControllerImpl.java` 含 MARKER `PlasmaOS: EvolutionX dual shade xor`；patch 脚本可重复执行。

## 4. AOSP 落点

| 路径 | 改动类型 | 说明 |
|------|----------|------|
| `.../shade/QuickSettingsControllerImpl.java` | python patch | xor、observer、`isEvoDualShade*` |
| `.../shade/NotificationPanelViewController.java` | python patch | DOWN 手势、padding、关闭复位 |
| `.../qs/composefragment/QSFragmentCompose.kt` | python（sliders） | `MaterialControlPanel` 仅 framework=3 |
| `packages/apps/Settings/Personalizations/` | rsync/cp from vendor | Plus 设置 |

## 5. 实现要点

- **键**：`aurora_dual_shade_portrait`、`aurora_dual_shade_landscape`、`aurora_qs_framework=3`。
- **方法**：`isEvoDualShadeSeparate()`、`isEvoDualShadeShowingQs()`、`applyEvoDualShadeFromDown()`、`onEvoDualShadeClosed()`。
- **锚点**：`// AuroraOS: one-finger QS pulldown`（与 `patch_qs_quick_pulldown.py` 一致）。
- 修改 dual shade 或 framework 后 Settings 会 `restartSystemUI`；Plus XML/Java 需 **OTA / 分区刷入 Settings**，禁止热推 Settings.apk（cerro 历史问题）。

## 6. 上游更新后怎么做

1. `repo sync` / init Voltage 树
2. `bash scripts/apply-all.sh` 或 `apply-aurora-qs-style.sh`
3. 若 QSCI 锚点漂移：更新 `patch_qs_dual_shade_evo.py`，记入 `docs/TROUBLESHOOTING.md`

易漂移：`handleTouch` / `updateQsState` / NPVC `onPanelStateChanged`。

## 7. 验证

```bash
grep -r aurora_dual_shade vendor/auroraos source/packages/apps/Settings/Personalizations source/frameworks/base/packages/SystemUI/src/com/android/systemui/shade/QuickSettingsControllerImpl.java
python3 vendor/auroraos/systemui/qs-style/patches/patch_qs_dual_shade_evo.py source  # 两次应 already patched
m SystemUI
adb shell settings put system aurora_qs_framework 3
adb shell settings put system aurora_dual_shade_portrait 1
# 竖屏左/右下拉分别仅通知 / 仅 QS
bash scripts/watch-systemui-stability.sh
```

## 8. 搜索关键词

`EvolutionX dual shade xor`、`isEvoDualShadeSeparate`、`aurora_dual_shade_portrait`、`FRAMEWORK_EVOLUTION`。

## 9. 相关文档

- `docs/features/20261009-qs-compose-evox-sliders.md`（Material 面板）
- `docs/TROUBLESHOOTING.md` — EvolutionX dual shade / Settings 热推
