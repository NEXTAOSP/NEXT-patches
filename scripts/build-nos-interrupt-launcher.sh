#!/usr/bin/env bash
# Build aurora_nothing_Launcher3QuickStep without replacing the product launcher.
# Never touches packages/apps/Launcher3. SYNC_ONLY apply; unapply on EXIT (not SIGKILL).
# Respects Alphadroid guard: waits until /tmp/plasma-build-owner.lock is free.
# OUT_DIR must be relative (e.g. out). Prefer launching via:
#   systemd-run --user --unit=plasma-nothing-launcher-build ...
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
LOCK="${AURORA_BUILD_OWNER_LOCK:-/tmp/plasma-build-owner.lock}"
LOG="${LOG:-/tmp/plasma-nothing-launcher-build.log}"
MAX_WAIT_SEC="${MAX_WAIT_SEC:-21600}"
OUT_DIR_REL="${OUT_DIR_REL:-out}"

echo "[nothing-interrupt-build] SOURCE_DIR=$SOURCE_DIR"

alphadroid_busy() {
  if [[ -f "$LOCK" ]] && grep -q alphadroid-bacon "$LOCK" 2>/dev/null; then
    return 0
  fi
  pgrep -f 'scripts/guard-alphadroid-bacon\.sh' >/dev/null 2>&1 && return 0
  pgrep -f '/bin/bash .*/build/soong/bin/m bacon' >/dev/null 2>&1 && return 0
  return 1
}

soong_busy() { pgrep -x soong_build >/dev/null 2>&1; }

wait_for_tree_idle() {
  local waited=0
  while alphadroid_busy || soong_busy || [[ -f "$SOURCE_DIR/out/.lock" ]]; do
    if (( waited >= MAX_WAIT_SEC )); then
      echo "[nothing-interrupt-build] timeout waiting for Alphadroid/soong" >&2
      exit 1
    fi
    echo "[nothing-interrupt-build] waiting for Alphadroid/soong idle (${waited}s) lock=$(cat "$LOCK" 2>/dev/null | head -c 80)"
    sleep 60
    waited=$((waited + 60))
  done
}

seed_siso_config() {
  local out_abs="$1"
  local out_rel="$2"
  mkdir -p "$out_abs/siso_config"
  ln -sfn "$SOURCE_DIR/build/soong/siso_config" "$out_abs/siso_config/main"
  cat >"$out_abs/siso_config/main.star" <<EOF
load("@builtin//struct.star", "module")
load("main/main.star", "main")
imports = [main]
def init(ctx):
    vars = module(
        "config",
        JAVA_HOME = "$SOURCE_DIR/prebuilts/jdk/jdk21/linux-x86",
        OUT_DIR = "$out_rel",
        RBE_container_image = "docker://gcr.io/androidbuild-re-dockerimage/android-build-remoteexec-image@sha256:1eb7f64b9e17102b970bd7a1af7daaebdb01c3fb777715899ef462d6c6d01a45",
        RELEASE_BUILD_CLANG_VERSION = "clang-r584948b",
        use_rbe = False,
        use_reclient = False,
    )

    return main.generate(ctx, vars, imports)
EOF
}

wait_for_tree_idle

export OUT_DIR="$OUT_DIR_REL"
OUT_ABS="$SOURCE_DIR/$OUT_DIR_REL"
echo "[nothing-interrupt-build] OUT_DIR=$OUT_DIR"
seed_siso_config "$OUT_ABS" "$OUT_DIR_REL"
rm -f "$OUT_ABS/.lock"
test -f "$OUT_ABS/siso_config/main.star"

echo "nothing-interrupt $(date -Iseconds) pid=$$ out=$OUT_DIR" >"$LOCK"
cleanup() {
  local ec=$?
  rm -f "$LOCK"
  SOURCE_DIR="$SOURCE_DIR" bash "$ROOT/scripts/unapply-aurora-nothing-interrupt-anim.sh" || true
  exit "$ec"
}
trap cleanup EXIT INT TERM

SOURCE_DIR="$SOURCE_DIR" SYNC_ONLY=1 \
  bash "$ROOT/scripts/apply-aurora-nothing-interrupt-anim.sh"

if [[ -f "$ROOT/devices/nubia/cerro/aurora_gapps_reserved.mk" ]]; then
  cp "$ROOT/devices/nubia/cerro/aurora_gapps_reserved.mk" \
    "$SOURCE_DIR/device/nubia/cerro/aurora_gapps_reserved.mk"
fi
SOURCE_DIR="$SOURCE_DIR" bash "$ROOT/scripts/apply-aurora-aconfig-package-fix.sh" || true

cd "$SOURCE_DIR"
export USE_CCACHE="${USE_CCACHE:-1}"
set +e
# shellcheck disable=SC1091
source build/envsetup.sh >/tmp/pnl-env.log 2>&1
lunch voltage_cerro-cp2a-user >/tmp/pnl-lunch.log 2>&1
set -e

waited=0
while true; do
  avail=$(awk '/MemAvailable/{print $2}' /proc/meminfo)
  if (( avail >= 10000000 )); then
    break
  fi
  if (( waited >= MAX_WAIT_SEC )); then
    echo "[nothing-interrupt-build] timeout: need 10GB MemAvailable" >&2
    exit 1
  fi
  echo "[nothing-interrupt-build] waiting for memory avail=${avail}kB"
  sleep 45
  waited=$((waited + 45))
done

# Re-check Alphadroid did not start while we waited for RAM.
if alphadroid_busy; then
  echo "[nothing-interrupt-build] Alphadroid started while waiting; aborting to avoid guard SIGKILL" >&2
  exit 75
fi

echo "[nothing-interrupt-build] mka aurora_nothing_Launcher3QuickStep -> $LOG"
mka aurora_nothing_Launcher3QuickStep -j4 2>&1 | tee "$LOG"
rc=${PIPESTATUS[0]}
echo "[nothing-interrupt-build] BUILD_EXIT=$rc"
if [[ "$rc" -eq 0 ]]; then
  apk=$(find "$OUT_ABS/target/product" -name '*Launcher3QuickStep*.apk' 2>/dev/null | head -3 || true)
  echo "[nothing-interrupt-build] apk candidates:"
  echo "$apk"
fi
exit "$rc"
