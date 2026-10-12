#!/usr/bin/env bash
# Evolution X QS 全套（从 EvolutionX_src 同步 + 应用到 source）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
EVOX_SRC="${EVOX_SRC:-/home/rong/EvolutionX_src}"
AURORAOS="$ROOT/vendor/auroraos"
SYSUI_ROOT="$AURORAOS/systemui"
SYSUI_SRC="$SOURCE_DIR/frameworks/base/packages/SystemUI"
BACKUP_TASK="apply-aurora-qs-evolution"
BACKUP_PATHS=(
  vendor/auroraos/systemui
  vendor/auroraos/frameworks/base/patches/settings_system_constants.snippet
  vendor/auroraos/frameworks/base/patches/settings_secure_constants.snippet
  vendor/auroraos/personalizations/src/com/custom/settings/utils/AuroraOsQsStylePreset.java
  vendor/auroraos/personalizations/src/com/custom/settings/fragments/QuickSettings.java
  vendor/auroraos/personalizations/res/xml/aurora_quicksettings.xml
  vendor/auroraos/personalizations/res/values/aurora_arrays.xml
  vendor/auroraos/personalizations/res/values/aurora_strings.xml
  vendor/auroraos/personalizations/res/values-zh-rCN/aurora_strings.xml
  scripts/apply-aurora-qs-evolution.sh
  scripts/sync-evolutionx-systemui.sh
  scripts/apply-aurora-system.sh
  scripts/aurora-backup.sh
  scripts/plasma-rollback.sh
)

overlay_evo_volume_from_vendor() {
  local rel
  for rel in \
    src/com/android/systemui/shade/QQSGestureListener.kt; do
    if [[ -e "$SYSUI_ROOT/frameworks/base/packages/SystemUI/$rel" ]]; then
      mkdir -p "$(dirname "$SYSUI_SRC/$rel")"
      if [[ -d "$SYSUI_ROOT/frameworks/base/packages/SystemUI/$rel" ]]; then
        rsync -a --delete \
          "$SYSUI_ROOT/frameworks/base/packages/SystemUI/$rel/" \
          "$SYSUI_SRC/$rel/"
      else
        cp -a "$SYSUI_ROOT/frameworks/base/packages/SystemUI/$rel" "$SYSUI_SRC/$rel"
      fi
      echo "[artistos-qs-evo] 覆盖 Lunaris 恢复项 -> $rel"
    fi
  done
}

if [[ -x "$ROOT/scripts/aurora-backup.sh" ]]; then
  bash "$ROOT/scripts/aurora-backup.sh" begin "$BACKUP_TASK" "${BACKUP_PATHS[@]}"
fi

if [[ ! -d "$SOURCE_DIR/build" ]]; then
  echo "[artistos-qs-evo] 错误: 源码未就绪: $SOURCE_DIR"
  exit 1
fi

bash "$ROOT/scripts/sync-evolutionx-systemui.sh"

QSC_VENDOR="$SYSUI_ROOT/frameworks/base/packages/SystemUI/src/com/android/systemui/shade/QuickSettingsControllerImpl.java"
LINEAGE_MODULE="$SYSUI_ROOT/frameworks/base/packages/SystemUI/src/com/android/systemui/lineage/LineageModule.kt"
if [[ -f "$QSC_VENDOR" ]]; then
  python3 "$SYSUI_ROOT/patches/pixel_shade_animation.py" "$QSC_VENDOR"
fi
if [[ -f "$LINEAGE_MODULE" ]]; then
  python3 "$SYSUI_ROOT/patches/lineage_module_remove_volume_qs.py" "$LINEAGE_MODULE"
fi

bash "$ROOT/scripts/restore-lunaris-systemui-build.sh"

FB="$SOURCE_DIR/frameworks/base"

python3 - "$FB/core/java/android/provider/Settings.java" \
  "$AURORAOS/frameworks/base/patches/settings_system_constants.snippet" <<'PY'
import re
import sys
from pathlib import Path

