#!/usr/bin/env bash
# Voltage-native InfinityX QS panel style (Compose hooks). Does NOT overlay the dump.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=load-plasma-patch-toggles.sh
source "$ROOT/scripts/load-plasma-patch-toggles.sh"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
AURORAOS="$ROOT/vendor/auroraos"
STYLE="$AURORAOS/systemui/qs-style"
FB="$SOURCE_DIR/frameworks/base"
SYSUI="$FB/packages/SystemUI/src/com/android/systemui"

if [[ ! -d "$FB" ]]; then
  echo "[qs-style] 错误: 源码未就绪: $SOURCE_DIR"
  exit 1
fi

# Settings.System constants so Java can use QS_PANEL_STYLE etc. Kotlin hooks use string keys.
if [[ -f "$FB/core/java/android/provider/Settings.java" ]]; then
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
    print("[qs-style] refreshed Settings.java constants")
    sys.exit(0)
if "QS_PANEL_STYLE" in text and "QS_TILES_COLUMNS" in text:
    print("[qs-style] Settings.java already has QS style constants, skip insert")
    sys.exit(0)
anchor = "        /**\n         * Checks if the specified app can modify system settings."
idx = text.find(anchor)
if idx == -1:
    print("[qs-style] WARN: Settings.java anchor not found; Kotlin uses string keys")
    sys.exit(0)
text = text[:idx] + snippet + text[idx:]
settings.write_text(text, encoding="utf-8")
print("[qs-style] patched Settings.java")
PY
fi

GRID="$SYSUI/qs/panels/ui/compose/infinitegrid"
REPO="$SYSUI/qs/panels/data/repository"
mkdir -p "$GRID" "$REPO"

# Destination must be PlasmaQsStyle.kt (Compose imports rememberPlasmaQsFramework from it).
# Writing AuroraQsStyle.kt alone left a stale PlasmaQsStyle.kt reading plasma_qs_framework.
cp -a "$STYLE/AuroraQsStyle.kt" "$GRID/PlasmaQsStyle.kt"
rm -f "$GRID/AuroraQsStyle.kt"
echo "[qs-style] -> $GRID/PlasmaQsStyle.kt"
cp -a "$STYLE/QSTileIconShapes.kt" "$GRID/QSTileIconShapes.kt"
echo "[qs-style] -> $GRID/QSTileIconShapes.kt"
cp -a "$STYLE/QSColumnsRepository.kt" "$REPO/QSColumnsRepository.kt"
echo "[qs-style] -> $REPO/QSColumnsRepository.kt"
cp -a "$STYLE/QuickQuickSettingsRowRepository.kt" "$REPO/QuickQuickSettingsRowRepository.kt"
echo "[qs-style] -> $REPO/QuickQuickSettingsRowRepository.kt"
cp -a "$STYLE/LargeTileSpanRepository.kt" "$REPO/LargeTileSpanRepository.kt"
echo "[qs-style] -> $REPO/LargeTileSpanRepository.kt"
if [[ -f "$STYLE/TileHaptic.kt" ]]; then
  cp -a "$STYLE/TileHaptic.kt" "$GRID/TileHaptic.kt"
  echo "[qs-style] -> $GRID/TileHaptic.kt"
fi

# InfinityX module row (media / brightness / volume / connectivity) — selective copy,
# not the full QS_INFINITY dump. Kept under AURORA_QS_STYLE so clean apply-all works.
VENDOR_SYSUI="$AURORAOS/systemui/frameworks/base/packages/SystemUI"
COMPOSE_DST="$SYSUI/qs/panels/ui/compose"
COMPOSE_SRC="$VENDOR_SYSUI/src/com/android/systemui/qs/panels/ui/compose"
mkdir -p "$COMPOSE_DST" "$COMPOSE_DST/infinitegrid" \
  "$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/util"
for f in \
  InfinityQsStyle.kt \
  InfinityQSModule.kt \
  InfinityBrightnessModule.kt \
  InfinityVolumeModule.kt \
  InfinityConnectivityModule.kt \
  InfinityMediaPanel.kt \
  MaterialControlPanel.kt \
  MaterialVerticalVolumeSlider.kt \
  MaterialVerticalBrightnessSlider.kt
do
  if [[ -f "$COMPOSE_SRC/$f" ]]; then
    cp -a "$COMPOSE_SRC/$f" "$COMPOSE_DST/$f"
    echo "[qs-style] -> qs/panels/ui/compose/$f"
  fi
done
# EvolutionX BrightnessSlider + QS volume/ringer extras
BRIGHT_SRC="$VENDOR_SYSUI/src/com/android/systemui/brightness/ui/compose"
BRIGHT_DST="$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/brightness/ui/compose"
mkdir -p "$BRIGHT_DST"
for f in BrightnessSlider.kt EvoQsVolumeSlider.kt; do
  if [[ -f "$BRIGHT_SRC/$f" ]]; then
    cp -a "$BRIGHT_SRC/$f" "$BRIGHT_DST/$f"
    echo "[qs-style] -> brightness/ui/compose/$f"
  fi
