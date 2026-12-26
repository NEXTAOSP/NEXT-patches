#!/system/bin/sh
# NEXTAOSP: KernelSU early-load at post-fs-data (before zygote-start).
# Option 1 design: no hot-switch, no unload, no soft-reboot, no loading UI lockdown.
# - `stage`: find the selected Manager's ksud (libksud.so, libsud.so, or the
#            randomized lib*.so used by SukiSU Nova), copy it to
#            /data/misc/auroraos/ksud for the next cold boot (no late-load,
#            no reboot), and record /data/misc/auroraos/staged_pkg.
# - `clear`: remove staged ksud so next boot skips early-load until re-staged.
# - `early`: run synchronously in `on post-fs-data` using only persisted files/props.
export PATH="/system/bin:/system_ext/bin:/product/bin:/vendor/bin:${PATH:-}"

MODE="${1:-early}"
STATE_DIR="/data/misc/auroraos"
STAGED_KSUD="${STATE_DIR}/ksud"
MANAGER_FILE="${STATE_DIR}/manager_pkg"
CROWNED_FILE="/data/adb/ksu/aurora_crowned_pkg"
INITBOOT_PATCHED_MARKER="${STATE_DIR}/ksu_initboot_patched"
STAGED_PKG_FILE="${STATE_DIR}/staged_pkg"
MANAGER_LIB_FILE="${STATE_DIR}/manager_lib"

set_status() {
  s="$1"
  setprop sys.aurora.ksu.grant.status "$s" 2>/dev/null || true
  setprop debug.aurora.ksu.grant.status "$s" 2>/dev/null || true
  log -t aurora_ksu_grant -p i "mode=$MODE status=$s" 2>/dev/null || true
}

log_msg() {
  log -t aurora_ksu_grant -p i "$1" 2>/dev/null || true
}

looks_like_pkg() {
  case "$1" in
    *[!a-zA-Z0-9._]*|"") return 1 ;;
    *.*) return 0 ;;
    *) return 1 ;;
  esac
}

detect_kmi() {
  kmi="$(getprop persist.sys.aurora.ksu.kmi)"
  if [ -n "$kmi" ]; then
    echo "$kmi"
    return 0
  fi
  rel="$(uname -r 2>/dev/null || true)"
  # e.g. 6.1.75-android14-11-... -> android14-6.1
  case "$rel" in
    *android16*) ver="$(printf '%s' "$rel" | sed -n 's/^\([0-9]\+\.[0-9]\+\).*/\1/p')"; [ -n "$ver" ] && { echo "android16-${ver}"; return 0; } ;;
    *android15*) ver="$(printf '%s' "$rel" | sed -n 's/^\([0-9]\+\.[0-9]\+\).*/\1/p')"; [ -n "$ver" ] && { echo "android15-${ver}"; return 0; } ;;
    *android14*) ver="$(printf '%s' "$rel" | sed -n 's/^\([0-9]\+\.[0-9]\+\).*/\1/p')"; [ -n "$ver" ] && { echo "android14-${ver}"; return 0; } ;;
    *android13*) ver="$(printf '%s' "$rel" | sed -n 's/^\([0-9]\+\.[0-9]\+\).*/\1/p')"; [ -n "$ver" ] && { echo "android13-${ver}"; return 0; } ;;
    *android12*) ver="$(printf '%s' "$rel" | sed -n 's/^\([0-9]\+\.[0-9]\+\).*/\1/p')"; [ -n "$ver" ] && { echo "android12-${ver}"; return 0; } ;;
  esac
  echo "android14-6.1"
}

manager_family() {
  case "$1" in
    com.resukisu.resukisu*|org.bakasu.bakasu*) echo resukisu ;;
    com.sukisu.nova*) echo nova ;;
    com.sukisu.ultra*) echo suki ;;
    me.yuki.fina*) echo finasu ;;
    me.weishu.kernelsu*) echo kernelsu ;;
    com.kowx712.supermanager*) echo supermanager ;;
    *) echo "" ;;
  esac
}

# Identify which manager a staged ksud belongs to from strings embedded in the
# binary. This catches a stale loader left by an older build, where no
# staged_pkg record exists yet.
staged_ksud_family() {
  local f
  f="$STAGED_KSUD"
  [ -r "$f" ] || return 1
  if grep -q 'me.yuki.fina' "$f" 2>/dev/null; then echo finasu; return 0; fi
  if grep -q 'com.sukisu.nova' "$f" 2>/dev/null; then echo nova; return 0; fi
  if grep -q 'com.kowx712.supermanager' "$f" 2>/dev/null; then echo supermanager; return 0; fi
  if grep -q 'org.bakasu.bakasu' "$f" 2>/dev/null; then echo resukisu; return 0; fi
  if grep -q 'com.resukisu.resukisu' "$f" 2>/dev/null; then echo resukisu; return 0; fi
  if grep -q 'com.sukisu.ultra' "$f" 2>/dev/null; then echo suki; return 0; fi
  if grep -q 'me.weishu.kernelsu' "$f" 2>/dev/null; then echo kernelsu; return 0; fi
  return 1
}

