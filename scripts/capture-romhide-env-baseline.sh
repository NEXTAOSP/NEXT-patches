#!/usr/bin/env bash
# Capture RomHide-related environment baseline from a connected device.
# Usage:
#   ANDROID_SERIAL=<serial> bash scripts/capture-romhide-env-baseline.sh
#   bash scripts/capture-romhide-env-baseline.sh [serial] [tag]
# tag defaults to stock|plasma auto guess from fingerprint, or "env".

set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SERIAL="${1:-${ANDROID_SERIAL:-}}"
TAG_ARG="${2:-}"

if [[ -z "$SERIAL" ]]; then
  mapfile -t DEVS < <(adb devices | awk 'NR>1 && $2=="device" {print $1}')
  if [[ ${#DEVS[@]} -eq 1 ]]; then
    SERIAL="${DEVS[0]}"
  else
    echo "need ANDROID_SERIAL or unique device; got: ${DEVS[*]:-none}" >&2
    exit 1
  fi
fi

adb -s "$SERIAL" get-state >/dev/null

FP="$(adb -s "$SERIAL" shell getprop ro.build.fingerprint | tr -d '\r')"
DISP="$(adb -s "$SERIAL" shell getprop ro.build.display.id | tr -d '\r')"
if [[ -n "$TAG_ARG" ]]; then
  TAG="$TAG_ARG"
elif [[ "$FP" == nubia/* ]] || [[ "$DISP" == Nebula* ]]; then
  TAG=stock
elif echo "$FP$DISP" | grep -qiE 'voltage|plasma|artist'; then
  TAG=plasma
else
  TAG=env
fi

STAMP="$(date +%Y%m%d-%H%M%S)"
OUT="$ROOT/docs/baselines/cerro-${TAG}-romhide-${STAMP}"
mkdir -p "$OUT/pulled"

echo "[capture] serial=$SERIAL tag=$TAG -> $OUT"

{
  echo "captured_at=$(date -Iseconds)"
  echo "serial=$SERIAL"
  for p in ro.product.model ro.product.device ro.product.name ro.product.brand ro.product.manufacturer \
           ro.build.fingerprint ro.vendor.build.fingerprint ro.system.build.fingerprint \
           ro.build.display.id ro.build.id ro.build.version.incremental ro.build.version.release \
           ro.build.version.security_patch ro.build.type ro.build.tags ro.debuggable ro.secure ro.adb.secure; do
    printf '%s=' "$p"; adb -s "$SERIAL" shell getprop "$p" | tr -d '\r'
  done
} >"$OUT/00-identity.txt"

adb -s "$SERIAL" shell getprop >"$OUT/01-getprop-full.txt"

{
  echo '=== RomHide spoof empty ==='
  for p in ro.voltage.version ro.lineage.version ro.lineage.build.version org.voltage.version ro.modversion \
           init.svc_debug_pid.adb_root init.svc.adb_root service.adb.root persist.sys.adb.root_ok persist.sys.privexec.root_ok; do
    printf '%s=' "$p"; adb -s "$SERIAL" shell getprop "$p" | tr -d '\r'
  done
  echo '=== RomHide spoof values ==='
  for p in ro.debuggable ro.build.type ro.build.tags ro.secure ro.adb.secure; do
    printf '%s=' "$p"; adb -s "$SERIAL" shell getprop "$p" | tr -d '\r'
  done
  echo '=== boot / vbmeta / lock ==='
  for p in ro.boot.verifiedbootstate ro.boot.flash.locked ro.boot.vbmeta.device_state \
           ro.boot.vbmeta.digest ro.boot.vbmeta.hash_alg ro.boot.vbmeta.size \
           ro.boot.warranty_bit ro.warranty_bit sys.oem_unlock_allowed ro.oem_unlock_supported \
           ro.boot.slot_suffix ro.boot.dynamic_partitions ro.boot.veritymode; do
    printf '%s=' "$p"; adb -s "$SERIAL" shell getprop "$p" | tr -d '\r'
  done
  echo '=== magisk/ksu/custom leak props ==='
  adb -s "$SERIAL" shell 'getprop | grep -iE "magisk|ksu|kernelsu|apatch|zygisk|shamiko|sukisu|plasma|voltage|lineage|modversion|adb\.root|privexec|debug\.plasma" || true'
} >"$OUT/02-props-romhide-focus.txt"

adb -s "$SERIAL" shell cat /proc/mounts >"$OUT/03-proc-mounts.txt"
adb -s "$SERIAL" shell cat /proc/self/mountinfo >"$OUT/03-proc-self-mountinfo.txt"
adb -s "$SERIAL" shell cat /proc/filesystems >"$OUT/03-proc-filesystems.txt"
{
  echo '=== /proc/cmdline ==='
  adb -s "$SERIAL" shell 'cat /proc/cmdline 2>&1' || true
  echo '=== /proc/1/cmdline ==='
  adb -s "$SERIAL" shell 'tr "\0" " " </proc/1/cmdline 2>&1; echo' || true
  echo '=== boot props ==='
  for p in ro.boot.verifiedbootstate ro.boot.flash.locked ro.boot.vbmeta.device_state ro.boot.veritymode; do
    printf '%s=' "$p"; adb -s "$SERIAL" shell getprop "$p" | tr -d '\r'
  done
} >"$OUT/03-proc-cmdline.txt"

{
  echo '=== mounts keyword hits ==='
  grep -nE '/debug_ramdisk|overlay|magisk|ksu|KSU|ksud|apatch|/data/adb' "$OUT/03-proc-mounts.txt" || echo '(none)'
  echo '=== mountinfo keyword hits ==='
  grep -nE '/debug_ramdisk|overlay|magisk|ksu|KSU|ksud|apatch|/data/adb' "$OUT/03-proc-self-mountinfo.txt" || echo '(none)'
  echo '=== filesystems overlay ==='
  grep -n overlay "$OUT/03-proc-filesystems.txt" || echo '(none)'
  echo '=== key partition mounts ==='
  grep -nE ' /(system|vendor|product|system_ext|odm) |^[^ ]+ / ' "$OUT/03-proc-mounts.txt" || true
} >"$OUT/03-mount-analysis.txt"

{
  echo '=== blocked dirnames ==='
  for parent in /system /system/etc /system_ext /system_ext/etc /product /product/etc /vendor /vendor/etc /sdcard /data/media/0; do
    for d in addon.d init.d TWRP; do
      p="$parent/$d"
      if adb -s "$SERIAL" shell "test -e '$p'" >/dev/null 2>&1; then
        echo "EXISTS $p"
      else
        echo "missing $p"
      fi
    done
  done
  echo '=== root/mod paths ==='
  for p in /data/adb /data/adb/ksu /data/adb/magisk /debug_ramdisk /sbin/.magisk \
           /system/xbin/su /system/bin/su /system/xbin/busybox /vendor/bin/su; do
    if adb -s "$SERIAL" shell "test -e '$p'" >/dev/null 2>&1; then
      echo "EXISTS $p"
      adb -s "$SERIAL" shell "ls -lad '$p' 2>/dev/null" || true
    else
      echo "missing $p"
    fi
  done
} >"$OUT/04-paths-root-markers.txt"

{
  echo -n 'getenforce='; adb -s "$SERIAL" shell getenforce | tr -d '\r'
  adb -s "$SERIAL" shell 'ls -lZ /sys/fs/selinux/policy 2>&1; id'
  for p in /system/etc/selinux/plat_sepolicy.cil /system/etc/selinux/plat_property_contexts \
           /vendor/etc/selinux/vendor_sepolicy.cil /vendor/etc/selinux/plat_pub_versioned.cil; do
    adb -s "$SERIAL" shell "ls -l $p 2>&1 || echo MISSING $p"
  done
} >"$OUT/05-selinux.txt"

{
  echo '=== maps keywords (shell) ==='
  adb -s "$SERIAL" shell 'grep -E "lineage|Lineage|voltage|VoltageOS|omnirom|aospa|magisk|ksu|KSU|ksud|apatch" /proc/self/maps || echo NONE'
} >"$OUT/06-maps-keywords.txt"

{
  echo '=== df ==='
  adb -s "$SERIAL" shell 'df -h / /system /vendor /product /system_ext /odm /data 2>/dev/null'
  echo '=== key mounts ==='
  adb -s "$SERIAL" shell 'grep -E " /(system|vendor|product|system_ext|odm|data) |^[^ ]+ / " /proc/mounts'
  echo '=== mapper ==='
  adb -s "$SERIAL" shell 'ls -l /dev/block/mapper 2>/dev/null | grep -iE "system|vendor|product|odm|userdata" || true'
  echo '=== stat major:minor ==='
  adb -s "$SERIAL" shell 'for p in / /system /vendor /product /system_ext /odm; do
    dev=$(stat -c %d "$p")
    maj=$((dev / 256)); min=$((dev % 256))
    echo "$p stat_dev=$dev -> $maj:$min mountpoint=$(mountpoint "$p" 2>&1 || true)"
  done'
  echo '=== /debug_ramdisk ==='
  adb -s "$SERIAL" shell 'ls -la /debug_ramdisk 2>&1; grep debug_ramdisk /proc/mounts || echo no_debug_ramdisk_mount'
} >"$OUT/07-partitions-dm.txt"

{
  echo '=== vintf list ==='
  adb -s "$SERIAL" shell 'ls -la /system/etc/vintf /vendor/etc/vintf /product/etc/vintf /system_ext/etc/vintf /odm/etc/vintf 2>/dev/null'
  echo '=== lineage/voltage hits ==='
  adb -s "$SERIAL" shell 'for f in /system/etc/vintf/*.xml /vendor/etc/vintf/*.xml /product/etc/vintf/*.xml /system_ext/etc/vintf/*.xml /odm/etc/vintf/*.xml; do
    [ -f "$f" ] || continue
    if grep -qiE "lineage|voltage" "$f" 2>/dev/null; then echo HIT "$f"; grep -niE "lineage|voltage" "$f" | head -5; fi
  done; echo DONE'
} >"$OUT/08-vintf.txt"

{
  echo '=== settings ==='
  adb -s "$SERIAL" shell 'settings get global adb_enabled; settings get global development_settings_enabled'
  echo '=== packages ==='
  adb -s "$SERIAL" shell 'pm list packages | grep -iE "magisk|kernelsu|ksu|apatch|shamiko|zygisk|sukisu|voltage|lineage|plasma|nebula|nubia" || true'
  adb -s "$SERIAL" shell 'echo -n system=; pm list packages -s | wc -l; echo -n third_party=; pm list packages -3 | wc -l'
} >"$OUT/09-packages-settings.txt"

{
  echo '=== build.prop greps ==='
  adb -s "$SERIAL" shell 'for f in /system/build.prop /vendor/build.prop /product/etc/build.prop /system_ext/etc/build.prop; do
    echo "-- $f"
    if [ -r "$f" ]; then grep -iE "lineage|voltage|modversion|debuggable|build\.type|build\.tags|nubia|nebula|plasma|fingerprint" "$f" | head -60
    else echo unreadable_or_missing; fi
  done'
} >"$OUT/10-buildprop-greps.txt"

{
  echo '=== custom-ish ==='
  adb -s "$SERIAL" shell 'getprop | grep -iE "lineage|voltage|modversion|nebula|nubia\.|magisk|ksu|plasma|sukisu|privexec|adb\.root" || true'
  echo '=== ro.boot.* ==='
  adb -s "$SERIAL" shell 'getprop | grep "\[ro\.boot\."'
} >"$OUT/11-props-extra-boot.txt"

adb -s "$SERIAL" shell 'getprop | grep -E "^\[(ro\.build\.|ro\.product\.|ro\.system\.|ro\.vendor\.|ro\.system_ext\.)"' \
  >"$OUT/13-ro-build-product-props.txt" || true

adb -s "$SERIAL" pull /system/etc/selinux/plat_property_contexts "$OUT/pulled/" >/dev/null || true
adb -s "$SERIAL" pull /system/etc/selinux/plat_seapp_contexts "$OUT/pulled/" >/dev/null || true
adb -s "$SERIAL" pull /vendor/etc/selinux/vendor_property_contexts "$OUT/pulled/" >/dev/null || true

ln -sfn "$(basename "$OUT")" "$ROOT/docs/baselines/cerro-${TAG}-romhide-latest"
echo "[capture] done: $OUT"
echo "[capture] latest symlink: docs/baselines/cerro-${TAG}-romhide-latest"
