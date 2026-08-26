#!/usr/bin/env bash
# Lunaris-style idle manager (standby bucket / kill on screen off).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
VENDOR_IDLE="$ROOT/vendor/plasmaos/systemui/plasma-idle"
SYSUI="$SOURCE_DIR/frameworks/base/packages/SystemUI"
MARKER="// PlasmaOS: plasma idle manager"

if [[ ! -d "$SOURCE_DIR/build" ]]; then
  echo "[plasma-idle] source missing"
  exit 1
fi

DST_PKG="$SYSUI/src/com/android/systemui/plasma"
mkdir -p "$DST_PKG"
cp -a "$VENDOR_IDLE/PlasmaIdleManager.java" "$DST_PKG/"
cp -a "$VENDOR_IDLE/PlasmaIdleConstants.java" "$DST_PKG/"
echo "[plasma-idle] -> $DST_PKG"

SETTINGS="$SOURCE_DIR/frameworks/base/core/java/android/provider/Settings.java"
if [[ -f "$SETTINGS" ]]; then
  python3 "$VENDOR_IDLE/patches/patch_settings_idle_manager_keys.py" "$SETTINGS"
fi

CS="$SYSUI/src/com/android/systemui/statusbar/phone/CentralSurfacesImpl.java"
if [[ -f "$CS" ]]; then
  python3 "$VENDOR_IDLE/patches/patch_central_surfaces_plasma_idle.py" "$CS"
fi

echo "[plasma-idle] done ($MARKER)"
