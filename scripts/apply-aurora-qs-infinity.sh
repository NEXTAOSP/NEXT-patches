#!/usr/bin/env bash
# InfinityX QS 全套（从 InfinityX_cerro_src 同步 + 应用到 source）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
AURORAOS="$ROOT/vendor/auroraos"
SYSUI_ROOT="$AURORAOS/systemui"
# shellcheck source=load-aurora-patch-toggles.sh
source "$ROOT/scripts/load-aurora-patch-toggles.sh" 2>/dev/null || true
BACKUP_TASK="apply-aurora-qs-infinity"
BACKUP_PATHS=(
  vendor/auroraos/systemui
  vendor/auroraos/frameworks/base/patches/settings_system_constants.snippet
  vendor/auroraos/frameworks/base/patches/settings_secure_constants.snippet
  vendor/auroraos/personalizations/src/com/custom/settings/fragments/QuickSettings.java
  vendor/auroraos/personalizations/src/com/custom/settings/fragments/LayoutSettings.java
  vendor/auroraos/personalizations/res/xml/aurora_quicksettings.xml
  vendor/auroraos/personalizations/res/xml/aurora_qs_layout_settings.xml
  vendor/auroraos/personalizations/res/values/aurora_arrays.xml
  vendor/auroraos/personalizations/res/values/aurora_strings.xml
  vendor/auroraos/personalizations/res/values-zh-rCN/aurora_strings.xml
  scripts/apply-aurora-qs-infinity.sh
  scripts/sync-infinityx-systemui.sh
  scripts/aurora-backup.sh
  scripts/plasma-rollback.sh
)

if [[ -x "$ROOT/scripts/aurora-backup.sh" ]]; then
  bash "$ROOT/scripts/aurora-backup.sh" begin "$BACKUP_TASK" "${BACKUP_PATHS[@]}"
fi

if [[ ! -d "$SOURCE_DIR/build" ]]; then
  echo "[artistos-qs] 错误: 源码未就绪: $SOURCE_DIR"
  exit 1
fi

bash "$ROOT/scripts/sync-infinityx-systemui.sh"

FB="$SOURCE_DIR/frameworks/base"
SYSUI_SRC="$SOURCE_DIR/frameworks/base/packages/SystemUI"
SYSUI_RES="$SOURCE_DIR/frameworks/base/packages/SystemUI/res"
VENDOR_SYSUI="$SYSUI_ROOT/frameworks/base/packages/SystemUI"

python3 - "$FB/core/java/android/provider/Settings.java" \
  "$AURORAOS/frameworks/base/patches/settings_system_constants.snippet" <<'PY'
import re
import sys
from pathlib import Path

settings = Path(sys.argv[1])
snippet = Path(sys.argv[2]).read_text(encoding="utf-8")
text = settings.read_text(encoding="utf-8")
marker = "// AuroraOS: InfinityX QS + animation settings"
if marker in text:
    text = re.sub(
        r"        // AuroraOS: InfinityX QS \+ animation settings[\s\S]*?"
        r"(?=        /\*\*\n         \* Checks if the specified app can modify system settings\.)",
        snippet,
        text,
        count=1,
    )
    settings.write_text(text, encoding="utf-8")
    print(f"[artistos-qs] refreshed {settings} constants")
    sys.exit(0)
if "SINGLE_QS_TONE_ENABLED" in text:
    print(f"[artistos-qs] {settings.name}: InfinityX QS constants already in tree, skip insert")
    sys.exit(0)
anchor = "        /**\n         * Checks if the specified app can modify system settings."
idx = text.find(anchor)
if idx == -1:
    sys.exit("Settings.java: anchor not found")
text = text[:idx] + snippet + text[idx:]
settings.write_text(text, encoding="utf-8")
print(f"[artistos-qs] patched {settings}")
PY

python3 - "$FB/core/java/android/provider/Settings.java" \
  "$AURORAOS/frameworks/base/patches/settings_secure_constants.snippet" <<'PY'
import re
import sys
from pathlib import Path

