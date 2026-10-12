#!/usr/bin/env bash
# Initialize VoltageOS Android 17 source under AuroraAOSP/source-voltage/
# Manifest: https://github.com/VoltageOS/manifest -b 17 (default: android-17.0.0_r1)
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=proxy-env.sh
source "$ROOT/scripts/proxy-env.sh"
export PATH="$HOME/bin:$PATH"

SOURCE_DIR="${SOURCE_DIR:-$ROOT/source-voltage}"
MANIFEST_URL="${MANIFEST_URL:-https://github.com/VoltageOS/manifest.git}"
MANIFEST_BRANCH="${MANIFEST_BRANCH:-17}"
JOBS="${JOBS:-8}"

if ! command -v repo >/dev/null 2>&1; then
  bash "$ROOT/scripts/install-repo.sh"
  export PATH="$HOME/bin:$PATH"
fi

mkdir -p "$SOURCE_DIR"
cd "$SOURCE_DIR"

REPO_INIT_FLAGS=(--depth=1 --partial-clone --no-clone-bundle)
if [[ "${WITH_GIT_LFS:-0}" == "1" ]]; then
  REPO_INIT_FLAGS+=(--git-lfs)
else
  REPO_INIT_FLAGS+=(--no-git-lfs)
fi

echo "[init-voltage] proxy=${https_proxy:-none}"
echo "[init-voltage] dest=$SOURCE_DIR"
echo "[init-voltage] repo init -u $MANIFEST_URL -b $MANIFEST_BRANCH ${REPO_INIT_FLAGS[*]}"
repo init -u "$MANIFEST_URL" -b "$MANIFEST_BRANCH" "${REPO_INIT_FLAGS[@]}"

# Confirm Android 17 from local manifest before burning hours on sync
DEFAULT_XML=".repo/manifests/default.xml"
if [[ ! -f "$DEFAULT_XML" ]]; then
  echo "[init-voltage] ERROR: missing $DEFAULT_XML" >&2
  exit 1
fi
if ! grep -q 'android-17\.0\.0_r1' "$DEFAULT_XML"; then
  echo "[init-voltage] ERROR: manifest branch $MANIFEST_BRANCH is not android-17.0.0_r1:" >&2
  grep -E 'default revision=|superproject' "$DEFAULT_XML" | head -5 >&2
  exit 1
fi
echo "[init-voltage] confirmed Android 17 (android-17.0.0_r1)"

echo "[init-voltage] repo sync -c --no-tags --optimized-fetch -j$JOBS ..."
repo sync -c --no-tags --optimized-fetch -j"$JOBS"

# Soft acceptance: build/envsetup.sh + PLATFORM_VERSION if present
if [[ ! -f build/envsetup.sh ]]; then
  echo "[init-voltage] ERROR: sync finished but build/envsetup.sh missing" >&2
  exit 1
fi
if [[ -f build/core/version_defaults.mk ]]; then
  grep -E 'PLATFORM_VERSION(_CODENAME|_LAST_STABLE)?[[:space:]]*:?=' build/core/version_defaults.mk | head -10 || true
fi

echo "[init-voltage] DONE: $SOURCE_DIR (VoltageOS $MANIFEST_BRANCH / Android 17)"
echo "[init-voltage] NOTE: do not auto-poweroff; use scripts/wait-sync-then-build-voltage-cerro.sh to build."
