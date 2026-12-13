#!/system/bin/sh
# AuroraOS: system late-load for KernelSU (no CVE, no boot patch).
# - Prefer Manager's own libksud.so (matching LKM signature / late-load assets)
# - Freeze third-party apps for the permissive -> load -> soft-reboot window
# - Enable SukiSU selinux_hide after module live (Hunter KERNELSU_EXCLUSIVE_CONTEXT)
# See docs/features/20261001-kernelsu-system-grant.md
#
# init exec PATH is nearly empty — `settings`/`content` silently fail and we
# fall back to leftover persist KernelSU. Always set PATH first.
export PATH="/system/bin:/system_ext/bin:/product/bin:/vendor/bin:${PATH:-}"

set_status() {
  s="$1"
  setprop debug.aurora.ksu.grant.status "$s" 2>/dev/null || true
  setprop sys.aurora.ksu.grant.status "$s" 2>/dev/null || true
  log -t aurora_ksu_grant -p i "status=$s" 2>/dev/null || true
}

log_only() {
  log -t aurora_ksu_grant -p i "$1" 2>/dev/null || true
}

log_msg() {
  log -t aurora_ksu_grant -p i "$1" 2>/dev/null || true
  echo "$1"
}

settings_get() {
  v="$(timeout 3 /system/bin/cmd settings get --user 0 system "$1" 2>/dev/null || true)"
  [ -n "$v" ] || v="$(timeout 3 /system/bin/settings get --user 0 system "$1" 2>/dev/null || true)"
  v="$(printf '%s' "$v" | tr -d '\r' | tail -n 1)"
  case "$v" in
    ""|null|cmd:*|Error*|Failed*|Failure*) echo "" ;;
    *) echo "$v" ;;
  esac
}

settings_get_secure() {
  v="$(timeout 3 /system/bin/cmd settings get --user 0 secure "$1" 2>/dev/null || true)"
  [ -n "$v" ] || v="$(timeout 3 /system/bin/settings get --user 0 secure "$1" 2>/dev/null || true)"
  v="$(printf '%s' "$v" | tr -d '\r' | tail -n 1)"
  case "$v" in
    ""|null|cmd:*|Error*|Failed*|Failure*) echo "" ;;
    *) echo "$v" ;;
  esac
}

looks_like_pkg() {
  case "$1" in
    *[!a-zA-Z0-9._]*|"") return 1 ;;
    *.*) return 0 ;;
    *) return 1 ;;
  esac
}

# Secure/pretty grant window: SystemUI/AuroraKsuLoading shows Manager icon + dots.
# Lockdown window: ActivityStarter block + suspend + force-stop/kill user apps.
# Nothing third-party should stay running or start until clear_ksu_lockdown.
# Note: am/cmd binder to system_server often fails (enforcing peer denies fd use
# from this permissive domain). Always fall back to packages.list + kill -9.
list_third_party_pkgs() {
  # 1) /data/app/~~hash/pkg-hash basenames (no binder; works in this domain).
  # 2) packages.list code-path column if present.
  # 3) cmd package list -3 last resort (often hangs/fails under sepolicy).
  found=0
  if [ -d /data/app ]; then
    for d in /data/app/~~*/*; do
      [ -d "$d" ] || continue
      base="${d##*/}"
      pkg="${base%-*}"
      case "$pkg" in
        *.*) printf '%s\n' "$pkg"; found=1 ;;
      esac
    done
  fi
  if [ "$found" = "1" ]; then
    return 0
  fi
  if [ -f /data/system/packages.list ]; then
    # A13+: pkg uid debug dataDir seinfo instPath …
    awk 'NF>=6 && $6 ~ /^\/data\/app\// { print $1; next }
         NF>=4 && $4 ~ /^\/data\/app\// { print $1 }' \
      /data/system/packages.list 2>/dev/null
    return 0
  fi
  cmd package list packages -3 --user 0 2>/dev/null | sed 's/^package://'
}

