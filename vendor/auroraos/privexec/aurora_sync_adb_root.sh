#!/system/bin/sh
# AuroraOS: Settings.System → persist. ADB root and authorizer root are independent.
# Do NOT set service.adb.root. Do NOT touch persist.sys.privexec.pause.
# KernelSU grant must run as init domain (aurora_ksu_grant.rc); only kick via property.

sync_bool() {
  local setting="$1"
  local prop="$2"
  local v
  v="$(/system/bin/settings get --user 0 system "$setting" 2>/dev/null || true)"
  v="$(printf '%s' "$v" | tr -d '\r')"
  if [ -z "$v" ] || [ "$v" = "null" ]; then
    v=1
    /system/bin/settings put --user 0 system "$setting" 1 >/dev/null 2>&1 || true
  fi
  if [ "$v" = "1" ]; then
    /system/bin/setprop "$prop" 1
  else
    /system/bin/setprop "$prop" 0
  fi
}

sync_bool aurora_adb_root_ok persist.sys.adb.root_ok
sync_bool aurora_privexec_root_ok persist.sys.privexec.root_ok

# Bootstrap ksud into /data/adb if staged (init can write here).
mkdir -p /data/adb 2>/dev/null || true
if [ ! -x /data/adb/ksud ]; then
  for src in /system_ext/bin/ksud /data/local/tmp/ksud; do
    if [ -f "$src" ]; then
      cp -f "$src" /data/adb/ksud 2>/dev/null && chmod 755 /data/adb/ksud 2>/dev/null || true
      break
    fi
  done
fi

# Kick grant via init exec u:r:init:s0 (do not run script in shell domain here).
TOKEN="$(date +%s 2>/dev/null || echo 1)"
setprop debug.aurora.ksu.soft_reboot 0 2>/dev/null || true
setprop debug.aurora.ksu.grant.run "boot_${TOKEN}" 2>/dev/null || true
