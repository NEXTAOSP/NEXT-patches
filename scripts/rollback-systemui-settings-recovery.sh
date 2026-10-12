#!/usr/bin/env bash
# Emergency: restore known-good SystemUI (+ optional Settings) after bad hotpush.
# Prefer SystemUI-only. Settings restore only with RESTORE_SETTINGS=1 (signature risk).
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
W="${ROLLBACK_DIR:-$ROOT/.work/hot-rollback}"
SYSUI="$W/SystemUI.apk"
SETTINGS="$W/Settings.apk"
RESTORE_SETTINGS="${RESTORE_SETTINGS:-0}"

[[ -f "$SYSUI" ]] || { echo "missing $SYSUI"; exit 1; }

adb wait-for-device
# KSU path
adb unroot >/dev/null 2>&1 || true
sleep 1
adb shell id | grep -q 'uid=0(root)' || { echo "need uid=0 KSU root"; exit 1; }

mode=$(adb shell getprop ro.bootmode 2>/dev/null | tr -d '\r')
echo "[rollback] bootmode=$mode"

stage_and_cp() {
  local local_apk=$1 remote=$2
  local stage="/data/local/tmp/$(basename "$local_apk")"
  adb push "$local_apk" "$stage"
  adb shell "
    set -e
    chmod 644 '$stage'
    chcon u:object_r:system_file:s0 '$stage' 2>/dev/null || true
    umount '$remote' 2>/dev/null || true
    mount -o rw,remount /system_ext 2>/dev/null || true
    cp -f '$stage' '$remote'
    chmod 644 '$remote'
    chcon u:object_r:system_file:s0 '$remote' 2>/dev/null || true
    rm -rf '$(dirname "$remote")/oat'
    md5sum '$stage' '$remote'
  "
}

if [[ "$mode" == "recovery" ]]; then
  echo "[rollback] in recovery — trying to mount system_ext then copy"
  adb shell 'mount /system_ext 2>/dev/null; mount /data 2>/dev/null; true'
fi

stage_and_cp "$SYSUI" /system_ext/priv-app/SystemUI/SystemUI.apk
if [[ "$RESTORE_SETTINGS" == "1" ]]; then
  [[ -f "$SETTINGS" ]] || { echo "missing $SETTINGS"; exit 1; }
  echo "[rollback] WARNING: restoring Settings (signature risk)"
  stage_and_cp "$SETTINGS" /system_ext/priv-app/Settings/Settings.apk
fi

adb shell 'settings put system qs_widget_panel 0' 2>/dev/null || true
echo "[rollback] rebooting..."
adb reboot
adb wait-for-device
echo "[rollback] waiting boot..."
for i in $(seq 1 60); do
  bc=$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)
  [[ "$bc" == "1" ]] && break
  sleep 2
done
DURATION_SEC="${HOTPUSH_WATCH_SEC:-60}" bash "$ROOT/scripts/watch-systemui-stability.sh" || {
  echo "[rollback] STILL UNSTABLE — reboot bootloader"
  adb reboot bootloader || true
  exit 2
}
echo "[rollback] PASS"