done
if [[ -f "$COMPOSE_SRC/infinitegrid/CustomColorScheme.kt" ]]; then
  cp -a "$COMPOSE_SRC/infinitegrid/CustomColorScheme.kt" "$GRID/CustomColorScheme.kt"
  echo "[qs-style] -> CustomColorScheme.kt"
fi
if [[ -f "$COMPOSE_SRC/infinitegrid/TileToggleAnimation.kt" ]]; then
  cp -a "$COMPOSE_SRC/infinitegrid/TileToggleAnimation.kt" "$GRID/TileToggleAnimation.kt"
  echo "[qs-style] -> TileToggleAnimation.kt"
fi
MEDIA_HELPER_SRC="$VENDOR_SYSUI/src/com/android/systemui/statusbar/util/MediaSessionTrackHelper.kt"
MEDIA_HELPER_DST="$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/util/MediaSessionTrackHelper.kt"
if [[ -f "$MEDIA_HELPER_SRC" ]]; then
  cp -a "$MEDIA_HELPER_SRC" "$MEDIA_HELPER_DST"
  echo "[qs-style] -> statusbar/util/MediaSessionTrackHelper.kt"
fi

# Voltage 17: leftover Infinity dump files in src/ collide with pods and fail kotlinc.
python3 "$STYLE/patches/cleanup_infinity_systemui_dump.py" \
  "$SOURCE_DIR/frameworks/base/packages/SystemUI"

# Infinity connectivity icons + Ax/Infinity media helpers (must survive cleanup)
SYSUI_RES="$SOURCE_DIR/frameworks/base/packages/SystemUI/res"
for f in ic_wifi_24.xml ic_wifi_off_24.xml ic_mobiledata_off_24.xml ic_signal_cellular_alt_24.xml; do
  if [[ -f "$AURORAOS/systemui/res/drawable/$f" ]]; then
    cp -a "$AURORAOS/systemui/res/drawable/$f" "$SYSUI_RES/drawable/$f"
  fi
done
WAVEFORM_SRC="$VENDOR_SYSUI/src/com/android/systemui/media/controls/ui/view/WaveformSeekBar.kt"
WAVEFORM_DST="$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/media/controls/ui/view/WaveformSeekBar.kt"
if [[ -f "$WAVEFORM_SRC" ]]; then
  mkdir -p "$(dirname "$WAVEFORM_DST")"
  cp -a "$WAVEFORM_SRC" "$WAVEFORM_DST"
  echo "[qs-style] -> media/.../WaveformSeekBar.kt"
fi
QSCOMPOSE_FLAG_SRC="$VENDOR_SYSUI/src/com/android/systemui/qs/flags/QSComposeFragment.kt"
QSCOMPOSE_FLAG_DST="$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/qs/flags/QSComposeFragment.kt"
if [[ -f "$QSCOMPOSE_FLAG_SRC" ]]; then
  mkdir -p "$(dirname "$QSCOMPOSE_FLAG_DST")"
  cp -a "$QSCOMPOSE_FLAG_SRC" "$QSCOMPOSE_FLAG_DST"
  echo "[qs-style] -> qs/flags/QSComposeFragment.kt"
fi
AX_AMBIENT_SRC="$VENDOR_SYSUI/src/com/android/systemui/statusbar/notification/stack/AxAmbientStateEx.kt"
AX_AMBIENT_DST="$SOURCE_DIR/frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/notification/stack/AxAmbientStateEx.kt"
if [[ -f "$AX_AMBIENT_SRC" ]]; then
  mkdir -p "$(dirname "$AX_AMBIENT_DST")"
  cp -a "$AX_AMBIENT_SRC" "$AX_AMBIENT_DST"
  echo "[qs-style] -> notification/stack/AxAmbientStateEx.kt"
fi

python3 "$STYLE/patches/patch_aurora_qs_style.py" "$FB"
python3 "$STYLE/patches/patch_qs_evo_prefs_consumers.py" "$FB"
python3 "$STYLE/patches/patch_infinity_qs_modules.py" "$FB"
python3 "$STYLE/patches/patch_infinity_tile_colors.py" "$FB"
python3 "$STYLE/patches/patch_bluetooth_tile_dialog.py" "$FB"
python3 "$STYLE/patches/patch_qs_quick_pulldown.py" \
  "$SYSUI/shade/QuickSettingsControllerImpl.java"
if patch_enabled PLASMA_QS_EVO_DUAL; then
  python3 "$STYLE/patches/patch_qs_dual_shade_evo.py" "$SOURCE_DIR"
else
  echo "[patch-toggles] OFF PLASMA_QS_EVO_DUAL (skip EvolutionX dual shade xor)"
fi
python3 "$AURORAOS/systemui/patches/dependency_internet_providers.py" \
  "$SYSUI/Dependency.java"
# Ensure InfinityModule ElementKey exists (idempotent)
python3 "$AURORAOS/systemui/patches/quicksettings_elements.py" \
  "$SYSUI/qs/shared/ui/QuickSettings.kt" 2>/dev/null || true
echo "[qs-style] Voltage QS panel style hooks applied"
