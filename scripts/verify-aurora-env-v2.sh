#!/usr/bin/env bash
# AuroraAOSP Environment Hardening v2 — Pre-flight Artifact Gate & Post-Flash Device Verification
set -euo pipefail

MODE="${1:-device}"
SOURCE_DIR="${SOURCE_DIR:-/data/AuroraAOSP/source}"
DEVICE="${DEVICE:-cerro}"

if [[ "$MODE" == "out" ]]; then
  echo "=== [1/2] Host Build Artifact Static Gate ($SOURCE_DIR / $DEVICE) ==="
  python3 "$(dirname "$0")/apply-aurora-env-hardening.py" verify-out --source "$SOURCE_DIR" --device "$DEVICE"
  exit $?
fi

echo "=== [Device Dry-Run / Live Verification] ==="
echo "--- 1. Build identity & security props ---"
adb shell getprop | grep -iE "ro\.build\.(type|tags|user|host|flavor)|ro\.debuggable|ro\.secure|ro\.adb\.secure|ro\.boot\.(verifiedbootstate|vbmeta\.device_state|flash\.locked)" | sort

echo "--- 2. adb_root & CatShare zero-residue check ---"
adb shell 'service list | grep -i adbroot || echo "OK: no adbroot service"'
adb shell 'ls -ld /data/adbroot /system/bin/adb_root /system_ext/bin/adb_root 2>&1 || true'
adb shell 'pm list packages | grep -i catshare || echo "OK: no CatShare package"'

echo "--- 3. SELinux contexts scan (adbroot / evolution.updater / build_prop leaks) ---"
adb shell 'grep -rn -iE "adb_?root|adbd_?root|evolution\.updater" /system/etc/selinux/ /system_ext/etc/selinux/ /product/etc/selinux/ /vendor/etc/selinux/ 2>/dev/null | head -n 40 || echo "OK: clean"'
adb shell 'grep -rnE "^(ro\.aurora\.|ro\.uwu\.|ro\.modversion)" /system/etc/selinux/ /system_ext/etc/selinux/ /product/etc/selinux/ 2>/dev/null | head -n 30 || true'

echo "--- 4. Current AuroraEnvHideConfig ---"
adb shell 'settings get secure aurora_env_hide_config'
