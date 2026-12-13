#!/usr/bin/env bash
# Populate vendor/auroraos/bootanimation/prebuilts.
# Default (index 0) prefers AuroraAOSP-bootanim phone-z60u when present.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
DEST="$ROOT/vendor/auroraos/bootanimation/prebuilts"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
PHONE_ZIP="$ROOT/AuroraAOSP-bootanim/phone-z60u-aurora/bootanimation.zip"
LEGACY_ZIP="$ROOT/AuroraAOSP-bootanim/phone-z60u/bootanimation.zip"
NAMED_ZIP="$DEST/bootanimation_aurora_z60u.zip"

mkdir -p "$DEST"

DEFAULT_ZIP=""
if [[ -f "$PHONE_ZIP" ]]; then
  cp -a "$PHONE_ZIP" "$DEST/bootanimation.zip"
  cp -a "$PHONE_ZIP" "$NAMED_ZIP"
  DEFAULT_ZIP="$DEST/bootanimation.zip"
  echo "[fetch-bootanimations] default <- AuroraAOSP-bootanim/phone-z60u-aurora ($(du -h "$DEFAULT_ZIP" | awk '{print $1}'))"
elif [[ -f "$LEGACY_ZIP" ]]; then
  cp -a "$LEGACY_ZIP" "$DEST/bootanimation.zip"
  cp -a "$LEGACY_ZIP" "$NAMED_ZIP"
  DEFAULT_ZIP="$DEST/bootanimation.zip"
  echo "[fetch-bootanimations] default <- legacy phone-z60u ($(du -h "$DEFAULT_ZIP" | awk '{print $1}'))"
elif [[ -f "$NAMED_ZIP" ]]; then
  cp -a "$NAMED_ZIP" "$DEST/bootanimation.zip"
  DEFAULT_ZIP="$DEST/bootanimation.zip"
  echo "[fetch-bootanimations] default <- prebuilts/bootanimation_aurora_z60u.zip"
elif [[ -f "$DEST/bootanimation.zip" ]]; then
  DEFAULT_ZIP="$DEST/bootanimation.zip"
  echo "[fetch-bootanimations] keeping existing $DEST/bootanimation.zip"
elif [[ -f "$SOURCE_DIR/vendor/extras/themes/bootanimation/bootanimation_1080.zip" ]]; then
  DEFAULT_ZIP="$SOURCE_DIR/vendor/extras/themes/bootanimation/bootanimation_1080.zip"
  cp -a "$DEFAULT_ZIP" "$DEST/bootanimation.zip"
  DEFAULT_ZIP="$DEST/bootanimation.zip"
  echo "[fetch-bootanimations] default <- Lunaris extras"
else
  echo "[fetch-bootanimations] 跳过: 无默认开机动画（放入 $PHONE_ZIP 或 $DEST/bootanimation.zip）"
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
  # Never overwrite bootanimation.zip again; only seed missing style packs.
  if [[ "$name" == "bootanimation.zip" ]]; then
    continue
  fi
  if [[ ! -f "$DEST/$name" ]]; then
    cp -a "$DEFAULT_ZIP" "$DEST/$name"
    echo "[fetch-bootanimations] placeholder -> $DEST/$name"
  fi
done

echo "[fetch-bootanimations] 完成。默认动画: $DEST/bootanimation.zip"
