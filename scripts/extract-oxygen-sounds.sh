#!/usr/bin/env bash
# Fetch OxygenOS ringtones/notifications/alarms for flat merge into system sound lists.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DST="$ROOT/vendor/auroraos/prebuilt/sounds/oxygen"
TMP="$ROOT/tmp/oos-pack"
REPO="${OXYGEN_SOUNDS_REPO:-https://github.com/tiago-eusebio-dev/OxygenOS-Sound-Pack.git}"

mkdir -p "$DST"
count_ogg() { find "$1" -name '*.ogg' 2>/dev/null | wc -l; }

if [[ "$(count_ogg "$DST")" -ge 10 ]]; then
  echo "[extract-oxygen] 已存在 $(count_ogg "$DST") 个 ogg: $DST"
  exit 0
fi

rm -rf "$TMP"
echo "[extract-oxygen] 克隆 $REPO ..."
git clone --depth 1 "$REPO" "$TMP"

SRC="$TMP/system/media/audio"
if [[ ! -d "$SRC/ringtones" ]]; then
  echo "[extract-oxygen] 错误: 仓库结构异常，未找到 system/media/audio" >&2
  exit 1
fi

rm -rf "$DST"
mkdir -p "$DST/ringtones" "$DST/notifications" "$DST/alarms" "$DST/ui"
for sub in ringtones notifications alarms ui; do
  if [[ -d "$SRC/$sub" ]]; then
    cp -a "$SRC/$sub/." "$DST/$sub/"
  fi
done

echo "[extract-oxygen] -> $DST ($(count_ogg "$DST") ogg)"
rm -rf "$TMP"
