#!/usr/bin/env bash
# user 构建默认跳过 adb root（防风控检测），仅在显式 AURORA_FORCE_USER_ADB_ROOT=1 时注入。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
# shellcheck source=load-aurora-patch-toggles.sh
source "$ROOT/scripts/load-aurora-patch-toggles.sh"

if ! patch_enabled AURORA_ADB_ROOT; then
  echo "[adb-root] OFF AURORA_ADB_ROOT (skip)"
  exit 0
fi

BUILD_VARIANT="${TARGET_BUILD_VARIANT:-${AURORA_BUILD_VARIANT:-user}}"
if [[ "$BUILD_VARIANT" == "user" && "${AURORA_FORCE_USER_ADB_ROOT:-0}" != "1" ]]; then
  echo "[adb-root] SKIP on user build (set AURORA_FORCE_USER_ADB_ROOT=1 to force)"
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

python3 "$ROOT/vendor/auroraos/adb/patches/patch_adbd_user_root.py" "$ADB_DAEMON"
python3 "$ROOT/vendor/auroraos/adb/patches/patch_recovery_usb_wait.py" "$SOURCE_DIR"

# Do NOT bake persist.sys.adb.root_ok=1 into default.prop / build.prop.
# Settings default-on + init/SystemUI write persist at runtime (libc hide for apps).
strip_root_ok() {
  local mk="$1"
  [[ -f "$mk" ]] || return 0
  python3 - "$mk" <<'PY'
from pathlib import Path
import re
import sys
p = Path(sys.argv[1])
text = p.read_text(encoding="utf-8")
new = re.sub(r"^[ \t]*persist\.sys\.adb\.root_ok=1[ \t]*\\?[ \t]*\n", "", text, flags=re.M)
if new != text:
    p.write_text(new, encoding="utf-8")
    print(f"[adb-root] stripped persist.sys.adb.root_ok from {p.name}")
else:
    print(f"[adb-root] no persist.sys.adb.root_ok in {p.name}")
PY
}
strip_root_ok "$SOURCE_DIR/device/nubia/cerro/voltage_cerro.mk"
strip_root_ok "$ROOT/devices/nubia/cerro/voltage_cerro.mk"

echo "[adb-root] done (AuroraOS: variant=${BUILD_VARIANT} adb root)"