settings = Path(sys.argv[1])
snippet = Path(sys.argv[2]).read_text(encoding="utf-8")
text = settings.read_text(encoding="utf-8")
marker = "// AuroraOS: Evolution X QS extras"
legacy_block = "// AuroraOS: Evolution X QS + animation settings"
legacy_infinity = "// AuroraOS: InfinityX QS + animation settings"
if legacy_infinity in snippet:
    snippet = snippet.replace(legacy_infinity, marker)
if legacy_block in snippet:
    snippet = snippet.replace(legacy_block, marker)
# Remove old duplicate blocks from prior applies
for old in (legacy_block, legacy_infinity):
    if old in text:
        text = re.sub(
            r"        // AuroraOS: (?:Evolution X|InfinityX) QS \+ animation settings[\s\S]*?"
            r"(?=        /\*\*\n         \* Checks if the specified app can modify system settings\.)",
            "",
            text,
            count=1,
        )
if "QS_SHOW_VOLUME_SLIDER" in text and "AURORA_SOUND_PRESET" in text:
    settings.write_text(text, encoding="utf-8")
    print(f"[artistos-qs-evo] {settings.name}: Evo QS extras already in tree")
    sys.exit(0)
if marker in text:
    text = re.sub(
        r"        // AuroraOS: Evolution X QS extras[\s\S]*?"
        r"(?=        /\*\*\n         \* Checks if the specified app can modify system settings\.)",
        snippet,
        text,
        count=1,
    )
    settings.write_text(text, encoding="utf-8")
    print(f"[artistos-qs-evo] refreshed {settings} constants")
    sys.exit(0)
if "QS_WIDGET_PANEL" in text:
    print(f"[artistos-qs-evo] {settings.name}: Lunaris QS constants present, skip snippet insert")
    settings.write_text(text, encoding="utf-8")
    sys.exit(0)
anchor = "        /**\n         * Checks if the specified app can modify system settings."
idx = text.find(anchor)
if idx == -1:
    sys.exit("Settings.java: anchor not found")
text = text[:idx] + snippet + text[idx:]
settings.write_text(text, encoding="utf-8")
print(f"[artistos-qs-evo] patched {settings}")
PY

python3 - "$FB/core/java/android/provider/Settings.java" \
  "$AURORAOS/frameworks/base/patches/settings_secure_constants.snippet" <<'PY'
import re
import sys
from pathlib import Path

settings = Path(sys.argv[1])
snippet = Path(sys.argv[2]).read_text(encoding="utf-8")
text = settings.read_text(encoding="utf-8")
marker = "// AuroraOS: Evolution X QS slider settings"
legacy = "// AuroraOS: InfinityX QS slider settings"
if legacy in snippet:
    snippet = snippet.replace(legacy, marker)
if marker in text or legacy in text:
    text = re.sub(
        r"        // AuroraOS: (?:Evolution X|InfinityX) QS slider settings[\s\S]*?"
        r"(?=        /\*\*\n         \* What behavior should be invoked when the volume hush gesture)",
        snippet,
        text,
        count=1,
    )
    settings.write_text(text, encoding="utf-8")
    print(f"[artistos-qs-evo] refreshed Secure constants in {settings}")
    sys.exit(0)
if "VOLUME_DIALOG_HAPTIC_FEEDBACK" in text:
    print(f"[artistos-qs-evo] Secure constants already present in {settings}")
    sys.exit(0)
anchor = "        public static final String VOLUME_DIALOG_DISMISS_TIMEOUT = \"volume_dialog_dismiss_timeout\";\n\n        /**\n         * What behavior should be invoked when the volume hush gesture"
idx = text.find(anchor)
if idx == -1:
    sys.exit("Settings.java Secure: anchor not found")
insert_at = text.find("\n", idx) + 1
text = text[:insert_at] + "\n" + snippet + text[insert_at:]
settings.write_text(text, encoding="utf-8")
print(f"[artistos-qs-evo] patched Secure constants in {settings}")
PY