settings = Path(sys.argv[1])
snippet = Path(sys.argv[2]).read_text(encoding="utf-8")
text = settings.read_text(encoding="utf-8")
marker = "// AuroraOS: InfinityX QS slider settings"
if marker in text:
    text = re.sub(
        r"        // AuroraOS: InfinityX QS slider settings[\s\S]*?"
        r"(?=        /\*\*\n         \* What behavior should be invoked when the volume hush gesture)",
        snippet,
        text,
        count=1,
    )
    settings.write_text(text, encoding="utf-8")
    print(f"[artistos-qs] refreshed Secure constants in {settings}")
    sys.exit(0)
if "VOLUME_DIALOG_HAPTIC_FEEDBACK" in text:
    print(f"[artistos-qs] Secure constants already present in {settings}")
    sys.exit(0)
anchor = "        public static final String VOLUME_DIALOG_DISMISS_TIMEOUT = \"volume_dialog_dismiss_timeout\";\n\n        /**\n         * What behavior should be invoked when the volume hush gesture"
if text.find(anchor) == -1:
    anchor = (
        "        public static final String VOLUME_DIALOG_DISMISS_TIMEOUT = \"volume_dialog_dismiss_timeout\";\n\n"
        "        /**\n         * Volume dialog haptic feedback"
    )
idx = text.find(anchor)
if idx == -1:
    sys.exit("Settings.java Secure: anchor not found")
insert_at = text.find("\n", idx) + 1
text = text[:insert_at] + "\n" + snippet + text[insert_at:]
settings.write_text(text, encoding="utf-8")
print(f"[artistos-qs] patched Secure constants in {settings}")
PY

echo "[artistos-qs] 应用 InfinityX QS 面板样式（仅 qs/panels，不覆盖 Voltage SystemUI 其它树）..."

# 不加 vendor res/dagger/compose-features：Voltage 17 API 对不齐。
INFINITY_SYNC_DIRS=(
  src/com/android/systemui/qs/panels
)

for rel in "${INFINITY_SYNC_DIRS[@]}"; do
  src="$VENDOR_SYSUI/$rel"
  dst="$SYSUI_SRC/$rel"
  if [[ ! -d "$src" ]]; then
    echo "[artistos-qs] 警告: vendor 缺失目录 $rel" >&2
    continue
  fi
  mkdir -p "$(dirname "$dst")"
  # 不用 --delete：保留 Voltage 独有文件（如 qs/dagger/voltage/VoltageModule.kt）
  rsync -a "$src/" "$dst/"
  echo "[artistos-qs] -> ${rel}/"
done

# Lunaris Evo Material QS 控件（InfinityX 已自带 Infinity*Module）
LUNARIS_QS_OBSOLETE=(
  src/com/android/systemui/qs/panels/ui/compose/MaterialBrightnessExpandedPopup.kt
  src/com/android/systemui/qs/panels/ui/compose/MaterialControlPanel.kt
  src/com/android/systemui/qs/panels/ui/compose/MaterialMusicPlayer.kt
  src/com/android/systemui/qs/panels/ui/compose/MaterialVerticalBrightnessSlider.kt
  src/com/android/systemui/qs/panels/ui/compose/MaterialVerticalVolumeSlider.kt
  src/com/android/systemui/qs/panels/ui/compose/IosMusicPlayer.kt
  src/com/android/systemui/qs/panels/ui/compose/infinitegrid/AxTileStyle.kt
)
for rel in "${LUNARIS_QS_OBSOLETE[@]}"; do
  if [[ -e "$SYSUI_SRC/$rel" ]]; then
    rm -f "$SYSUI_SRC/$rel"
    echo "[artistos-qs] 已删除 Lunaris 残留 $rel"
  fi
done

