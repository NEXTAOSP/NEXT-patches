#!/usr/bin/env bash
# Post-flash verification for the Aurora env-hide changes.
#
#   bash scripts/verify-env-hide.sh [serial]
#
# Read-only: it never changes device state. Exit code is non-zero when a
# required check fails.
set -uo pipefail

SERIAL="${1:-${ANDROID_SERIAL:-}}"
if [[ -z "$SERIAL" ]]; then
  echo "usage: $0 <serial>" >&2
  exit 2
fi

ADB=(adb -s "$SERIAL")
FAIL=0

say() { printf '%s\n' "$*"; }
check() {
  local name="$1" expected="$2" actual="$3"
  if [[ "$actual" == "$expected" ]]; then
    say "PASS  $name = $actual"
  else
    say "FAIL  $name: expected [$expected], got [$actual]"
    FAIL=1
  fi
}
check_contains() {
  local name="$1" needle="$2" haystack="$3"
  if [[ "$haystack" == *"$needle"* ]]; then
    say "PASS  $name 包含 $needle"
  else
    say "FAIL  $name 缺少 $needle"
    FAIL=1
  fi
}

sh() { "${ADB[@]}" shell "$@" 2>/dev/null | tr -d '\r'; }

say "== 设备与构建 =="
check "ro.build.type" "user" "$(sh getprop ro.build.type)"
check "ro.build.tags" "release-keys" "$(sh getprop ro.build.tags)"
check "ro.debuggable" "0" "$(sh getprop ro.debuggable)"
check "ro.secure" "1" "$(sh getprop ro.secure)"

say "== 内核 =="
KERNEL="$(sh uname -r)"
say "kernel: $KERNEL"
if [[ "$KERNEL" == *"-dirty"* || "$KERNEL" =~ -g[0-9a-f]{8,} ]]; then
  say "FAIL  内核仍带 -dirty 或 git hash"
  FAIL=1
else
  say "PASS  内核无 -dirty / git hash"
fi

say "== ADB 默认状态 =="
check "adb_enabled" "0" "$(sh settings get global adb_enabled)"

say "== Lineage 残留文件 =="
OVERLAYS="$(sh 'ls /product/overlay 2>/dev/null | grep -i lineage || true')"
check "product/overlay lineage" "" "$OVERLAYS"
SYSCONFIG="$(sh 'ls /product/etc/sysconfig 2>/dev/null | grep -i aperture || true')"
check "Aperture sysconfig" "" "$SYSCONFIG"
HWSVC="$(sh 'grep -i lineage /vendor/etc/selinux/vendor_hwservice_contexts 2>/dev/null || true')"
check "radio hwservice contexts" "" "$HWSVC"

say "== PUI overlay =="
PUI="$(sh 'ls /product/overlay 2>/dev/null | grep -c PUIThemedAurora || true')"
if [[ "${PUI:-0}" -ge 1 ]]; then say "PASS  PUIThemedAurora overlay 数量=$PUI"; else say "FAIL  未找到 PUIThemedAurora overlay"; FAIL=1; fi

say "== 隐藏应用列表 =="
HIDE="$(sh settings get secure hide_applist)"
say "hide_applist=$HIDE"
if [[ "$HIDE" == "null" || -z "$HIDE" ]]; then
  say "INFO  名单为空（默认不隐藏任何应用）"
fi

say "== KSU 属性可见性（shell 应可读，三方应用不可见由 SELinux 保证）=="
sh 'getprop -Z sys.aurora.ksu.manager_pkg 2>/dev/null || true'
sh 'getprop -Z persist.sys.aurora.ksu.grant_enabled 2>/dev/null || true'

say "== KSU 特征 =="
if sh 'ls /data/adb/ksu/bin/ksud >/dev/null 2>&1'; then
  sh '/data/adb/ksu/bin/ksud feature list 2>/dev/null | grep -E "selinux_hide|avc_spoof" || true'
else
  say "INFO  ksud 不在 /data/adb/ksu/bin（可能未启用晚加载）"
fi

say "== 结论 =="
if [[ "$FAIL" -eq 0 ]]; then
  say "全部通过"
else
  say "存在失败项，见上"
fi
exit "$FAIL"
