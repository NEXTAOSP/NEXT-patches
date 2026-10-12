#!/usr/bin/env bash
# Push SystemUI to device (adb root). Safe for cerro tight system_ext.
# Settings is intentionally NOT hot-pushed — see docs/TROUBLESHOOTING.md
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# Default ON — AGENTS.md 硬性规则 8：刷后必须稳定性验收
VERIFY="${HOTPUSH_VERIFY:-1}"
WATCH_SEC="${HOTPUSH_WATCH_SEC:-60}"
SERIAL="${ANDROID_SERIAL:-}"
while [[ $# -gt 0 ]]; do
  case "$1" in
    --verify) VERIFY=1; shift ;;
    --no-verify)
      echo "[hotpush-systemui] REFUSING --no-verify (AGENTS.md rule 8). Set HOTPUSH_VERIFY=0 only for emergency recovery." >&2
      if [[ "${HOTPUSH_VERIFY:-}" == "0" ]]; then VERIFY=0; shift; else exit 1; fi
      ;;
    -*) echo "[hotpush-systemui] unknown option: $1" >&2; exit 1 ;;
    *) SERIAL="$1"; shift ;;
  esac
done

APK="$ROOT/source/out/target/product/cerro/system_ext/priv-app/SystemUI/SystemUI.apk"
POWER_APK="$ROOT/source/out/target/product/cerro/product/overlay/PowerLayers/PowerLayers.apk"
ADB=(adb)
if [[ -n "$SERIAL" ]]; then
  ADB+=( -s "$SERIAL" )
fi

if [[ ! -f "$APK" ]]; then
  echo "[hotpush-systemui] missing $APK — run: bash scripts/build-systemui-only.sh" >&2
  exit 1
fi

preflight_device() {
  local settings_size
  settings_size=$("${ADB[@]}" shell "wc -c < /system_ext/priv-app/Settings/Settings.apk 2>/dev/null" \
    | tr -d '\r' || echo 0)
  if [[ "${settings_size:-0}" -lt 1000000 ]]; then
    echo "[hotpush-systemui] ABORT: Settings.apk invalid (${settings_size} bytes). Fix Settings before SystemUI hotpush." >&2
    echo "[hotpush-systemui] Reflash 0940 zip or restore Settings from target_files — do NOT hot-push Settings." >&2
    exit 1
  fi
}

remount_rw() {
  "${ADB[@]}" shell mount -o rw,remount /system_ext 2>/dev/null || true
  "${ADB[@]}" shell mount -o rw,remount /product 2>/dev/null || true
}

push_systemui_apk() {
  local local_apk=$1 remote=$2
  local md5 avail_kb need_kb
  md5=$(md5sum "$local_apk" | awk '{print $1}')
  need_kb=$(( ($(wc -c <"$local_apk") + 4096) / 1024 ))
  avail_kb=$("${ADB[@]}" shell "df -k /system_ext | tail -1 | awk '{print \$4}'" | tr -d '\r')

  "${ADB[@]}" push "$local_apk" /data/adb/aurora-hotpush/SystemUI.apk
  "${ADB[@]}" shell chmod 644 /data/adb/aurora-hotpush/SystemUI.apk

  if [[ "${avail_kb:-0}" -ge "$need_kb" ]]; then
    echo "[hotpush-systemui] direct cp to $remote (avail=${avail_kb}K need=${need_kb}K)"
    "${ADB[@]}" shell "cp /data/adb/aurora-hotpush/SystemUI.apk '$remote' && chmod 644 '$remote'"
  else
    echo "[hotpush-systemui] bind-mount (system_ext full: avail=${avail_kb}K need=${need_kb}K)"
    "${ADB[@]}" shell "touch '$remote' 2>/dev/null || true"
    if ! "${ADB[@]}" shell "mount --bind /data/adb/aurora-hotpush/SystemUI.apk '$remote'"; then
      echo "[hotpush-systemui] bind failed; try freeing system_ext or remove a priv-app" >&2
      exit 1
    fi
    "${ADB[@]}" shell "printf '%s\n' '#!/system/bin/sh' '[ -f /data/adb/aurora-hotpush/SystemUI.apk ] && mount --bind /data/adb/aurora-hotpush/SystemUI.apk /system_ext/priv-app/SystemUI/SystemUI.apk 2>/dev/null' > /data/adb/aurora-hotpush/mount-systemui.sh && chmod 755 /data/adb/aurora-hotpush/mount-systemui.sh"
  fi

  "${ADB[@]}" shell rm -rf /system_ext/priv-app/SystemUI/oat 2>/dev/null || true
  local remote_md5
  remote_md5=$("${ADB[@]}" shell md5sum "$remote" | awk '{print $1}')
  echo "[hotpush-systemui] md5 local=$md5 remote=$remote_md5"
  [[ "$md5" == "$remote_md5" ]] || { echo "[hotpush-systemui] md5 mismatch" >&2; exit 1; }
}

