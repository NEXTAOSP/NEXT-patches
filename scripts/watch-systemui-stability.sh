#!/usr/bin/env bash
# Monitor SystemUI for crash loops; reboot to bootloader if unstable (prevents thermal runaway).
set -euo pipefail

SERIAL="${1:-}"
DURATION_SEC="${DURATION_SEC:-60}"
CRASH_THRESHOLD="${CRASH_THRESHOLD:-2}"
GRACE_SEC="${GRACE_SEC:-20}"
ADB=(adb)
if [[ -n "$SERIAL" ]]; then
  ADB+=( -s "$SERIAL" )
fi

echo "[watch-systemui] 监控 ${DURATION_SEC}s，设备=${SERIAL:-default}，崩溃阈值=${CRASH_THRESHOLD}，宽限期=${GRACE_SEC}s"

"${ADB[@]}" wait-for-device
start_pid="$("${ADB[@]}" shell pidof com.android.systemui 2>/dev/null | tr -d '\r' || true)"
echo "[watch-systemui] 起始 pid: ${start_pid:-none}"

"${ADB[@]}" logcat -c 2>/dev/null || true
start_time=$SECONDS
end=$((SECONDS + DURATION_SEC))
crash_count=0
restarts=0
last_pid="$start_pid"

while (( SECONDS < end )); do
  sleep 2
  in_grace=0
  if (( SECONDS - start_time < GRACE_SEC )); then
    in_grace=1
  fi

  cur_pid="$("${ADB[@]}" shell pidof com.android.systemui 2>/dev/null | tr -d '\r' || true)"
  if [[ -n "$cur_pid" && -n "$last_pid" && "$cur_pid" != "$last_pid" ]]; then
    restarts=$((restarts + 1))
    echo "[watch-systemui] WARN: SystemUI 重启 ${last_pid} -> ${cur_pid} (累计 ${restarts})"
    last_pid="$cur_pid"
  elif [[ -z "$cur_pid" ]]; then
    echo "[watch-systemui] WARN: SystemUI 进程不存在"
    restarts=$((restarts + 1))
    last_pid=""
  fi

  new_crashes="$("${ADB[@]}" logcat -d -b crash -t 20 2>/dev/null | grep -c "Process: com.android.systemui" || true)"
  if [[ "$new_crashes" -gt "$crash_count" ]]; then
    crash_count="$new_crashes"
    echo "[watch-systemui] WARN: SystemUI crash 日志条数=${crash_count}"
    "${ADB[@]}" logcat -d -b crash -t 3 2>/dev/null | tail -20 || true
  fi

  if (( in_grace == 0 )) && (( restarts >= CRASH_THRESHOLD || crash_count >= CRASH_THRESHOLD )); then
    echo "[watch-systemui] FATAL: 检测到 SystemUI 崩溃循环，立即 reboot bootloader 降温保护"
    "${ADB[@]}" reboot bootloader || "${ADB[@]}" reboot -p || true
    exit 2
  fi
done

final_pid="$("${ADB[@]}" shell pidof com.android.systemui 2>/dev/null | tr -d '\r' || true)"
echo "[watch-systemui] 完成: pid=${final_pid:-none} restarts=${restarts} crash_logs=${crash_count}"
if [[ -z "$final_pid" ]]; then
  echo "[watch-systemui] FATAL: SystemUI 未运行"
  exit 1
fi

exit 0