kill_pkg_pids() {
  pkg="$1"
  # pidof only — no full /proc walk, no pgrep -f (can be slow).
  for pid in $(pidof "$pkg" 2>/dev/null); do
    kill -9 "$pid" 2>/dev/null || true
  done
}

freeze_user_apps_now() {
  allow_pkg="$1"
  n=0
  killed=0
  while IFS= read -r pkg; do
    [ -n "$pkg" ] || continue
    case "$pkg" in
      "$allow_pkg"|org.auroraos.ksuloading) continue ;;
    esac
    # Do NOT call am/cmd here — binder to system_server often hangs this
    # domain. LoadingController owns forceStopPackage; we only kill PIDs.
    if pidof "$pkg" >/dev/null 2>&1; then
      kill_pkg_pids "$pkg"
      killed=$((killed + 1))
    fi
    n=$((n + 1))
  done <<EOF
$(list_third_party_pkgs)
EOF
  log_msg "killed ~$killed running / scanned $n data-app pkgs (allow=$allow_pkg)"
}

start_ksu_lockdown_ui() {
  allow_pkg="$1"
  setprop sys.aurora.ksu.allow_pkg "$allow_pkg" 2>/dev/null || true
  # Prop first so ActivityStarter blocks immediately.
  setprop sys.aurora.ksu.lockdown 1 2>/dev/null || true
  setprop sys.aurora.ksu.loading 1 2>/dev/null || true
  setprop debug.aurora.ksu.grant.freeze 1 2>/dev/null || true
  # Synchronous kill from grant domain — do not wait for LoadingController poll.
  freeze_user_apps_now "$allow_pkg"
  # Let AuroraKsuLoading apply setPackagesSuspended.
  sleep 1
  freeze_user_apps_now "$allow_pkg"
  log_msg "lockdown+loading UI on; allow_pkg=$allow_pkg"
}

# Drop start-block; LoadingController unsuspends when it sees lockdown=0.
clear_ksu_lockdown() {
  setprop sys.aurora.ksu.lockdown 0 2>/dev/null || true
  setprop debug.aurora.ksu.grant.freeze 0 2>/dev/null || true
  log_msg "lockdown cleared (unsuspend)"
}

# Only for already_loaded / post-failure heal. Never call before late-load
# (that would unsuspend right before the freeze window).
heal_sticky_app_suspend() {
  log_msg "healing sticky AppSuspend (lockdown stays off; no pre-load pulse)"
  setprop sys.aurora.ksu.loading 0 2>/dev/null || true
  setprop sys.aurora.ksu.lockdown 0 2>/dev/null || true
  setprop debug.aurora.ksu.grant.freeze 0 2>/dev/null || true
  # Kick LoadingController (always-clear when lockdown=0).
  am broadcast -a android.intent.action.USER_UNLOCKED -p org.auroraos.ksuloading \
    >/dev/null 2>&1 || true
  sleep 1
  for pkg in $(cmd package list packages -3 --user 0 2>/dev/null | sed 's/^package://'); do
    [ -n "$pkg" ] || continue
    cmd package unsuspend --user 0 "$pkg" >/dev/null 2>&1 || true
  done
  log_msg "sticky AppSuspend heal done"
}

stop_ksu_lockdown_ui() {
  clear_ksu_lockdown
  setprop sys.aurora.ksu.loading 0 2>/dev/null || true
  log_msg "loading UI off"
}

# Durable manager pkg: Settings.System may fail via `settings get` in this domain;
# debug props die across reboot. Prefer drop-files, then settings XML, then props.
read_manager_pkg_file() {
  for f in \
    /data/misc/auroraos/manager_pkg \
    /data/system/users/0/aurora_ksu_manager_pkg \
    /data/system/aurora_ksu_manager_pkg \
    /data/adb/ksu/aurora_manager_pkg \
    /data/misc/plasmaos/manager_pkg \
    /data/system/users/0/plasma_ksu_manager_pkg \
    /data/system/plasma_ksu_manager_pkg \
    /data/adb/ksu/plasma_manager_pkg; do
    [ -f "$f" ] || continue
    v="$(tr -d ' \t\r\n' < "$f" 2>/dev/null)"
    if looks_like_pkg "$v"; then echo "$v"; return 0; fi
  done
  return 1
}