read_manager_pkg() {
  for f in \
    "$MANAGER_FILE" \
    /data/system/users/0/aurora_ksu_manager_pkg \
    /data/system/aurora_ksu_manager_pkg \
    /data/adb/ksu/aurora_manager_pkg; do
    [ -f "$f" ] || continue
    v="$(tr -d ' \t\r\n' < "$f" 2>/dev/null || true)"
    if looks_like_pkg "$v"; then
      echo "$v"
      return 0
    fi
  done
  for p in \
    "$(getprop persist.sys.aurora.ksu.manager_pkg)" \
    "$(getprop sys.aurora.ksu.manager_pkg)"; do
    if looks_like_pkg "$p"; then
      echo "$p"
      return 0
    fi
  done
  return 1
}

state_value() {
  tr -d ' \t\r\n' < "$1" 2>/dev/null || true
}

# Find the manager's ksud in one native library directory.
# - libksud.so: KernelSU/ReSukiSU/FinaSU official layout
# - libsud.so:  repacked FinaSU layout seen in the wild
# - randomized lib*.so: SukiSU Nova v3+ renames ksud per build. Identify it by
#   the ksud source marker instead of the file name, then fall back to the
#   largest native library (the daemon is multi-MB; JNI bridges are small).
find_ksud_in_dir() {
  local d n f sz best best_sz
  d="$1"
  [ -d "$d" ] || return 1
  for n in libksud.so libsud.so; do
    if [ -f "$d/$n" ] && [ -r "$d/$n" ]; then
      printf '%s\n' "$d/$n"
      return 0
    fi
  done
  for f in "$d"/lib*.so; do
    [ -f "$f" ] && [ -r "$f" ] || continue
    sz="$(wc -c < "$f" 2>/dev/null || echo 0)"
    [ "${sz:-0}" -ge 1000000 ] 2>/dev/null || continue
    if grep -q 'userspace/ksud/src' "$f" 2>/dev/null; then
      printf '%s\n' "$f"
      return 0
    fi
  done
  best=""
  best_sz=0
  for f in "$d"/lib*.so; do
    [ -f "$f" ] && [ -r "$f" ] || continue
    sz="$(wc -c < "$f" 2>/dev/null || echo 0)"
    [ "${sz:-0}" -ge 1000000 ] 2>/dev/null || continue
    if [ "$sz" -gt "$best_sz" ]; then
      best="$f"
      best_sz="$sz"
    fi
  done
  [ -n "$best" ] || return 1
  printf '%s\n' "$best"
}

# Prefer the exact native library directory written by the UI when the manager
# was selected. This keeps app updates / stale /data/app-* directories from
# staging an older manager build. Fall back to the newest matching install.
find_manager_ksud() {
  local pkg d f best best_dir libdir
  pkg="$1"
  libdir="$(state_value "$MANAGER_LIB_FILE")"
  case "$libdir" in
    /data/app/*)
      if [ -d "$libdir" ]; then
        f="$(find_ksud_in_dir "$libdir" 2>/dev/null)" || f=""
        if [ -n "$f" ]; then
          printf '%s\n' "$f"
          return 0
        fi
      fi
      ;;
  esac
  best=""
  best_dir=""
  for d in /data/app/*/"${pkg}"-* /data/app/*/*/"${pkg}"-* /data/app/"${pkg}"-*; do
    [ -d "$d" ] || continue
    d="$d/lib/arm64"
    [ -d "$d" ] || continue
    f="$(find_ksud_in_dir "$d" 2>/dev/null)" || f=""
    [ -n "$f" ] || continue
    if [ -z "$best" ] || [ "$d" -nt "$best_dir" ]; then
      best="$f"
      best_dir="$d"
    fi
  done
  [ -n "$best" ] || return 1
  printf '%s\n' "$best"
}

