#!/usr/bin/env bash
# Install Motorola PRC DeskClock (PrcAlarm) into cerro prebuilts (keep OEM signature).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SRC="${1:-$ROOT/PrcAlarm(1).apk}"
DEST="$ROOT/devices/nubia/cerro/prebuilts/apps/MotoDeskClock/MotoDeskClock.apk"

if [[ ! -f "$SRC" ]]; then
  echo "[prc-deskclock] missing source APK: $SRC" >&2
  exit 1
fi

mkdir -p "$(dirname "$DEST")"
cp -a "$SRC" "$DEST"
echo "[prc-deskclock] -> $DEST ($(basename "$SRC"), presigned)"