read_manager_from_settings_xml() {
  # A16/17 settings_system.xml is binary proto: key, then pkg, then writer pkg.
  for f in /data/system/users/0/settings_system.xml /data/system/users/0/settings_secure.xml; do
    [ -f "$f" ] || continue
    v="$(strings "$f" 2>/dev/null | awk 'f { print; exit } /aurora_ksu_manager_pkg|plasma_ksu_manager_pkg/ { f=1 }')"
    v="$(printf '%s' "$v" | tr -d '/ \t\r\n')"
    if looks_like_pkg "$v"; then echo "$v"; return 0; fi
  done
  return 1
}

read_manager_from_content() {
  for uri in content://settings/system content://settings/secure; do
    out="$(/system/bin/content query --user 0 --uri "$uri" --projection name:value \
      --where "name='aurora_ksu_manager_pkg' OR name='plasma_ksu_manager_pkg'" 2>/dev/null | tr -d '\r')"
    [ -n "$out" ] || continue
    v="$(printf '%s\n' "$out" | sed -n 's/.*value=\([^,[:space:]]*\).*/\1/p' | head -n1)"
    v="$(printf '%s' "$v" | tr -d ' \t\r\n')"
    if looks_like_pkg "$v"; then echo "$v"; return 0; fi
  done
  return 1
}

detect_manager_pkg() {
  # Settings.System is the user pick. At boot_completed the provider may still be
  # empty while leftover drop-files/persist still say KernelSU — wait for Settings.
  i=0
  while [ "$i" -lt 8 ]; do
    for cand in \
      "$(settings_get aurora_ksu_manager_pkg)" \
      "$(settings_get plasma_ksu_manager_pkg)" \
      "$(settings_get_secure aurora_ksu_manager_pkg)" \
      "$(settings_get_secure plasma_ksu_manager_pkg)" \
      "$(read_manager_from_content)" \
      "$(read_manager_from_settings_xml)"; do
      if looks_like_pkg "$cand"; then
        log_only "manager from Settings=$cand (waited ${i}s)"
        echo "$cand"
        return 0
      fi
    done
    i=$((i + 1))
    sleep 1
  done
  log_only "WARN: Settings.System manager empty after wait; falling back"
  for cand in \
    "$(read_manager_from_settings_xml)" \
    "$(read_manager_pkg_file)" \
    "$(getprop sys.aurora.ksu.manager_pkg)" \
    "$(getprop persist.sys.aurora.ksu.manager_pkg)" \
    "$(getprop debug.aurora.ksu.manager_pkg)" \
    "$(getprop persist.sys.plasma.ksu.manager_pkg)" \
    "$(getprop sys.plasma.ksu.manager_pkg)"; do
    if looks_like_pkg "$cand"; then
      log_only "manager from fallback=$cand"
      echo "$cand"
      return 0
    fi
  done
  return 1
}

sync_manager_choice() {
  pkg="$1"
  looks_like_pkg "$pkg" || return 1
  setprop persist.sys.aurora.ksu.manager_pkg "$pkg" 2>/dev/null || true
  setprop sys.aurora.ksu.manager_pkg "$pkg" 2>/dev/null || true
  setprop debug.aurora.ksu.manager_pkg "$pkg" 2>/dev/null || true
  mkdir -p /data/misc/auroraos /data/system/users/0 /data/system /data/adb/ksu 2>/dev/null || true
  chmod 777 /data/misc/auroraos 2>/dev/null || true
  for f in \
    /data/misc/auroraos/manager_pkg \
    /data/system/users/0/aurora_ksu_manager_pkg \
    /data/system/aurora_ksu_manager_pkg \
    /data/adb/ksu/aurora_manager_pkg; do
    printf '%s\n' "$pkg" > "$f" 2>/dev/null || true
    chmod 644 "$f" 2>/dev/null || true
  done
}

