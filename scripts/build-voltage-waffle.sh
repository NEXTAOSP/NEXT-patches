#!/usr/bin/env bash
# Build the VoltageOS 6.4 (Android 17) OTA for OnePlus 12 (waffle).
#
# Intended to be launched by systemd-run --user (independent cgroup) so the
# build survives the agent session. -j12 with unlimited memory/swap (no
# MemorySwapMax cap); requires the 80G disk swapfile to be active.
#
# Usage:
#   systemd-run --user --unit=waffle-ota --collect \
#     -p MemoryMax=infinity -p MemorySwapMax=infinity -p KillMode=none \
#     -p OOMPolicy=continue -p Nice=10 \
#     --setenv=GOGC=20 --setenv=GOMEMLIMIT=14GiB \
#     bash /data/AuroraAOSP/scripts/build-voltage-waffle.sh
#
# Environment: JOBS (default 12), VARIANT (default user), TAG (log suffix)
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SRC="${SOURCE_DIR:-$ROOT/source-voltageos}"
JOBS="${JOBS:-12}"
VARIANT="${VARIANT:-user}"
PRODUCT="voltage_waffle"
LUNCH="$PRODUCT-cp2a-$VARIANT"
TAG="${TAG:-$(date +%Y%m%d-%H%M%S)}"
LOG="${LOG:-$ROOT/logs/voltage-waffle-$VARIANT-$TAG.log}"
EXITFILE="${LOG%.log}.exit"

mkdir -p "$ROOT/logs"
exec > >(tee -a "$LOG") 2>&1
echo "[waffle-build] $(date -Is) lunch=$LUNCH jobs=$JOBS -> $LOG"

# Refuse to run while another Soong build is active (out/.lock is not a lockfile we can delete).
if pgrep -f 'soong_ui.bash|build/soong/bin/ninja|build/soong/bin/m ' >/dev/null 2>&1; then
  echo "[waffle-build] another build process is running; abort" >&2
  exit 3
fi

echo "[waffle-build] swap:"; swapon --show || true
free -h || true

if ! bash "$ROOT/scripts/ensure-keybox-sources.sh" "$SRC"; then
  echo "[waffle-build] keybox source check failed" >&2
  echo 2 > "$EXITFILE"; exit 2
fi

if ! bash "$ROOT/scripts/apply-voltage-waffle.sh"; then
  echo "[waffle-build] voltage_waffle product setup failed" >&2
  echo 2 > "$EXITFILE"; exit 2
fi

cd "$SRC" || { echo 2 > "$EXITFILE"; exit 2; }
export LC_ALL=C
export _JAVA_OPTIONS="${_JAVA_OPTIONS:--Xmx8g}"
export GOGC="${GOGC:-20}"
export GOMEMLIMIT="${GOMEMLIMIT:-14GiB}"

# envsetup may return nonzero because ccache is absent; do not let set -e kill it.
set +e
source build/envsetup.sh
lunch "$LUNCH"
rc=$?
if [ $rc -ne 0 ]; then
  echo "[waffle-build] lunch $LUNCH failed (rc=$rc)" >&2
  echo "$rc" > "$EXITFILE"; exit "$rc"
fi
set -e

echo "[waffle-build] $(date -Is) starting mka bacon -j$JOBS"
set +e
mka bacon -j"$JOBS"
rc=$?
set -e
echo "[waffle-build] $(date -Is) mka bacon exit=$rc"
echo "$rc" > "$EXITFILE"
exit "$rc"