stage_manager_ksud() {
  local pkg dest found
  pkg="$1"
  dest="/data/adb/ksu/bin/ksud"
  mkdir -p "$STATE_DIR" /data/adb/ksu/bin 2>/dev/null || true
  chmod 777 "$STATE_DIR" 2>/dev/null || true
  rm -f "$STAGED_PKG_FILE" 2>/dev/null || true
  found="$(find_manager_ksud "$pkg" 2>/dev/null)" || found=""
  if [ -z "$found" ]; then
    return 1
  fi
  log_msg "staging $pkg from $found"
  if cp -f "$found" "$STAGED_KSUD" 2>/dev/null; then
    chmod 755 "$STAGED_KSUD" 2>/dev/null || true
    chcon u:object_r:system_data_file:s0 "$STAGED_KSUD" 2>/dev/null || true
    cp -f "$STAGED_KSUD" "$dest" 2>/dev/null || true
    chmod 755 "$dest" 2>/dev/null || true
    printf '%s\n' "$pkg" > "$MANAGER_FILE" 2>/dev/null || true
    chmod 644 "$MANAGER_FILE" 2>/dev/null || true
    printf '%s\n' "$pkg" > "$STAGED_PKG_FILE" 2>/dev/null || true
    chmod 644 "$STAGED_PKG_FILE" 2>/dev/null || true
    setprop persist.sys.aurora.ksu.manager_pkg "$pkg" 2>/dev/null || true
    setprop sys.aurora.ksu.manager_pkg "$pkg" 2>/dev/null || true
    return 0
  fi
  return 1
}

kernelsu_is_live() {
  if [ -d /sys/module/kernelsu ] || [ -d /sys/module/sukisu ]; then
    return 0
  fi
  for k in "$STAGED_KSUD" /data/adb/ksu/bin/ksud /data/adb/ksud; do
    [ -x "$k" ] || continue
    ver="$(timeout 3 "$k" debug version 2>/dev/null | tr -d '\r' || true)"
    case "$ver" in
      *"Kernel Version: 0"*|*"Version: 0"*|"") continue ;;
      *"Kernel Version:"*) return 0 ;;
    esac
  done
  return 1
}

ensure_selinux_hide() {
  ksud_bin="$1"
  [ -n "$ksud_bin" ] && [ -x "$ksud_bin" ] || return 1
  if timeout 5 "$ksud_bin" feature set selinux_hide 1 2>/dev/null; then
    if timeout 3 "$ksud_bin" feature list 2>/dev/null | grep -q 'avc_spoof'; then
      timeout 3 "$ksud_bin" feature set avc_spoof 1 2>/dev/null && log_msg "avc_spoof enabled"
    fi
    timeout 5 "$ksud_bin" feature save 2>/dev/null || true
    log_msg "selinux_hide enabled+saved"
    return 0
  fi
  log_msg "WARN: selinux_hide set failed (manager/ksud may lack feature)"
  return 1
}

current_boot_slot_devs() {
  suf="$(getprop ro.boot.slot_suffix)"
  case "$suf" in
    _a) echo "/dev/block/by-name/init_boot_a /dev/block/by-name/boot_a" ;;
    _b) echo "/dev/block/by-name/init_boot_b /dev/block/by-name/boot_b" ;;
    *) echo "/dev/block/by-name/init_boot /dev/block/by-name/boot" ;;
  esac
}

init_boot_is_ksu_patched() {
  for dev in $(current_boot_slot_devs); do
    [ -e "$dev" ] || continue
    if timeout 5 grep -a -F -q -e 'sevenk.ko' -e 'kernelsu.ko' -e '7kimisupatched_' "$dev" 2>/dev/null; then
      return 0
    fi
  done
  return 1
}

sync_init_boot_patch_marker() {
  mkdir -p "$STATE_DIR" 2>/dev/null || true
  if init_boot_is_ksu_patched; then
    date -u +%Y-%m-%dT%H:%M:%SZ > "$INITBOOT_PATCHED_MARKER" 2>/dev/null \
      || echo 1 > "$INITBOOT_PATCHED_MARKER" 2>/dev/null || true
    chmod 644 "$INITBOOT_PATCHED_MARKER" 2>/dev/null || true
    return 0
  fi
  if [ -f "$INITBOOT_PATCHED_MARKER" ] || [ -L /data/adb/ksu ]; then
    if kernelsu_is_live; then
      rm -f "$INITBOOT_PATCHED_MARKER" 2>/dev/null || true
      return 0
    fi
    log_msg "post-restore cleanup (keep /data/adb/modules)"
    [ -L /data/adb/ksu ] && rm -f /data/adb/ksu 2>/dev/null || true
    rm -rf /data/adb/ksu /data/adb/ksud 2>/dev/null || true
    mkdir -p /data/adb/ksu/bin /data/adb/ksu/log /data/adb/ksu/lib \
      /data/adb/ksu/module_configs 2>/dev/null || true
    rm -f "$INITBOOT_PATCHED_MARKER" 2>/dev/null || true
  fi
}

if [ "$MODE" = "clear" ]; then
  rm -f "$STAGED_KSUD" "$STAGED_PKG_FILE" 2>/dev/null || true
  set_status "cleared_next_boot"
  exit 0
fi