CROWNED_FILE="/data/adb/ksu/aurora_crowned_pkg"

write_crowned_pkg() {
  pkg="$1"
  looks_like_pkg "$pkg" || return 1
  mkdir -p /data/adb/ksu 2>/dev/null || true
  printf '%s\n' "$pkg" > "$CROWNED_FILE" 2>/dev/null || true
}

read_crowned_pkg() {
  [ -f "$CROWNED_FILE" ] || return 1
  v="$(tr -d ' \t\r\n' < "$CROWNED_FILE" 2>/dev/null)"
  if looks_like_pkg "$v"; then echo "$v"; return 0; fi
  return 1
}

unload_kernelsu() {
  ksud_bin="$1"
  # LKM unload only. Never call `ksud uninstall` (that wipes modules + userspace).
  if [ -n "$ksud_bin" ] && [ -x "$ksud_bin" ]; then
    "$ksud_bin" unload 2>/dev/null || true
    "$ksud_bin" debug unload 2>/dev/null || true
  fi
  if [ -d /sys/module/kernelsu ]; then
    rmmod kernelsu 2>/dev/null || true
  fi
  if [ -d /sys/module/sukisu ]; then
    rmmod sukisu 2>/dev/null || true
  fi
  sleep 1
}

# Durable across init_boot restore (lives on /data). Written only while the
# active slot's init_boot/boot still contains a KernelSU/7kimisu GKI patch.
INITBOOT_PATCHED_MARKER="/data/misc/auroraos/ksu_initboot_patched"

current_boot_slot_devs() {
  suf="$(getprop ro.boot.slot_suffix)"
  case "$suf" in
    _a) echo "/dev/block/by-name/init_boot_a /dev/block/by-name/boot_a" ;;
    _b) echo "/dev/block/by-name/init_boot_b /dev/block/by-name/boot_b" ;;
    *) echo "/dev/block/by-name/init_boot /dev/block/by-name/boot" ;;
  esac
}

# True when the running slot's init_boot (or boot) was GKI-patched by KernelSU /
# 7kimisu. Stock cerro init_boot does not embed these markers (do not match bare
# "sukisu" — stock may contain reversed "phaiksuk").
init_boot_is_ksu_patched() {
  for dev in $(current_boot_slot_devs); do
    [ -e "$dev" ] || continue
    if timeout 8 grep -a -F -q -e 'sevenk.ko' -e 'kernelsu.ko' -e '7kimisupatched_' "$dev" 2>/dev/null; then
      return 0
    fi
  done
  return 1
}

# Wipe KSU userspace left after Manager "还原原厂镜像". Keep /data/adb/modules.
wipe_ksu_userspace_keep_modules() {
  log_msg "wiping /data/adb/ksu* userspace (keep modules); pre=$(ls -la /data/adb 2>/dev/null | tr '\n' '|' | cut -c1-300)"
  # 7kimisu often makes /data/adb/ksu -> sevenk; only remove the link, not modules.
  if [ -L /data/adb/ksu ]; then
    rm -f /data/adb/ksu 2>/dev/null || true
  fi
  rm -rf /data/adb/ksu /data/adb/ksud 2>/dev/null || true
  mkdir -p /data/adb/ksu/bin /data/adb/ksu/log /data/adb/ksu/lib \
    /data/adb/ksu/module_configs /data/misc/auroraos 2>/dev/null || true
}

# Stale GKI userspace layout (manager left ksu as symlink) without our marker —
# happens if grant never ran while still patched. Only used when not patched.
has_stale_gki_ksu_layout() {
  [ -L /data/adb/ksu ] && return 0
  return 1
}

