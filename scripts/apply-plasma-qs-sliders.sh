#!/usr/bin/env bash
# EvoX-style Compose QS brightness + volume sliders (surgical; not full Evolution QS dump).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
PLASMAOS="$ROOT/vendor/plasmaos"
SYSUI_SRC="$SOURCE_DIR/frameworks/base/packages/SystemUI"
FB="$SOURCE_DIR/frameworks/base"
SETTINGS="$FB/core/java/android/provider/Settings.java"
PATCH_PY="$PLASMAOS/systemui/patches/patch_qs_compose_evox_sliders.py"

if [[ ! -d "$SYSUI_SRC/src" ]]; then
  echo "[plasma-qs-sliders] 错误: SystemUI 未就绪: $SYSUI_SRC"
  exit 1
fi

if [[ ! -f "$SETTINGS" ]]; then
  echo "[plasma-qs-sliders] 错误: 未找到 $SETTINGS"
  exit 1
fi

python3 - "$SETTINGS" <<'PY'
import sys
from pathlib import Path

settings = Path(sys.argv[1])
text = settings.read_text(encoding="utf-8")

volume_block = """
        // PlasmaOS: EvoX QS compose volume slider settings
        /**
         * Quick Settings volume slider position.
         * 0 = top (default)
         * 1 = bottom
         * @hide
         */
        public static final String QS_VOLUME_SLIDER_POSITION = "qs_volume_slider_position";

        /**
         * Quick Settings volume slider visibility.
         * 0 = never show
         * 1 = show only when QS expanded (default)
         * 2 = show always (QQS and QS)
         * @hide
         */
        public static final String QS_SHOW_VOLUME_SLIDER = "qs_show_volume_slider";

"""

if "QS_SHOW_VOLUME_SLIDER" in text:
    print(f"[plasma-qs-sliders] {settings.name}: volume Secure keys already present")
else:
    anchor = "        public static final String QS_SHOW_BRIGHTNESS_SLIDER = \"qs_show_brightness_slider\";\n"
    if anchor not in text:
        sys.exit("Settings.java: QS_SHOW_BRIGHTNESS_SLIDER anchor missing")
    text = text.replace(anchor, anchor + volume_block, 1)
    settings.write_text(text, encoding="utf-8")
    print(f"[plasma-qs-sliders] injected volume Secure keys into {settings.name}")
PY

python3 "$PATCH_PY" "$SYSUI_SRC"

PERS="$SOURCE_DIR/packages/apps/Settings/Personalizations"
if [[ -d "$PERS/res/xml" ]]; then
  cp -a "$PLASMAOS/personalizations/res/xml/plasma_quicksettings.xml" "$PERS/res/xml/"
  cp -a "$PLASMAOS/personalizations/res/values/plasma_strings.xml" "$PERS/res/values/"
  cp -a "$PLASMAOS/personalizations/res/values/plasma_arrays.xml" "$PERS/res/values/"
  cp -a "$PLASMAOS/personalizations/res/values-zh-rCN/plasma_strings.xml" "$PERS/res/values-zh-rCN/"
  echo "[plasma-qs-sliders] refreshed Personalizations QS prefs"
fi


# EvolutionX vertical MaterialControlPanel (strict Evo look)
# WIRE=1 required after 2026-10-10 fix; set PLASMA_QS_MATERIAL_WIRE=0 to copy sources only.
export PLASMA_QS_MATERIAL_WIRE="${PLASMA_QS_MATERIAL_WIRE:-1}"
python3 "$ROOT/vendor/plasmaos/systemui/patches/patch_qs_material_control_panel.py" "$SOURCE_DIR"

echo "[plasma-qs-sliders] done"
