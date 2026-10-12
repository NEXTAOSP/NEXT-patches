#!/usr/bin/env bash
# AuroraOS: flash recovery zip from internal storage via uncrypt.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
VENDOR="$ROOT/vendor/auroraos/recovery-flash"

# shellcheck source=load-aurora-patch-toggles.sh
source "$ROOT/scripts/load-aurora-patch-toggles.sh"

if ! patch_enabled AURORA_LOCAL_FLASH; then
  echo "[local-flash] OFF AURORA_LOCAL_FLASH (skip)"
  exit 0
fi

SETTINGS="$SOURCE_DIR/packages/apps/Settings"
if [[ -d "$SETTINGS" ]]; then
  mkdir -p "$SETTINGS/src/com/custom/settings/fragments" \
           "$SETTINGS/res/xml" \
           "$SETTINGS/res/values" \
           "$SETTINGS/res/values-zh-rCN"
  cp -a "$VENDOR/settings/src/com/custom/settings/fragments/PlasmaLocalFlashFragment.java" \
        "$SETTINGS/src/com/custom/settings/fragments/"
  cp -a "$VENDOR/settings/res/xml/aurora_local_flash.xml" "$SETTINGS/res/xml/"
  python3 "$VENDOR/patches/patch_settings_local_flash.py" "$SETTINGS" "$VENDOR"
fi

UPDATER="$SOURCE_DIR/packages/apps/Updater/app/src/main/java/com/voltage/updater/controller/UpdateInstaller.java"
if [[ -f "$UPDATER" ]]; then
  python3 "$VENDOR/patches/patch_updater_uncrypt.py" "$UPDATER"
fi

RS="$SOURCE_DIR/frameworks/base/core/java/android/os/RecoverySystem.java"
if [[ -f "$RS" ]]; then
  python3 "$VENDOR/patches/patch_recovery_system_metadata_map.py" "$RS"
fi

SEPOL="$SOURCE_DIR/device/nubia/sm8650-common/sepolicy/private"
if [[ -d "$SEPOL" ]]; then
  cp -a "$VENDOR/sepolicy/aurora_local_flash.te" "$SEPOL/"
  echo "[local-flash] sepolicy -> $SEPOL"
fi

echo "[local-flash] apply done"