# If init_boot is currently patched → stamp marker.
# If not patched + (marker OR stale ksu symlink) + LKM not live → wipe userspace.
# Never wipe while module is live.
sync_init_boot_patch_marker() {
  mkdir -p /data/misc/auroraos 2>/dev/null || true
  if init_boot_is_ksu_patched; then
    if [ ! -f "$INITBOOT_PATCHED_MARKER" ]; then
      log_msg "init_boot/boot KSU-patched; writing $INITBOOT_PATCHED_MARKER"
    else
      log_msg "init_boot/boot still KSU-patched (marker present)"
    fi
    date -u +%Y-%m-%dT%H:%M:%SZ > "$INITBOOT_PATCHED_MARKER" 2>/dev/null \
      || echo 1 > "$INITBOOT_PATCHED_MARKER" 2>/dev/null || true
    chmod 644 "$INITBOOT_PATCHED_MARKER" 2>/dev/null || true
    return 0
  fi

  need_wipe=0
  if [ -f "$INITBOOT_PATCHED_MARKER" ]; then
    need_wipe=1
    log_msg "init_boot not patched; patch marker present"
  elif has_stale_gki_ksu_layout; then
    need_wipe=1
    log_msg "init_boot not patched; stale /data/adb/ksu symlink (pre-marker restore)"
  else
    log_msg "init_boot not patched; no marker/symlink → skip wipe"
    return 0
  fi

  if kernelsu_is_live; then
    log_msg "module live → clear marker only, no wipe"
    rm -f "$INITBOOT_PATCHED_MARKER" 2>/dev/null || true
    return 0
  fi

  log_msg "post-restore cleanup (need_wipe=$need_wipe)"
  wipe_ksu_userspace_keep_modules
  rm -f "$INITBOOT_PATCHED_MARKER" 2>/dev/null || true
}

# Resolve Manager-owned libksud.so and stage to a path this domain can exec.
# Exec from /data/misc/auroraos/ksud (avoids stale ksu_file labels under /data/adb).
# Still mirror to /data/adb/ksu/bin/ksud for Manager layout compatibility.
stage_manager_ksud() {
  pkg="$1"
  dest_misc="/data/misc/auroraos/ksud"
  dest="/data/adb/ksu/bin/ksud"
  mkdir -p /data/misc/auroraos /data/adb/ksu/bin 2>/dev/null || true
  found=""
  for lib in /data/app/*/"${pkg}"-*/lib/arm64/libksud.so \
             /data/app/*/*/"${pkg}"-*/lib/arm64/libksud.so \
             /data/app/"${pkg}"-*/lib/arm64/libksud.so; do
    if [ -f "$lib" ] && [ -r "$lib" ]; then
      found="$lib"
      break
    fi
  done
  if [ -z "$found" ]; then
    return 1
  fi
  if cp -f "$found" "$dest_misc" 2>/dev/null; then
    chmod 755 "$dest_misc" 2>/dev/null || true
    chcon u:object_r:system_data_file:s0 "$dest_misc" 2>/dev/null || true
    cp -f "$dest_misc" "$dest" 2>/dev/null || true
    chmod 755 "$dest" 2>/dev/null || true
    echo "$dest_misc"
    return 0
  fi
  if cp -f "$found" "$dest" 2>/dev/null; then
    chmod 755 "$dest" 2>/dev/null || true
    echo "$dest"
    return 0
  fi
  return 1
}

# Prefer misc staging; fall back to /data/adb or adb-pushed tmp.
find_data_ksud() {
  for p in /data/misc/auroraos/ksud /data/adb/ksu/bin/ksud /data/adb/ksud /data/local/tmp/ksud; do
    if [ -x "$p" ]; then echo "$p"; return 0; fi
  done
  return 1
}

CTX="$(cat /proc/self/attr/current 2>/dev/null | tr -d '\0')"
UID="$(id -u 2>/dev/null)"
ENFORCE_NOW="$(cat /sys/fs/selinux/enforce 2>/dev/null || echo '?')"
log_msg "=== aurora_ksu_grant start uid=$UID ctx=$CTX enforce=$ENFORCE_NOW path=$PATH ==="