# scrim / lunaris / logo / onthego — 仍用 Lunaris 版
if [[ -d "$FB/.git" ]]; then
  bash "$ROOT/scripts/restore-lunaris-systemui-build.sh"
  # Voltage aprotoc -I 为 SystemUI 根目录；Infinity dump 的 tiles.proto 用了 frameworks/base/... 路径会编不过
  for p in \
    packages/SystemUI/src/com/android/systemui/qs/proto/tiles.proto \
    packages/SystemUI/src/com/android/systemui/dump/sysui.proto \
    packages/SystemUI/src/com/android/systemui/util/proto/component_name.proto
  do
    if git -C "$FB" cat-file -e "HEAD:$p" 2>/dev/null; then
      git -C "$FB" checkout HEAD -- "$p"
      echo "[artistos-qs] 已恢复 Voltage proto $p"
    fi
  done
  if git -C "$FB" cat-file -e "HEAD:packages/SystemUI/src/com/android/systemui/qs/dagger/voltage/VoltageModule.kt" 2>/dev/null; then
    git -C "$FB" checkout HEAD -- packages/SystemUI/src/com/android/systemui/qs/dagger/voltage/
    echo "[artistos-qs] 已恢复 VoltageModule"
  fi
fi

if [[ -d "$SOURCE_DIR/lineage-sdk/.git" ]]; then
  git -C "$SOURCE_DIR/lineage-sdk" checkout HEAD -- \
    sdk/src/java/lineageos/providers/LineageSettings.java
  echo "[artistos-qs] 已恢复 lineage-sdk LineageSettings.java"
fi

rm -f "$SOURCE_DIR/frameworks/base/packages/SystemUI/compose/features/src/com/android/systemui/qs/footer/ui/compose/SystemSettingHelpers.kt"

UDFPS_KT="$SYSUI_ROOT/frameworks/base/packages/SystemUI/src/com/android/systemui/biometrics/UdfpsFpIconDrawable.kt"
if [[ -f "$UDFPS_KT" ]]; then
  mkdir -p "$(dirname "$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/biometrics")"
  cp -a "$UDFPS_KT" "$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/biometrics/UdfpsFpIconDrawable.kt"
  python3 "$SYSUI_ROOT/patches/udfps_icon_drawable_scale.py" \
    "$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/biometrics/UdfpsIconDrawable.java" \
    2>/dev/null || true
  echo "[artistos-qs] -> UdfpsFpIconDrawable.kt (AuroraOS)"
fi

# Infinity media panel helper lives outside qs/panels sync tree
MEDIA_HELPER_SRC="$VENDOR_SYSUI/src/com/android/systemui/statusbar/util/MediaSessionTrackHelper.kt"
MEDIA_HELPER_DST="$SYSUI_SRC/src/com/android/systemui/statusbar/util/MediaSessionTrackHelper.kt"
if [[ -f "$MEDIA_HELPER_SRC" ]]; then
  mkdir -p "$(dirname "$MEDIA_HELPER_DST")"
  cp -a "$MEDIA_HELPER_SRC" "$MEDIA_HELPER_DST"
  echo "[artistos-qs] -> statusbar/util/MediaSessionTrackHelper.kt"
fi

# 清理 source 中已废弃的 hybrid 路径
SOURCE_OBSOLETE=(
  "$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/temporarydisplay/helper"
  "$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/quicklook/ui"
  "$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/stylus/ui"
  "$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/smartspace/ui/SmartspaceView.kt"
  "$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/infinitegrid/AuroraOsQsCompositionLocals.kt"
  "$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/infinitegrid/AuroraOsTileColors.kt"
  "$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/infinitegrid/InfinityQsStyleHelper.kt"
  "$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/infinitegrid/Tile.kt.infinityx"
)
for p in "${SOURCE_OBSOLETE[@]}"; do
  if [[ -e "$p" ]]; then
    rm -rf "$p"
    echo "[artistos-qs] 已清理 source ${p#$SOURCE_DIR/}"
  fi
done

python3 "$SYSUI_ROOT/patches/remove_material_control_panel.py" "$SYSUI_SRC" 2>/dev/null || true
python3 "$SYSUI_ROOT/patches/dependency_internet_providers.py" \
  "$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/Dependency.java" 2>/dev/null || true
python3 "$SYSUI_ROOT/patches/dependency_ax_ambient_state.py" \
  "$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/Dependency.java" 2>/dev/null || true

python3 "$SYSUI_ROOT/patches/quicksettings_elements.py" \
  "$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/qs/shared/ui/QuickSettings.kt" 2>/dev/null || true

if patch_enabled QS_SHADE_VISIBILITY 2>/dev/null; then
  python3 "$SYSUI_ROOT/patches/qs_shade_visibility_fixes.py" "$SYSUI_SRC"
