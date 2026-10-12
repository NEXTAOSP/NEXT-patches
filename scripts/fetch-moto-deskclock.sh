#!/usr/bin/env bash
# Fetch and patch Motorola DeskClock for AuroraOS (AOSP string aliases + no original-package).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$ROOT/devices/nubia/cerro/prebuilts/apps/MotoDeskClock/MotoDeskClock.apk"
ZIP_URL="https://github.com/KarlRaphel/MotoAddons-Magisk/releases/download/1.1/MotoAddons-Magisk-1.1-Full.zip"
ZIP_ENTRY="system/priv-app/com.android.deskclock/com.android.deskclock.apk"
WORKDIR="$(mktemp -d)"
trap 'rm -rf "$WORKDIR"' EXIT

APKTOOL="${APKTOOL:-apktool}"
if ! command -v "$APKTOOL" >/dev/null 2>&1; then
  echo "[moto-deskclock] apktool not found; install apktool or set APKTOOL" >&2
  exit 1
fi

ANDROID_JAR="${ANDROID_JAR:-$ROOT/source/prebuilts/sdk/current/public/android.jar}"
APKSIGNER="${APKSIGNER:-$ROOT/source/out/host/linux-x86/bin/apksigner}"
KEYS="${KEYS:-$ROOT/source/build/target/product/security}"

echo "[moto-deskclock] downloading $ZIP_URL"
curl -fsSL -o "$WORKDIR/motoaddons.zip" "$ZIP_URL"
unzip -p "$WORKDIR/motoaddons.zip" "$ZIP_ENTRY" > "$WORKDIR/original.apk"

if [[ -f "$ANDROID_JAR" ]]; then
  "$APKTOOL" if "$ANDROID_JAR" >/dev/null 2>&1 || true
fi

"$APKTOOL" d -f -o "$WORKDIR/decoded" "$WORKDIR/original.apk"

python3 - "$WORKDIR/decoded" <<'PY'
import sys
from pathlib import Path

decoded = Path(sys.argv[1])
manifest = decoded / "AndroidManifest.xml"
text = manifest.read_text(encoding="utf-8")
for pkg in ("com.android.alarmclock", "com.android.deskclock"):
    text = text.replace(f'    <original-package android:name="{pkg}"/>\n', "")
manifest.write_text(text, encoding="utf-8")

strings = decoded / "res/values/strings.xml"
st = strings.read_text(encoding="utf-8")
if 'name="world_tomorrow"' not in st:
    st = st.replace(
        '<string name="world_time_tomorrow">Tomorrow</string>',
        '<string name="world_time_tomorrow">Tomorrow</string>\n'
        '    <string name="world_tomorrow">Tomorrow</string>',
    )
    st = st.replace(
        '<string name="world_time_yesterday">Yesterday</string>',
        '<string name="world_time_yesterday">Yesterday</string>\n'
        '    <string name="world_yesterday">Yesterday</string>',
    )
    strings.write_text(st, encoding="utf-8")
PY

"$APKTOOL" b --use-aapt1 -o "$WORKDIR/unsigned.apk" "$WORKDIR/decoded"
tmpdir="$(mktemp -d)"
unzip -q "$WORKDIR/unsigned.apk" -d "$tmpdir"
unzip -p "$WORKDIR/original.apk" classes.dex > "$tmpdir/classes.dex"
( cd "$tmpdir" && zip -q -r "$WORKDIR/unsigned-fixed.apk" . )

mkdir -p "$(dirname "$DEST")"
if [[ -x "$APKSIGNER" && -f "$KEYS/platform.pk8" ]]; then
  "$APKSIGNER" sign \
    --key "$KEYS/platform.pk8" --cert "$KEYS/platform.x509.pem" \
    --out "$DEST" "$WORKDIR/unsigned-fixed.apk"
else
  cp -a "$WORKDIR/unsigned-fixed.apk" "$DEST"
  echo "[moto-deskclock] WARN: apksigner/platform key missing; output is unsigned" >&2
fi

echo "[moto-deskclock] -> $DEST"