ENABLED=$(getprop debug.aurora.ksu.grant_enabled)
[ -z "$ENABLED" ] && ENABLED=$(getprop persist.sys.aurora.ksu.grant_enabled)
[ -z "$ENABLED" ] && ENABLED=$(getprop persist.sys.plasma.ksu.grant_enabled)
[ -z "$ENABLED" ] && ENABLED="$(settings_get aurora_ksu_grant_enabled)"
[ -z "$ENABLED" ] && ENABLED="$(settings_get plasma_ksu_grant_enabled)"
[ -z "$ENABLED" ] && ENABLED=1
if [ "$ENABLED" = "0" ]; then
  log_msg "disabled by aurora_ksu_grant_enabled=0"
  set_status "disabled"
  exit 0
fi

# One-shots via setprop debug.aurora.ksu.grant.run <cmd>
RUN_ARG="$(getprop debug.aurora.ksu.grant.run)"
if [ "$RUN_ARG" = "clear_lockdown" ]; then
  log_msg "clear_lockdown one-shot"
  stop_ksu_lockdown_ui
  heal_sticky_app_suspend
  set_status "clear_lockdown_done"
  exit 0
fi
if [ "$RUN_ARG" = "freeze_test" ]; then
  allow="$(getprop persist.sys.aurora.ksu.manager_pkg)"
  [ -z "$allow" ] && allow="$(getprop sys.aurora.ksu.manager_pkg)"
  [ -z "$allow" ] && allow="com.sevenk.core"
  log_msg "freeze_test: lockdown kill window allow=$allow"
  # Always clear on exit so a soft-reboot race cannot leave lockdown stuck.
  trap 'stop_ksu_lockdown_ui; heal_sticky_app_suspend' EXIT
  start_ksu_lockdown_ui "$allow"
  sleep 3
  set_status "freeze_test_done"
  log_msg "=== freeze_test done ==="
  exit 0
fi

ensure_selinux_hide() {
  ksud_bin="$1"
  [ -n "$ksud_bin" ] && [ -x "$ksud_bin" ] || return 1
  if "$ksud_bin" feature set selinux_hide 1 2>/dev/null; then
    # SukiSU Nova ships avc_spoof (id 10003) in addition to selinux_hide.
    # It masks AVC audit render tsids; harmless to skip when unsupported.
    if "$ksud_bin" feature list 2>/dev/null | grep -q 'avc_spoof'; then
      "$ksud_bin" feature set avc_spoof 1 2>/dev/null && log_msg "avc_spoof enabled"
    fi
    "$ksud_bin" feature save 2>/dev/null || true
    log_msg "selinux_hide enabled+saved ($("$ksud_bin" feature check selinux_hide 2>/dev/null || echo unknown))"
    return 0
  fi
  log_msg "WARN: selinux_hide set failed (manager/ksud may lack feature)"
  return 1
}

# True kernel live probe. Do NOT trust leftover /data/adb/ksu/bin/busybox alone:
# that file survives cold boot after LKM is gone, and would skip late-load forever.
kernelsu_is_live() {
  # SukiSU often hides /sys/module/kernelsu (Hunter). ioctl version != 0 is the real probe.
  if [ -d /sys/module/kernelsu ] || [ -d /sys/module/sukisu ]; then
    return 0
  fi
  for k in /data/misc/auroraos/ksud /data/adb/ksu/bin/ksud /data/adb/ksud /data/local/tmp/ksud; do
    [ -x "$k" ] || continue
    ver="$("$k" debug version 2>/dev/null | tr -d '\r')"
    case "$ver" in
      *"Kernel Version: 0"*|*"Version: 0"*|"") continue ;;
      *"Kernel Version:"*) return 0 ;;
    esac
  done
  return 1
}

# Stamp / clear init_boot patch marker; maybe wipe stale userspace after restore.
sync_init_boot_patch_marker