else
  echo "[patch-toggles] OFF QS_SHADE_VISIBILITY (skip qs_shade_visibility_fixes.py)"
fi

# InfinityX portrait left-notif / right-QS withdrawn 2026-10-05
# (backup: backups/portrait-qs-split-20261005/)
python3 "$SYSUI_ROOT/patches/patch_land_notif_scrim_toggle.py" "$SOURCE_DIR" || true

if patch_enabled QS_PIXEL_SHADE_ANIMATION 2>/dev/null; then
  python3 "$SYSUI_ROOT/patches/pixel_shade_animation.py" \
    "$SYSUI_SRC/src/com/android/systemui/shade/QuickSettingsControllerImpl.java" 2>/dev/null || true
else
  echo "[patch-toggles] OFF QS_PIXEL_SHADE_ANIMATION (skip pixel_shade_animation.py)"
fi

if patch_enabled QS_REMOVE_LEGACY_TILES 2>/dev/null; then
  SYSUI_TILES="$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/qs/tiles"
  rm -f "$SYSUI_TILES/WifiTile.java" \
        "$SYSUI_TILES/CellularTile.java" \
        "$SYSUI_TILES/VolumeQSTile.kt" 2>/dev/null || true
  LINEAGE_MODULE="$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/lineage/LineageModule.kt"
  if [[ -f "$LINEAGE_MODULE" ]]; then
    python3 "$SYSUI_ROOT/patches/lineage_module_remove_volume_qs.py" "$LINEAGE_MODULE" 2>/dev/null || true
    python3 "$SYSUI_ROOT/patches/lineage_module_dedupe_connectivity.py" "$LINEAGE_MODULE" 2>/dev/null || true
  fi
else
  echo "[patch-toggles] OFF QS_REMOVE_LEGACY_TILES (skip legacy tile removal)"
fi

SYSUI_RES="$SOURCE_DIR/frameworks/base/packages/SystemUI/res"
mkdir -p "$SYSUI_RES/drawable" "$SYSUI_RES/values" "$SYSUI_RES/values-night" "$SYSUI_RES/values-zh-rCN"
for f in ic_wifi_24.xml ic_wifi_off_24.xml ic_signal_cellular_alt_24.xml ic_mobiledata_off_24.xml \
  container_background_accent.xml time_container_background.xml; do
  if [[ -f "$SYSUI_ROOT/res/drawable/$f" ]]; then
    cp -a "$SYSUI_ROOT/res/drawable/$f" "$SYSUI_RES/drawable/$f"
  fi
done
for f in qs_header.xml qqs_header.xml; do
  if [[ -f "$SYSUI_ROOT/res/xml/$f" ]]; then
    mkdir -p "$SYSUI_RES/xml"
    cp -a "$SYSUI_ROOT/res/xml/$f" "$SYSUI_RES/xml/$f"
  fi
done
for f in infinity_colors.xml; do
  if [[ -f "$SYSUI_ROOT/res/values/$f" ]]; then
    cp -a "$SYSUI_ROOT/res/values/$f" "$SYSUI_RES/values/$f"
  fi
  if [[ -f "$SYSUI_ROOT/res/values-night/$f" ]]; then
    cp -a "$SYSUI_ROOT/res/values-night/$f" "$SYSUI_RES/values-night/$f"
  fi
done
if [[ -f "$SYSUI_ROOT/res/values/aurora_strings.xml" ]]; then
  cp -a "$SYSUI_ROOT/res/values/aurora_strings.xml" "$SYSUI_RES/values/"
fi
if [[ -f "$SYSUI_ROOT/res/values-zh-rCN/aurora_strings.xml" ]]; then
  cp -a "$SYSUI_ROOT/res/values-zh-rCN/aurora_strings.xml" "$SYSUI_RES/values-zh-rCN/"
fi

echo "[artistos-qs] InfinityX QS 已应用到 source"

if [[ -x "$ROOT/scripts/aurora-backup.sh" ]]; then
  bash "$ROOT/scripts/aurora-backup.sh" finish "$BACKUP_TASK" "${BACKUP_PATHS[@]}"
fi