if [ "$MODE" = "stage" ]; then
  PKG="$(read_manager_pkg)" || PKG=""
  if [ -z "$PKG" ]; then
    set_status "missing_manager"
    exit 0
  fi
  if stage_manager_ksud "$PKG"; then
    log_msg "staged ksud for $PKG (effective on next cold boot)"
    set_status "staged_ready_reboot"
    exit 0
  fi
  # Do not leave the previous manager's loader staged: the next boot would
  # load it with the newly selected package name and the selected manager
  # would never become the manager. Skip early-load until a manager is staged.
  rm -f "$STAGED_KSUD" "$STAGED_PKG_FILE" 2>/dev/null || true
  log_msg "ERROR: ksud not found for $PKG; cleared staged loader"
  set_status "missing_ksud"
  exit 0
fi

# --- MODE=early (on post-fs-data, BEFORE zygote-start) ---
ENABLED="$(getprop persist.sys.aurora.ksu.grant_enabled)"
[ -z "$ENABLED" ] && ENABLED=1
if [ "$ENABLED" = "0" ]; then
  set_status "disabled"
  exit 0
fi

sync_init_boot_patch_marker

if kernelsu_is_live; then
  log_msg "kernelsu already live at post-fs-data"
  [ -x "$STAGED_KSUD" ] && ensure_selinux_hide "$STAGED_KSUD" || true
  set_status "already_loaded"
  exit 0
fi

PKG="$(read_manager_pkg)" || PKG=""
if [ -z "$PKG" ] || [ ! -x "$STAGED_KSUD" ]; then
  log_msg "early-load skipped: manager_pkg='$PKG' staged_ksud_ok=$([ -x "$STAGED_KSUD" ] && echo 1 || echo 0)"
  set_status "not_staged"
  exit 0
fi

STAGED_PKG="$(state_value "$STAGED_PKG_FILE")"
if [ -n "$STAGED_PKG" ] && [ "$STAGED_PKG" != "$PKG" ]; then
  log_msg "ERROR: staged ksud belongs to '$STAGED_PKG' but manager_pkg is '$PKG'; refusing mismatched loader"
  set_status "stale_staged"
  exit 0
fi

if [ -z "$STAGED_PKG" ]; then
  SEL_FAMILY="$(manager_family "$PKG")"
  if [ -n "$SEL_FAMILY" ]; then
    STAGED_FAMILY="$(staged_ksud_family 2>/dev/null)" || STAGED_FAMILY=""
    if [ -n "$STAGED_FAMILY" ] && [ "$STAGED_FAMILY" != "$SEL_FAMILY" ]; then
      log_msg "ERROR: staged ksud is $STAGED_FAMILY but selected manager is $SEL_FAMILY; refusing mismatched loader"
      set_status "stale_staged"
      exit 0
    fi
  fi
fi

echo 0 > /proc/sys/kernel/kptr_restrict 2>/dev/null || true
if [ -z "$(head -c 1 /proc/kallsyms 2>/dev/null)" ]; then
  log_msg "ERROR: /proc/kallsyms unreadable in early-load"
  set_status "need_permissive_ctx"
  exit 0
fi

KMI="$(detect_kmi)"
mkdir -p /data/adb/ksu/bin /data/adb/ksu/log /data/adb/ksu/lib \
  /data/adb/ksu/module_configs /data/adb/modules /data/adb/modules_update \
  /data/adb/post-fs-data.d 2>/dev/null || true
rm -f /data/adb/ksu/bin/busybox /data/adb/ksu/bin/bootctl /data/adb/ksu/bin/resetprop 2>/dev/null || true

set_status "early_load_running"
log_msg "early late-load start: pkg=$PKG staged_pkg=${STAGED_PKG:-unknown} kmi=$KMI ksud=$STAGED_KSUD"
export RUST_LOG="${RUST_LOG:-info}"
timeout 25 "$STAGED_KSUD" late-load --allow-shell --kmi "$KMI" --package-name "$PKG" \
  > /data/adb/ksu/log/late-load.out 2>&1 \
  || log_msg "early late-load rc=$?"

LIVE=0
i=0
while [ "$i" -lt 20 ]; do
  if kernelsu_is_live; then
    LIVE=1
    break
  fi
  i=$((i + 1))
  sleep 0.5
done

if [ "$LIVE" != "1" ]; then
  log_msg "ERROR: kernelsu not live after early late-load"
  set_status "late_load_fail"
  exit 0
fi

mkdir -p /data/adb/ksu 2>/dev/null || true
printf '%s\n' "$PKG" > "$CROWNED_FILE" 2>/dev/null || true
ensure_selinux_hide "$STAGED_KSUD" || true
set_status "early_module_live"
log_msg "early-load ok (crowned=$PKG, no soft-reboot)"
exit 0