echo "[artistos-qs-evo] 复制 Evolution X SystemUI 模块到 source ..."
while IFS= read -r -d '' src; do
  rel="${src#$SYSUI_ROOT/}"
  case "$rel" in
    patches/*|*.infinityx) continue ;;
    frameworks/base/packages/SystemUI/src/com/android/systemui/smartspace/ui/SmartspaceView.kt) continue ;;
  esac
  dst="$SOURCE_DIR/$rel"
  mkdir -p "$(dirname "$dst")"
  cp -a "$src" "$dst"
  echo "[artistos-qs-evo] -> $rel"
done < <(find "$SYSUI_ROOT" -type f ! -path '*/patches/*' ! -name '*.infinityx' -print0)

if [[ -d "$FB/.git" ]]; then
  bash "$ROOT/scripts/restore-lunaris-systemui-build.sh"
fi

overlay_evo_volume_from_vendor

python3 "$SYSUI_ROOT/patches/pixel_shade_animation.py" \
  "$SYSUI_SRC/src/com/android/systemui/shade/QuickSettingsControllerImpl.java" 2>/dev/null || true

if [[ -d "$FB/.git" ]]; then
  git -C "$FB" checkout HEAD -- \
    packages/SystemUI/src/com/android/systemui/qs/panels/ui/viewmodel/toolbar/ToolbarViewModel.kt \
    packages/SystemUI/src/com/android/systemui/media/controls/ui/view/WaveformSeekBar.kt
  echo "[artistos-qs-evo] 已恢复 Lunaris ToolbarViewModel / WaveformSeekBar"
fi

EVO_UTIL="$EVOX_SRC/frameworks/base/core/java/com/android/internal/util/evolution"
DEST_UTIL="$FB/core/java/com/android/internal/util/evolution"
if [[ -d "$EVO_UTIL" ]]; then
  mkdir -p "$DEST_UTIL"
  for util_file in OmniJawsClient.java OnTheGoUtils.java Utils.java; do
    if [[ -f "$EVO_UTIL/$util_file" ]]; then
      cp -a "$EVO_UTIL/$util_file" "$DEST_UTIL/$util_file"
      echo "[artistos-qs-evo] -> frameworks/base/.../evolution/$util_file"
    fi
  done
fi

if [[ -d "$SOURCE_DIR/lineage-sdk/.git" ]]; then
  git -C "$SOURCE_DIR/lineage-sdk" checkout HEAD -- \
    sdk/src/java/lineageos/providers/LineageSettings.java
  echo "[artistos-qs-evo] 已恢复 lineage-sdk LineageSettings.java (Lunaris)"
fi

rm -f "$SYSUI_SRC/compose/features/src/com/android/systemui/qs/footer/ui/compose/SystemSettingHelpers.kt"

UDFPS_KT="$SYSUI_ROOT/frameworks/base/packages/SystemUI/src/com/android/systemui/biometrics/UdfpsFpIconDrawable.kt"
if [[ -f "$UDFPS_KT" ]]; then
  mkdir -p "$(dirname "$SYSUI_SRC/src/com/android/systemui/biometrics")"
  cp -a "$UDFPS_KT" "$SYSUI_SRC/src/com/android/systemui/biometrics/UdfpsFpIconDrawable.kt"
  echo "[artistos-qs-evo] -> UdfpsFpIconDrawable.kt (AuroraOS)"
fi

SOURCE_OBSOLETE=(
  "$SYSUI_SRC/src/com/android/systemui/temporarydisplay/helper"
  "$SYSUI_SRC/src/com/android/systemui/quicklook/ui"
  "$SYSUI_SRC/src/com/android/systemui/stylus/ui"
  "$SYSUI_SRC/src/com/android/systemui/smartspace/ui/SmartspaceView.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/InfinityQSModule.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/InfinityQsStyle.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/InfinityBrightnessModule.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/InfinityVolumeModule.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/InfinityConnectivityModule.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/InfinityMediaPanel.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/infinitegrid/AuroraOsQsCompositionLocals.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/infinitegrid/AuroraOsTileColors.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/infinitegrid/AxTileStyle.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/panels/ui/compose/infinitegrid/InfinityQsStyleHelper.kt"
  "$SYSUI_SRC/src/com/android/systemui/qs/tiles/RefreshRateTile.java"
  "$SYSUI_SRC/src/com/android/systemui/qs/tiles/VolumeQSTile.kt"
  "$SYSUI_SRC/src/com/android/systemui/evolution/batterybar"
  "$SYSUI_SRC/src/com/android/systemui/evolution/header"
)
for p in "${SOURCE_OBSOLETE[@]}"; do
  if [[ -e "$p" ]]; then
    rm -rf "$p"
    echo "[artistos-qs-evo] 已清理 source ${p#$SOURCE_DIR/}"
  fi
done

python3 "$SYSUI_ROOT/patches/dependency_internet_providers.py" \
  "$SYSUI_SRC/src/com/android/systemui/Dependency.java" 2>/dev/null || true
python3 "$SYSUI_ROOT/patches/dependency_ax_ambient_state.py" \
  "$SYSUI_SRC/src/com/android/systemui/Dependency.java" 2>/dev/null || true

python3 "$SYSUI_ROOT/patches/udfps_icon_drawable_scale.py" \
  "$SYSUI_SRC/src/com/android/systemui/biometrics/UdfpsIconDrawable.java" 2>/dev/null || true

python3 "$SYSUI_ROOT/patches/evo_metrics_event.py" \
  "$SYSUI_SRC/src" 2>/dev/null || true

SYSUI_RES="$SYSUI_SRC/res"
mkdir -p "$SYSUI_RES/drawable" "$SYSUI_RES/values" "$SYSUI_RES/values-zh-rCN"
for f in ic_wifi_24.xml ic_wifi_off_24.xml ic_signal_cellular_alt_24.xml ic_mobiledata_off_24.xml; do
  if [[ -f "$SYSUI_ROOT/res/drawable/$f" ]]; then
    cp -a "$SYSUI_ROOT/res/drawable/$f" "$SYSUI_RES/drawable/$f"
  fi
done
for f in "$SYSUI_ROOT/frameworks/base/packages/SystemUI/res/values/evolution_"*.xml; do
  [[ -f "$f" ]] || continue
  cp -a "$f" "$SYSUI_RES/values/"
done
if [[ -f "$SYSUI_ROOT/frameworks/base/packages/SystemUI/res/values-zh-rCN/evolution_strings.xml" ]]; then
  cp -a "$SYSUI_ROOT/frameworks/base/packages/SystemUI/res/values-zh-rCN/evolution_strings.xml" \
    "$SYSUI_RES/values-zh-rCN/"
fi
for f in "$SYSUI_ROOT/frameworks/base/packages/SystemUI/res/drawable/ic_qs_"*.xml; do
  [[ -f "$f" ]] || continue
  cp -a "$f" "$SYSUI_RES/drawable/"
done
for layout in qs_volume_dialog.xml; do
  if [[ -f "$EVOX_SRC/frameworks/base/packages/SystemUI/res/layout/$layout" ]]; then
    mkdir -p "$SYSUI_RES/layout"
    cp -a "$EVOX_SRC/frameworks/base/packages/SystemUI/res/layout/$layout" "$SYSUI_RES/layout/"
  fi
done
if [[ -f "$EVOX_SRC/frameworks/base/packages/SystemUI/res/drawable/ic_preferred_network.xml" ]]; then
  cp -a "$EVOX_SRC/frameworks/base/packages/SystemUI/res/drawable/ic_preferred_network.xml" \
    "$SYSUI_RES/drawable/"
fi
if [[ -f "$SYSUI_ROOT/res/values/aurora_strings.xml" ]]; then
  cp -a "$SYSUI_ROOT/res/values/aurora_strings.xml" "$SYSUI_RES/values/"
fi
if [[ -f "$SYSUI_ROOT/res/values-zh-rCN/aurora_strings.xml" ]]; then
  cp -a "$SYSUI_ROOT/res/values-zh-rCN/aurora_strings.xml" "$SYSUI_RES/values-zh-rCN/"
fi

echo "[artistos-qs-evo] Evolution X QS 已应用到 source"

if [[ -x "$ROOT/scripts/aurora-backup.sh" ]]; then
  bash "$ROOT/scripts/aurora-backup.sh" finish "$BACKUP_TASK" "${BACKUP_PATHS[@]}"
fi
