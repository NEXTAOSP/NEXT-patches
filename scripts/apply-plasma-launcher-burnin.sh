#!/usr/bin/env bash
# Launcher home-settings toggle for gesture-pill burn-in (default off).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
L3="$SOURCE_DIR/packages/apps/Launcher3"

if [[ ! -d "$L3" ]]; then
  echo "[launcher-burnin] skip: missing Launcher3"
  exit 0
fi

python3 "$ROOT/vendor/plasmaos/launcher3/patches/patch_launcher_burnin_toggle.py" "$L3"

# English strings already live in voltage_strings.xml; copying them again
# would aapt-fail as duplicate resources. Only overlay zh-rCN.
mkdir -p "$L3/res/values-zh-rCN"
cp -a "$ROOT/vendor/plasmaos/launcher3/res/values-zh-rCN/plasma_launcher_burnin.xml" \
  "$L3/res/values-zh-rCN/plasma_launcher_burnin.xml"
echo "[launcher-burnin] zh strings + prefs applied"
