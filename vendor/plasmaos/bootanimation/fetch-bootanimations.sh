#!/usr/bin/env bash
# Populate vendor/plasmaos/bootanimation/prebuilts from existing packs (and optional Evox placeholders).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
DEST="$ROOT/vendor/plasmaos/bootanimation/prebuilts"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"

mkdir -p "$DEST"

# Prefer already-populated Plasma prebuilts; then Lunaris extras.
if [[ -f "$DEST/bootanimation.zip" ]]; then
  DEFAULT_ZIP="$DEST/bootanimation.zip"
elif [[ -f "$SOURCE_DIR/vendor/extras/themes/bootanimation/bootanimation_1080.zip" ]]; then
  DEFAULT_ZIP="$SOURCE_DIR/vendor/extras/themes/bootanimation/bootanimation_1080.zip"
else
  echo "[fetch-bootanimations] 跳过: 无默认开机动画（Voltage 可预先放入 $DEST/bootanimation.zip）"
  exit 0
fi

# Evolution-X compatible filenames (index order must match BootAnimationUtils / BootAnimation.cpp)
NAMES=(
  bootanimation.zip
  bootanimation_evo_reveal.zip
  bootanimation_aokp.zip
  bootanimation_cm.zip
  bootanimation_ctos.zip
  bootanimation_cyberpunk.zip
  bootanimation_du.zip
  bootanimation_google.zip
  bootanimation_google_monet.zip
  bootanimation_pac.zip
  bootanimation_rr.zip
  bootanimation_slim.zip
  bootanimation_valorant.zip
)

for name in "${NAMES[@]}"; do
  if [[ ! -f "$DEST/$name" ]]; then
    cp -a "$DEFAULT_ZIP" "$DEST/$name"
    echo "[fetch-bootanimations] placeholder -> $DEST/$name"
  fi
done

echo "[fetch-bootanimations] 完成。替换 $DEST/*.zip 为真实 Evox/自定义动画后重编即可。"