push_power_layers_optional() {
  [[ -f "$POWER_APK" ]] || return 0
  local avail_kb need_kb
  need_kb=$(( ($(wc -c <"$POWER_APK") + 4096) / 1024 ))
  avail_kb=$("${ADB[@]}" shell "df -k /product | tail -1 | awk '{print \$4}'" | tr -d '\r')
  if [[ "${avail_kb:-0}" -lt "$need_kb" ]]; then
    echo "[hotpush-systemui] WARN: skip PowerLayers (product avail=${avail_kb}K need=${need_kb}K)"
    return 0
  fi
  if ! "${ADB[@]}" shell mkdir -p /product/overlay/PowerLayers 2>/dev/null; then
    echo "[hotpush-systemui] WARN: skip PowerLayers (product mkdir failed — no space?)"
    return 0
  fi
  "${ADB[@]}" push "$POWER_APK" /product/overlay/PowerLayers/PowerLayers.apk
  "${ADB[@]}" shell chmod 644 /product/overlay/PowerLayers/PowerLayers.apk
  echo "[hotpush-systemui] PowerLayers overlay pushed"
}

wait_boot_quick() {
  local i bc
  for i in $(seq 1 45); do
    bc=$("${ADB[@]}" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
    [[ "$bc" == "1" ]] && return 0
    sleep 2
  done
  echo "[hotpush-systemui] WARN: boot_completed not 1 after 90s (device may still be booting)"
}

verify_systemui() {
  local pid launcher bc
  bc=$("${ADB[@]}" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
  pid=$("${ADB[@]}" shell pidof com.android.systemui 2>/dev/null | tr -d '\r' || true)
  launcher=$("${ADB[@]}" shell pidof com.android.launcher3 2>/dev/null | tr -d '\r' || true)
  echo "[hotpush-systemui] boot_completed=$bc systemui=$pid launcher=$launcher"
  "${ADB[@]}" logcat -d -b crash -t 8 2>/dev/null | grep -E 'systemui|SystemUI' | tail -5 || true
  if [[ -z "$pid" ]]; then
    echo "[hotpush-systemui] FAIL: SystemUI not running — do NOT run full bacon build" >&2
    exit 1
  fi
  if [[ "$bc" != "1" ]]; then
    echo "[hotpush-systemui] WARN: boot not complete — check device manually" >&2
    exit 1
  fi
  echo "[hotpush-systemui] PASS: safe to proceed with full ROM build"
}

echo "[hotpush-systemui] device=${SERIAL:-default} verify=$VERIFY watch=${WATCH_SEC}s"
"${ADB[@]}" wait-for-device
# cerro + KSU: `adb root` often yields uid=0 but u:r:shell:s0 (cannot write /data/local/tmp).
# Prefer `adb unroot` → u:r:ksu:s0 for remount/push. See TROUBLESHOOTING 2026-10-10.
"${ADB[@]}" unroot >/dev/null 2>&1 || true
sleep 2
ctx=$("${ADB[@]}" shell cat /proc/self/attr/current 2>/dev/null | tr -d '\r' || true)
if ! "${ADB[@]}" shell id | grep -q 'uid=0(root)'; then
  echo "[hotpush-systemui] need uid=0 (KSU). Got: $("${ADB[@]}" shell id | tr -d '\r')" >&2
  exit 1
fi
echo "[hotpush-systemui] root ctx=${ctx:-unknown}"

preflight_device
remount_rw
push_systemui_apk "$APK" /system_ext/priv-app/SystemUI/SystemUI.apk
push_power_layers_optional

echo "[hotpush-systemui] rebooting to load SystemUI..."
"${ADB[@]}" reboot
"${ADB[@]}" wait-for-device
"${ADB[@]}" root >/dev/null 2>&1 || true
sleep 2
"${ADB[@]}" shell /data/adb/aurora-hotpush/mount-systemui.sh 2>/dev/null || true
wait_boot_quick

if [[ "$VERIFY" == "1" ]]; then
  verify_systemui
  if [[ ! -x "$ROOT/scripts/watch-systemui-stability.sh" ]]; then
    echo "[hotpush-systemui] FATAL: missing watch-systemui-stability.sh" >&2
    exit 1
  fi
  echo "[hotpush-systemui] running stability watch ${WATCH_SEC}s (blocks until PASS/FAIL)..."
  DURATION_SEC="$WATCH_SEC" bash "$ROOT/scripts/watch-systemui-stability.sh" "$SERIAL"
  echo "[hotpush-systemui] PASS: boot + ${WATCH_SEC}s stability OK"
else
  PID=$("${ADB[@]}" shell pidof com.android.systemui 2>/dev/null | tr -d '\r' || true)
  echo "[hotpush-systemui] done systemui=$PID (VERIFY skipped — emergency only)"
fi