# Already live: if the crowned Manager matches Settings, only refresh selinux_hide.
# If the user picked a different Manager, unload LKM then fall through to late-load
# with that Manager's libksud. Do not `ksud uninstall`. Do not soft-reboot on
# the matching already_loaded path (boot_completed would loop).
PREV_CROWNED=""
if kernelsu_is_live; then
  OLD_PERSIST="$(getprop persist.sys.aurora.ksu.manager_pkg)"
  PKG=$(detect_manager_pkg) || PKG=""
  CROWNED="$(read_crowned_pkg || true)"
  [ -z "$CROWNED" ] && CROWNED="$OLD_PERSIST"
  PREV_CROWNED="$CROWNED"
  if [ -n "$PKG" ]; then
    sync_manager_choice "$PKG"
  fi
  KSUD=""
  if [ -n "$PKG" ] && KSUD=$(stage_manager_ksud "$PKG"); then
    log_msg "using manager libksud for $PKG -> $KSUD"
  else
    KSUD=$(find_data_ksud) || KSUD=""
  fi
  if [ -z "$PKG" ] || [ "$PKG" = "$CROWNED" ]; then
    log_msg "kernelsu already loaded; manager=$PKG crowned=$CROWNED (no switch, no soft-reboot)"
    ensure_selinux_hide "$KSUD" || true
    # Heal sticky suspend only on the quiet already_loaded path — never before late-load.
    heal_sticky_app_suspend
    set_status "already_loaded"
    log_msg "=== aurora_ksu_grant done (already loaded) ==="
    exit 0
  fi
  log_msg "manager switch $CROWNED -> $PKG; unload LKM then late-load new Manager ksud"
  unload_kernelsu "$KSUD"
  if kernelsu_is_live; then
    log_msg "WARN: still live after unload; trying late-load anyway"
  else
    log_msg "LKM unloaded; proceeding to late-load $PKG"
  fi
fi
log_msg "kernelsu not live (ignore stale busybox); proceeding to late-load"

mkdir -p /data/adb/ksu/bin /data/adb/ksu/log /data/adb/ksu/lib \
  /data/adb/ksu/module_configs /data/adb/modules /data/adb/modules_update \
  /data/adb/post-fs-data.d 2>/dev/null || true

PKG=$(detect_manager_pkg) || PKG=""
if [ -z "$PKG" ]; then
  log_msg "ERROR: no KernelSU Manager selected (Settings → KernelSU 系统晚加载)"
  set_status "missing_manager"
  stop_ksu_lockdown_ui
  exit 0
fi
sync_manager_choice "$PKG"
# Show loading chrome + block other user apps BEFORE late-load.
start_ksu_lockdown_ui "$PKG"

# --- B: kallsyms ---
echo 0 > /proc/sys/kernel/kptr_restrict 2>/dev/null || true

KALLHEAD="$(head -c 32 /proc/kallsyms 2>/dev/null | tr '\n' ' ')"
if [ -z "$KALLHEAD" ] || [ "$KALLHEAD" = "0000000000000000 T " ] || echo "$KALLHEAD" | grep -q '^0\+ '; then
  if [ -z "$(head -c 1 /proc/kallsyms 2>/dev/null)" ]; then
    log_msg "ERROR: cannot read /proc/kallsyms (ctx=$CTX enforce=$ENFORCE_NOW)"
    set_status "need_permissive_ctx"
    stop_ksu_lockdown_ui
    exit 1
  fi
fi
log_msg "kallsyms readable head=$KALLHEAD"

case "$CTX" in
  *u:r:shell:s0*)
    if [ "$ENFORCE_NOW" != "0" ]; then
      log_msg "ERROR: still shell+enforcing; refuse late-load"
      set_status "need_permissive_ctx"
      stop_ksu_lockdown_ui
      exit 1
    fi
    ;;
esac

KMI=$(getprop persist.sys.aurora.ksu.kmi)
[ -z "$KMI" ] && KMI=android14-6.1

KSUD=""
if KSUD=$(stage_manager_ksud "$PKG"); then
  log_msg "using manager libksud for $PKG -> $KSUD"
