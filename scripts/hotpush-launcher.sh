#!/usr/bin/env bash
# Push Lunaris/Plasma Launcher3QuickStep to device (adb root).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SERIAL="${ANDROID_SERIAL:-}"
WAIT_SEC="${HOTPUSH_WAIT_SEC:-60}"
STAGE="/data/local/tmp/Launcher3QuickStep.apk"
REMOTE="/system_ext/priv-app/Launcher3QuickStep/Launcher3QuickStep.apk"

while [[ $# -gt 0 ]]; do
  case "$1" in
    -*) echo "[hotpush-launcher] unknown option: $1" >&2; exit 1 ;;
    *) SERIAL="$1"; shift ;;
  esac
done

APK="$ROOT/source/out/target/product/cerro/system_ext/priv-app/Launcher3QuickStep/Launcher3QuickStep.apk"
ADB=(adb)
if [[ -n "$SERIAL" ]]; then
  ADB+=( -s "$SERIAL" )
fi

if [[ ! -f "$APK" ]]; then
  echo "[hotpush-launcher] missing $APK" >&2
  exit 1
fi

echo "[hotpush-launcher] waiting for device (max ${WAIT_SEC}s)..."
if ! timeout "$WAIT_SEC" "${ADB[@]}" wait-for-device 2>/dev/null; then
  echo "[hotpush-launcher] no device" >&2
  exit 1
fi

# cerro + KSU: `adb root` → uid=0 but u:r:shell:s0 cannot write /data/local/tmp.
# Prefer unroot → u:r:ksu:s0 (same as hotpush-systemui.sh).
"${ADB[@]}" unroot >/dev/null 2>&1 || true
sleep 2
"${ADB[@]}" shell id | grep -q 'uid=0(root)' || {
  echo "[hotpush-launcher] need uid=0 (KSU). Got: $("${ADB[@]}" shell id | tr -d '\r')" >&2
  exit 1
}

md5=$(md5sum "$APK" | awk '{print $1}')
need_kb=$(( ($(wc -c <"$APK") + 8192) / 1024 ))

echo "[hotpush-launcher] push stage -> $STAGE"
"${ADB[@]}" push "$APK" "$STAGE"
"${ADB[@]}" shell "
chcon u:object_r:system_file:s0 '$STAGE'
chmod 644 '$STAGE'
mount -o rw,remount /system_ext 2>/dev/null || true
umount '$REMOTE' 2>/dev/null || true
avail_kb=\$(df -k /system_ext | tail -1 | awk '{print \$4}')
if [ \"\$avail_kb\" -ge $need_kb ]; then
  cp '$STAGE' '$REMOTE'
else
  echo '[hotpush-launcher] system_ext low space; freeing oat + old apk headroom'
  rm -rf /system_ext/priv-app/Launcher3QuickStep/oat
  cp '$STAGE' '$REMOTE' || exit 1
fi
chcon u:object_r:system_file:s0 '$REMOTE'
chmod 644 '$REMOTE'
rm -rf /system_ext/priv-app/Launcher3QuickStep/oat
wc -c '$REMOTE'
"

remote_md5=$("${ADB[@]}" shell md5sum "$REMOTE" | awk '{print $1}')
echo "[hotpush-launcher] md5 local=$md5 remote=$remote_md5"
[[ "$md5" == "$remote_md5" ]] || { echo "[hotpush-launcher] md5 mismatch" >&2; exit 1; }

echo "[hotpush-launcher] restarting launcher (reboot if home still FallbackHome)"
"${ADB[@]}" shell "am force-stop com.android.launcher3" 2>/dev/null || true
"${ADB[@]}" shell "am start -a android.intent.action.MAIN -c android.intent.category.HOME" 2>/dev/null || true
echo "[hotpush-launcher] done"
