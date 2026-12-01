#!/usr/bin/env bash
# Download Android NDK r29 into .work for Skyward cargo-ndk builds.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=/dev/null
source "$ROOT/scripts/proxy-env.sh" 2>/dev/null || true

DEST="${ANDROID_NDK_HOME:-$ROOT/.work/android-ndk-r29}"
# Official NDK r29 Linux package (SHA1 87e2bb7e9be5d6a1c6cdf5ec40dd4e0c6d07c30b)
URL="${NDK_URL:-https://dl.google.com/android/repository/android-ndk-r29-linux.zip}"

if [[ -f "$DEST/source.properties" ]] || [[ -f "$DEST/ndk-build" ]]; then
  echo "[fetch-ndk-r29] already present: $DEST"
  echo "$DEST"
  exit 0
fi

mkdir -p "$ROOT/.work"
zip="$ROOT/.work/android-ndk-r29-linux.zip"
if [[ ! -f "$zip" ]]; then
  echo "[fetch-ndk-r29] downloading $URL"
  curl -L --fail --retry 3 -o "$zip.partial" "$URL"
  mv "$zip.partial" "$zip"
fi

extract="$ROOT/.work/android-ndk-r29-extract"
rm -rf "$extract"
mkdir -p "$extract"
echo "[fetch-ndk-r29] unzipping (large)"
unzip -q "$zip" -d "$extract"
inner="$(find "$extract" -maxdepth 1 -type d -name 'android-ndk-r29*' | head -1)"
if [[ -z "$inner" || ! -f "$inner/source.properties" ]]; then
  echo "[fetch-ndk-r29] zip 内找不到可用的 android-ndk-r29*" >&2
  exit 1
fi
rm -rf "$DEST"
mkdir -p "$(dirname "$DEST")"
# Rename into place (do not mv into an existing DEST directory).
mv "$inner" "$DEST"
rm -rf "$extract"
if [[ ! -f "$DEST/source.properties" ]]; then
  echo "[fetch-ndk-r29] 展开后缺少 $DEST/source.properties" >&2
  exit 1
fi

echo "[fetch-ndk-r29] OK $DEST"
echo "$DEST"