else
  log_msg "WARN: no libksud.so in $PKG; trying /data/adb ksud (adb-copied)"
  KSUD=$(find_data_ksud) || {
    log_msg "ERROR: no ksud (install Manager with libksud, or adb push to /data/adb/ksu/bin/ksud)"
    set_status "missing_ksud"
    stop_ksu_lockdown_ui
    exit 0
  }
fi

log_msg "ksud=$KSUD manager_pkg=$PKG kmi=$KMI"

# --- C: load module ---
set_status "late_load_running"
rm -f /data/adb/ksu/bin/busybox /data/adb/ksu/bin/bootctl /data/adb/ksu/bin/resetprop 2>/dev/null || true
export RUST_LOG="${RUST_LOG:-info}"
"$KSUD" late-load --allow-shell --kmi "$KMI" --package-name "$PKG" > /data/adb/ksu/log/late-load.out 2>&1 \
  || log_msg "late-load parent exit rc=$? (daemon may still be running)"
log_msg "late-load out=$(tr '\n' '|' < /data/adb/ksu/log/late-load.out 2>/dev/null | cut -c1-800)"
if [ -s /data/adb/ksu/log/late-load.out ]; then
  while IFS= read -r line || [ -n "$line" ]; do
    log_only "ksud: $line"
  done < /data/adb/ksu/log/late-load.out
fi

LIVE=0
i=0
while [ "$i" -lt 60 ]; do
  if kernelsu_is_live; then
    LIVE=1
    log_msg "kernelsu live after late-load"
    break
  fi
  i=$((i + 1))
  sleep 0.5
done

if [ "$LIVE" != "1" ]; then
  set_status "late_load_fail"
  log_msg "late-load done but kernelsu not detectable after poll"
  if [ -n "${PREV_CROWNED:-}" ] && looks_like_pkg "$PREV_CROWNED"; then
    log_msg "restoring previous Manager $PREV_CROWNED after failed switch"
    if RESTORE_KSUD=$(stage_manager_ksud "$PREV_CROWNED"); then
      "$RESTORE_KSUD" late-load --allow-shell --kmi "$KMI" --package-name "$PREV_CROWNED" \
        >> /data/adb/ksu/log/late-load.out 2>&1 || true
      j=0
      while [ "$j" -lt 40 ]; do
        if kernelsu_is_live; then
          write_crowned_pkg "$PREV_CROWNED"
          log_msg "restored $PREV_CROWNED"
          break
        fi
        j=$((j + 1))
        sleep 0.5
      done
    fi
  fi
  stop_ksu_lockdown_ui
  exit 1
fi

set_status "module_live"
write_crowned_pkg "$PKG"
log_msg "kernelsu module live (crowned=$PKG)"

# Hunter KERNELSU_EXCLUSIVE_CONTEXT: sanitize /sys/fs/selinux for app UIDs.
ensure_selinux_hide "$KSUD" || true

# Settings/persist only — never trust debug.aurora.ksu.soft_reboot (boot used to force 0).
SOFT="$(settings_get aurora_ksu_soft_reboot)"
[ -z "$SOFT" ] && SOFT=$(getprop persist.sys.aurora.ksu.soft_reboot)
# Default ON: leave no app window that saw permissive/policy churn.
[ -z "$SOFT" ] && SOFT=1

if [ "$SOFT" = "1" ]; then
  set_status "soft_reboot_pending"
  # Unsuspend first (persist across soft-reboot), keep loading chrome until restart.
  clear_ksu_lockdown
  sleep 1
  setprop sys.aurora.ksu.loading 0 2>/dev/null || true
  log_msg "soft-reboot after late-load"
  if "$KSUD" soft-reboot; then
    set_status "soft_reboot_ok"
  else
    setprop ctl.restart zygote 2>/dev/null || { stop; start; }
    set_status "soft_reboot_fallback"
  fi
else
  stop_ksu_lockdown_ui
  set_status "done_no_soft_reboot"
fi

log_msg "=== aurora_ksu_grant done ==="
exit 0
