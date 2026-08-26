#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
# shellcheck source=load-plasma-patch-toggles.sh
source "$ROOT/scripts/load-plasma-patch-toggles.sh"

if ! patch_enabled PLASMA_SPOOF_DEV_SETTINGS; then
  echo "[spoof-dev] OFF PLASMA_SPOOF_DEV_SETTINGS (skip)"
  exit 0
fi

SP="$SOURCE_DIR/frameworks/base/packages/SettingsProvider/src/com/android/providers/settings/SettingsProvider.java"
if [[ ! -f "$SP" ]]; then
  echo "[spoof-dev] WARN: SettingsProvider.java missing" >&2
  exit 0
fi
python3 "$ROOT/vendor/plasmaos/settings/patches/patch_settingsprovider_spoof_dev.py" "$SP"
echo "[spoof-dev] done"
