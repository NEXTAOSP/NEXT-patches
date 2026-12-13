#!/usr/bin/env bash
# Copies the Apache-2.0 depth-wallpaper models (Penguin) into uwuSettingsExt assets.
# Repeated runs are no-ops; a missing model fails loudly instead of building a broken APK.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="$ROOT/source"

while [ $# -gt 0 ]; do
  case "$1" in
    --source-dir) SOURCE_DIR="$2"; shift 2 ;;
    *) echo "unknown argument: $1" >&2; exit 2 ;;
  esac
done

SRC="$ROOT/reference/upstreams/penguin/settings/assets"
DST="$SOURCE_DIR/packages/apps/uwuSettingsExt/assets"

MODELS=(
  depth_model.tflite
  foreground_estimator_5680_512_512.tflite
  deep_matting.tflite
  mobile_bg_removal_mosaic_dm1_w_metadata.f16.tflite
)

[ -d "$SRC" ] || { echo "missing model source: $SRC" >&2; exit 1; }
mkdir -p "$DST"

for model in "${MODELS[@]}"; do
  if [ ! -f "$SRC/$model" ]; then
    echo "missing model: $SRC/$model" >&2
    exit 1
  fi
  if [ -f "$DST/$model" ] && cmp -s "$SRC/$model" "$DST/$model"; then
    echo "unchanged $model"
    continue
  fi
  cp "$SRC/$model" "$DST/$model"
  echo "copied $model"
done

echo "assets ready: $DST"
