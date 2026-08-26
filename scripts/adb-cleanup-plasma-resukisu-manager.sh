#!/usr/bin/env bash
# Remove legacy Plasma built-in Manager (com.android.settings.manager / Plasma signature).
# Official Manager is com.resukisu.resukisu — different package + ReSukiSU release signature.
# Run after upgrading from ROMs that preinstalled the renamed Manager.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

if ! command -v adb >/dev/null 2>&1; then
  echo "[cleanup-manager] need adb" >&2
  exit 1
fi

if ! adb get-state 2>/dev/null | grep -q device; then
  echo "[cleanup-manager] no adb device" >&2
  exit 1
fi

LEGACY_PKG="com.android.settings.manager"
OFFICIAL_PKG="com.resukisu.resukisu"

echo "[cleanup-manager] legacy path:"
adb shell pm path "$LEGACY_PKG" 2>/dev/null || echo "  (not installed for any user)"

for u in 0 10; do
  adb shell pm uninstall --user "$u" "$LEGACY_PKG" 2>/dev/null || true
  adb shell pm hide --user "$u" "$LEGACY_PKG" 2>/dev/null || true
done
adb shell pm disable-user --user 0 "$LEGACY_PKG" 2>/dev/null || true

echo "[cleanup-manager] after cleanup:"
adb shell pm path "$LEGACY_PKG" 2>/dev/null || echo "  legacy: no user install"
adb shell pm path "$OFFICIAL_PKG" 2>/dev/null || echo "  official: not installed (install from GitHub releases)"

if adb shell "test -f /system_ext/app/ReSukiSU/ReSukiSU.apk" 2>/dev/null; then
  echo "[cleanup-manager] NOTE: stale APK still on system_ext (dirty flash)."
  echo "  Flash new system_ext / full ROM without ReSukiSU, or:"
  echo "  adb root && adb remount && adb shell rm -rf /system_ext/app/ReSukiSU"
fi

echo "[cleanup-manager] done"
