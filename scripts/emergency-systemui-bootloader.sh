#!/usr/bin/env bash
# If SystemUI is already crash-looping, reboot to bootloader immediately (thermal safety).
set -euo pipefail

SERIAL="${1:-}"
CRASH_THRESHOLD="${CRASH_THRESHOLD:-2}"
ADB=(adb)
if [[ -n "$SERIAL" ]]; then
  ADB+=( -s "$SERIAL" )
fi

if ! "${ADB[@]}" get-state 2>/dev/null | grep -q device; then
  echo "[emergency-systemui] 无 adb 设备，跳过"
  exit 0
fi

crash_count="$("${ADB[@]}" logcat -d -b crash -t 30 2>/dev/null | grep -c "Process: com.android.systemui" || true)"
pid="$("${ADB[@]}" shell pidof com.android.systemui 2>/dev/null | tr -d '\r' || true)"

echo "[emergency-systemui] pid=${pid:-none} recent_crashes=${crash_count}"

if (( crash_count >= CRASH_THRESHOLD )) || { [[ -z "$pid" ]] && (( crash_count >= 1 )); }; then
  echo "[emergency-systemui] SystemUI 崩溃循环，reboot bootloader"
  "${ADB[@]}" reboot bootloader
  exit 2
fi

echo "[emergency-systemui] 未检测到崩溃循环"
exit 0
