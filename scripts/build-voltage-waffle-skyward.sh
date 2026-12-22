#!/usr/bin/env bash
# Build VoltageOS 6.4 (Android 17) for OnePlus 12 (waffle) with AuroraLynx
# recovery and produce a new OTA. Runs under an independent systemd unit.
#
# This wrapper:
#   1. verifies the voltage_waffle product + keybox sources,
#   2. applies the AuroraLynx/Skyward Android build patches (rebased for the
#      current VoltageOS build/make baseline),
#   3. builds the Skyward recovery overlay with cargo-ndk,
#   4. runs `m bacon -j<JOBS>` with AURORA_SKYWARD_OVERLAY so the recovery
#      image and OTA carry AuroraLynx.
#
# Environment: JOBS (default 12), VARIANT (default user), TARGET (bacon),
#   AURORA_SKYWARD_DEVICE_OVERRIDE (default 1, uses waffle.toml/waffle.rc)
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SRC="${SOURCE_DIR:-$ROOT/source-voltageos}"
JOBS="${JOBS:-12}"
VARIANT="${VARIANT:-user}"
TARGET="${TARGET:-bacon}"
TAG="${TAG:-$(date +%Y%m%d-%H%M%S)}"
LOG="${LOG:-$ROOT/logs/voltage-waffle-skyward-$VARIANT-$TAG.log}"
EXITFILE="${LOG%.log}.exit"

mkdir -p "$ROOT/logs"
exec > >(tee -a "$LOG") 2>&1
echo "[waffle-skyward] $(date -Is) product=voltage_waffle-cp2a-$VARIANT target=$TARGET jobs=$JOBS -> $LOG"

if pgrep -f 'soong_ui.bash|build/soong/bin/ninja|build/soong/bin/m ' >/dev/null 2>&1; then
  echo "[waffle-skyward] another build process is running; abort" >&2
  exit 3
fi

echo "[waffle-skyward] swap:"; swapon --show || true
free -h || true

if ! bash "$ROOT/scripts/ensure-keybox-sources.sh" "$SRC"; then
  echo "[waffle-skyward] keybox source check failed" >&2
  echo 2 > "$EXITFILE"; exit 2
fi

if ! bash "$ROOT/scripts/apply-voltage-waffle.sh"; then
  echo "[waffle-skyward] voltage_waffle product setup failed" >&2
  echo 2 > "$EXITFILE"; exit 2
fi

# The Skyward build fetches/builds Rust sources and may need the workspace proxy.
# shellcheck source=proxy-env.sh
source "$ROOT/scripts/proxy-env.sh" 2>/dev/null || true

export AURORA_SKYWARD_JOBS="$JOBS"
export AURORA_SKYWARD_DEVICE_OVERRIDE="${AURORA_SKYWARD_DEVICE_OVERRIDE:-1}"

echo "[waffle-skyward] $(date -Is) starting AuroraLynx build (device override=$AURORA_SKYWARD_DEVICE_OVERRIDE)"
set +e
bash "$ROOT/scripts/build-aurora-skyward.sh" "$SRC" "voltage_waffle-cp2a-$VARIANT" "$TARGET"
rc=$?
set -e
echo "[waffle-skyward] $(date -Is) build exit=$rc"
echo "$rc" > "$EXITFILE"
exit "$rc"
