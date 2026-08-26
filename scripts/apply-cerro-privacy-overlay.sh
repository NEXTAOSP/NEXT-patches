#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
SRC="$ROOT/devices/nubia/cerro/overlay/SystemUIResCerro"
DST="$SOURCE_DIR/device/nubia/cerro/overlay/SystemUIResCerro"

if [[ ! -d "$SRC" ]]; then
  echo "[cerro-privacy] 跳过: 无 $SRC（可关 CERRO_PRIVACY_OVERLAY=0）"
  exit 0
fi

mkdir -p "$DST"
cp -a "$SRC/." "$DST/"
echo "[cerro-privacy] -> $DST (ongoing_appops_dot_min_padding=8dp)"
