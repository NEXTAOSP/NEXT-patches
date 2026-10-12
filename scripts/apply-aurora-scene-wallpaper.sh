#!/usr/bin/env bash
# Copy / generate mountain scene assets into WallpaperEffects; optional strip when OFF.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
# shellcheck source=load-aurora-patch-toggles.sh
source "$ROOT/scripts/load-aurora-patch-toggles.sh"

WE_VENDOR="$ROOT/vendor/auroraos/alphadroid/WallpaperEffects"
WE_SRC="$SOURCE_DIR/packages/apps/WallpaperEffects"
TP_SRC="$SOURCE_DIR/packages/apps/AlphaThemePicker"
PACK="$ROOT/vendor/auroraos/wallpapers/scene-mountain"

python3 "$ROOT/scripts/generate-scene-mountain-assets.py"

mkdir -p "$WE_VENDOR/assets/scene/mountain"
rsync -a "$PACK/" "$WE_VENDOR/assets/scene/mountain/"

if [[ ! -d "$WE_SRC" ]]; then
  echo "[scene-wallpaper] source WallpaperEffects 尚未 rsync（先 apply-aurora-alphadroid.sh）"
  exit 0
fi

if patch_enabled AURORA_SCENE_WALLPAPER; then
  mkdir -p "$WE_SRC/assets/scene/mountain"
  rsync -a "$PACK/" "$WE_SRC/assets/scene/mountain/"
  echo "[scene-wallpaper] ON -> $WE_SRC/assets/scene/mountain"
else
  echo "[scene-wallpaper] OFF -> strip Scene from source tree"
  python3 - "$WE_SRC" "$TP_SRC" <<'PY'
from pathlib import Path
import re, sys
we, tp = Path(sys.argv[1]), Path(sys.argv[2])
man = we / "AndroidManifest.xml"
if man.exists():
    text = man.read_text(encoding="utf-8")
    text2 = re.sub(
        r"\s*<service\s+android:name=\"\.service\.SceneWeatherService\"[\s\S]*?</service>",
        "",
        text,
        count=1,
    )
    man.write_text(text2, encoding="utf-8")
svc = we / "src/com/android/axion/wallpapereffects/service/SceneWeatherService.kt"
if svc.exists():
    svc.unlink()
scene_dir = we / "src/com/android/axion/wallpapereffects/scene"
if scene_dir.exists():
    import shutil
    shutil.rmtree(scene_dir)
screen = tp / "src/com/android/alpha/themepicker/ui/effects/WallpaperEffectsScreen.kt"
if screen.exists():
    s = screen.read_text(encoding="utf-8")
    s = s.replace("    SCENE,\n", "")
    s = s.replace("        WallpaperEffect.SCENE -> \"SceneWeatherService\"\n", "")
    s = re.sub(r"\s*EffectTab\.SCENE to[\s\S]*?\),\n", "\n", s, count=1)
    screen.write_text(s, encoding="utf-8")
print("[scene-wallpaper] stripped SceneWeatherService")
PY
fi
