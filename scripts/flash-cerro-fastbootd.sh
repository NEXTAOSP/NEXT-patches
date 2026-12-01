#!/usr/bin/env bash
# Flash AuroraAOSP cerro build via fastbootd (NOT recovery sideload).
# Usage:
#   ANDROID_SERIAL=<serial> bash scripts/flash-cerro-fastbootd.sh
#   bash scripts/flash-cerro-fastbootd.sh <serial>
#
# Requires: device unlocked, USB, user can reach fastbootd (adb reboot fastboot).
# Prefer dynamic partitions: flashes super / or individual logical partitions from out/.
# Never flash/format/reboot from classic abl fastboot on cerro — set_active and reboot
# can hang USB. If is-userspace is not yes, reboot into fastbootd and retry.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT="${SOURCE_DIR:-$ROOT/source}/out/target/product/cerro"
SERIAL="${1:-${ANDROID_SERIAL:-}}"

die() { echo "[flash-fastbootd] ERROR: $*" >&2; exit 1; }

if [[ -z "$SERIAL" ]]; then
  echo "[flash-fastbootd] connected devices:"
  adb devices -l
  fastboot devices -l 2>/dev/null || true
  die "set ANDROID_SERIAL or pass serial (cerro = NX721J / PQ83A01)"
fi

echo "[flash-fastbootd] target serial=$SERIAL"
adb -s "$SERIAL" get-state >/dev/null 2>&1 || true
# Identify product when in adb
if adb -s "$SERIAL" get-state 2>/dev/null | grep -q device; then
  DEV=$(adb -s "$SERIAL" shell getprop ro.product.device 2>/dev/null | tr -d '\r')
  MODEL=$(adb -s "$SERIAL" shell getprop ro.product.model 2>/dev/null | tr -d '\r')
  echo "[flash-fastbootd] adb device=$DEV model=$MODEL"
  case "$DEV/$MODEL" in
    *PQ83A01*|*NX721J*|*cerro*) ;;
    *)
      echo "[flash-fastbootd] WARNING: not clearly cerro — abort unless FORCE=1"
      [[ "${FORCE:-0}" == "1" ]] || die "refusing non-cerro device (FORCE=1 to override)"
      ;;
  esac
  echo "[flash-fastbootd] reboot → fastbootd"
  adb -s "$SERIAL" reboot fastboot
  # wait for fastbootd
  for i in $(seq 1 60); do
    if fastboot -s "$SERIAL" getvar is-userspace 2>&1 | grep -qi 'yes\|true\|1'; then
      break
    fi
    if fastboot devices 2>/dev/null | grep -q "$SERIAL"; then
      # might be bootloader; try reboot fastboot again from bootloader
      IS_US=$(fastboot -s "$SERIAL" getvar is-userspace 2>&1 || true)
      echo "[flash-fastbootd] wait $i: $IS_US"
      if echo "$IS_US" | grep -qi 'yes'; then break; fi
      # If classic bootloader, ask it into fastbootd
      fastboot -s "$SERIAL" reboot fastboot 2>/dev/null || true
    fi
    sleep 2
  done
fi

fastboot devices -l | grep -q "$SERIAL" || die "device $SERIAL not in fastboot"

IS_US=$(fastboot -s "$SERIAL" getvar is-userspace 2>&1 || true)
echo "[flash-fastbootd] $IS_US"
echo "$IS_US" | grep -qi 'yes' || die "not in fastbootd (userspace). Reboot to fastbootd and retry."

OTA="$OUT/voltage_cerro-ota.zip"
[[ -f "$OTA" ]] || die "missing $OTA — build first"

# Prefer updating via fastboot update if available, else partition imgs
if [[ -f "$OUT/super.img" ]]; then
  echo "[flash-fastbootd] flash super.img"
  fastboot -s "$SERIAL" flash super "$OUT/super.img"
elif [[ -f "$OUT/system.img" && -f "$OUT/vendor.img" ]]; then
  echo "[flash-fastbootd] flash logical partitions"
  for p in system system_ext product vendor odm vendor_dlkm system_dlkm; do
    f="$OUT/${p}.img"
    [[ -f "$f" ]] || continue
    echo "[flash-fastbootd] flash $p"
    fastboot -s "$SERIAL" flash "$p" "$f" || true
  done
else
  die "no super.img / system.img under $OUT"
fi

for p in boot vendor_boot dtbo init_boot recovery vbmeta vbmeta_system; do
  f="$OUT/${p}.img"
  [[ -f "$f" ]] || continue
  echo "[flash-fastbootd] flash $p"
  fastboot -s "$SERIAL" flash "$p" "$f" || true
done

# Optional modem/dsp if present (audio policy often needs matching firmware blobs)
for p in modem dsp bluetooth; do
  f="$OUT/${p}.img"
  [[ -f "$f" ]] || continue
  echo "[flash-fastbootd] flash $p (optional)"
  fastboot -s "$SERIAL" flash "$p" "$f" || true
done

echo "[flash-fastbootd] reboot"
fastboot -s "$SERIAL" reboot
echo "[flash-fastbootd] done — wait for boot, then verify with adb -s $SERIAL"
