#!/usr/bin/env bash
# Apply Lineage nubia-camera-patches to NubiaCamera.apk (SettingHighFps + gallery).
# Uses source/prebuilts/extract-tools apktool.jar. Decode --no-res (smali only).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APK="${1:-}"
PATCH_DIR="${2:-$ROOT/vendor/auroraos/device/cerro-opt/patches/nubia-camera-apk}"
APKTOOL="${APKTOOL_JAR:-$ROOT/source/prebuilts/extract-tools/common/apktool/apktool.jar}"
WORK="${NUBIA_CAMERA_APKTOOL_WORK:-$HOME/nebula-a16-work/apktool-nubia}"

if [[ -z "$APK" || ! -f "$APK" ]]; then
  echo "[nubia-apk] usage: $0 <NubiaCamera.apk> [patches-dir]" >&2
  exit 1
fi
if [[ ! -f "$APKTOOL" ]]; then
  echo "[nubia-apk] WARN: no apktool.jar at $APKTOOL — skip smali patches" >&2
  exit 0
fi
if ! command -v java >/dev/null; then
  echo "[nubia-apk] WARN: java missing — skip smali patches" >&2
  exit 0
fi

mkdir -p "$WORK"
DECODE="$WORK/decode"
rm -rf "$DECODE"
echo "[nubia-apk] apktool d --no-res $APK"
# --no-res: patches are smali-only; keep assets/unknown from the APK
java -Xmx8g -jar "$APKTOOL" d -f --no-res -o "$DECODE" "$APK"

applied=0
failed=0
shopt -s nullglob
for p in "$PATCH_DIR"/*.patch; do
  echo "[nubia-apk] git apply $(basename "$p")"
  if ( cd "$DECODE" && git apply --verbose --reject "$p" ); then
    applied=$((applied + 1))
  else
    echo "[nubia-apk] WARN: patch failed $(basename "$p")" >&2
    failed=$((failed + 1))
  fi
done

if [[ "$applied" -eq 0 ]]; then
  echo "[nubia-apk] no patches applied — leave APK unchanged" >&2
  exit 0
fi

OUT="$WORK/NubiaCamera-patched.apk"
echo "[nubia-apk] apktool b → $OUT"
java -Xmx8g -jar "$APKTOOL" b "$DECODE" -o "$OUT"
# Preserve original size class; apktool may drop alignment — zipalign if present
if command -v zipalign >/dev/null; then
  zipalign -f -p 4 "$OUT" "$OUT.aligned"
  mv "$OUT.aligned" "$OUT"
fi
cp -a "$OUT" "$APK"
echo "[nubia-apk] wrote $APK (applied=$applied failed=$failed)"
if [[ "$failed" -gt 0 ]]; then
  exit 0
fi
