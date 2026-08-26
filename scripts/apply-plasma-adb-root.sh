#!/usr/bin/env bash
# user 构建上允许已授权主机 adb root（persist.sys.adb.root_ok）。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
# shellcheck source=load-plasma-patch-toggles.sh
source "$ROOT/scripts/load-plasma-patch-toggles.sh"

if ! patch_enabled PLASMA_ADB_ROOT; then
  echo "[adb-root] OFF PLASMA_ADB_ROOT (skip)"
  exit 0
fi

ADB_DAEMON=""
for cand in \
  "$SOURCE_DIR/packages/modules/adb/daemon" \
  "$SOURCE_DIR/system/core/adb/daemon"; do
  if [[ -f "$cand/restart_service.cpp" ]]; then
    ADB_DAEMON="$cand"
    break
  fi
done
if [[ -z "$ADB_DAEMON" ]]; then
  echo "[adb-root] WARN: adbd daemon sources not found" >&2
  exit 0
fi

python3 "$ROOT/vendor/plasmaos/adb/patches/patch_adbd_user_root.py" "$ADB_DAEMON"

# Product default: allow adb root once USB debugging is on; do not enable adb_enabled.
MK="$SOURCE_DIR/device/nubia/cerro/voltage_cerro.mk"
TRUTH="$ROOT/devices/nubia/cerro/voltage_cerro.mk"
ensure_prop() {
  local mk="$1"
  [[ -f "$mk" ]] || return 0
  if grep -q 'persist.sys.adb.root_ok' "$mk"; then
    return 0
  fi
  printf '\nPRODUCT_PROPERTY_OVERRIDES += \\\n    persist.sys.adb.root_ok=1\n' >> "$mk"
  echo "[adb-root] appended persist.sys.adb.root_ok to $(basename "$mk")"
}
ensure_prop "$MK"
ensure_prop "$TRUTH"

echo "[adb-root] done (PlasmaOS: user adb root)"
