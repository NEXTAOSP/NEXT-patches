#!/usr/bin/env bash
# AuroraOS: KernelSU system grant (late-load without Magica/GhostLock CVE).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
VENDOR="$ROOT/vendor/auroraos/ksu-grant"

# shellcheck source=load-aurora-patch-toggles.sh
source "$ROOT/scripts/load-aurora-patch-toggles.sh"

if ! patch_enabled AURORA_KSU_GRANT; then
  echo "[ksu-grant] OFF AURORA_KSU_GRANT (skip)"
  exit 0
fi

PROP_DIR="$SOURCE_DIR/device/nubia/cerro"
mkdir -p "$PROP_DIR/aurora_ksu_grant" "$ROOT/devices/nubia/cerro/aurora_ksu_grant"
# Guard against accidental nested copy (duplicate prebuilt_ksud Soong module).
rm -rf "$PROP_DIR/aurora_ksu_grant/aurora_ksu_grant" \
       "$ROOT/devices/nubia/cerro/aurora_ksu_grant/aurora_ksu_grant"
cp -a "$VENDOR/aurora_ksu_grant.rc" "$PROP_DIR/aurora_ksu_grant/"
cp -a "$VENDOR/aurora_ksu_grant.sh" "$PROP_DIR/aurora_ksu_grant/"
cp -a "$VENDOR/aurora_ksu_grant.rc" "$ROOT/devices/nubia/cerro/aurora_ksu_grant/"
cp -a "$VENDOR/aurora_ksu_grant.sh" "$ROOT/devices/nubia/cerro/aurora_ksu_grant/"
chmod +x "$PROP_DIR/aurora_ksu_grant/aurora_ksu_grant.sh" \
         "$ROOT/devices/nubia/cerro/aurora_ksu_grant/aurora_ksu_grant.sh"

# Sepolicy: user-build domain (su is userdebug-only)
SEPOL_CANDIDATES=(
  "$SOURCE_DIR/device/nubia/sm8650-common/sepolicy/private"
  "$SOURCE_DIR/device/nubia/cerro/sepolicy/private"
  "$ROOT/devices/nubia/cerro/sepolicy/private"
)
if [[ -f "$VENDOR/sepolicy/aurora_ksu_grant.te" ]]; then
  for SEPOL in "${SEPOL_CANDIDATES[@]}"; do
    if [[ -d "$SEPOL" ]]; then
      cp -a "$VENDOR/sepolicy/aurora_ksu_grant.te" "$SEPOL/"
      echo "[ksu-grant] sepolicy -> $SEPOL"
    fi
  done
  mkdir -p "$ROOT/devices/nubia/cerro/sepolicy/private"
  cp -a "$VENDOR/sepolicy/aurora_ksu_grant.te" \
    "$ROOT/devices/nubia/cerro/sepolicy/private/"
fi

# User builds reject permissive domains unless whitelisted (like backuptool).
python3 "$VENDOR/patches/patch_sepolicy_android_bp.py" "$SOURCE_DIR"

# Do NOT preinstall ksud. Late-load uses Manager libksud.so copied to /data/adb.
rm -f "$PROP_DIR/aurora_ksu_grant/ksud" \
      "$PROP_DIR/aurora_ksu_grant/Android.bp" \
      "$ROOT/devices/nubia/cerro/aurora_ksu_grant/ksud" \
      "$ROOT/devices/nubia/cerro/aurora_ksu_grant/Android.bp"
echo "[ksu-grant] system ksud prebuilt disabled (use Manager libksud / adb copy)"

ensure_mk() {
  local mk="$1"
  [[ -f "$mk" ]] || return 0
  if ! grep -q 'aurora_ksu_grant.rc' "$mk"; then
    cat >>"$mk" <<'EOF'

# AuroraOS KernelSU system grant (no CVE; init-domain late-load)
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/aurora_ksu_grant/aurora_ksu_grant.rc:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/init/aurora_ksu_grant.rc \
    $(LOCAL_PATH)/aurora_ksu_grant/aurora_ksu_grant.sh:$(TARGET_COPY_OUT_SYSTEM_EXT)/bin/aurora_ksu_grant.sh
EOF
    echo "[ksu-grant] appended product block to $(basename "$mk")"
  fi
  # Drop legacy ELF PRODUCT_COPY_FILES for ksud if present
  if grep -q 'aurora_ksu_grant/ksud:$(TARGET_COPY_OUT_SYSTEM_EXT)/bin/ksud' "$mk"; then
    python3 - "$mk" <<'PY'
from pathlib import Path
import re, sys
p = Path(sys.argv[1])
t = p.read_text()
t2 = re.sub(
    r"\nPRODUCT_COPY_FILES \+= \\\n    \$\(LOCAL_PATH\)/aurora_ksu_grant/ksud:\$\(TARGET_COPY_OUT_SYSTEM_EXT\)/bin/ksud\n",
    "\n",
    t,
)
if t2 != t:
    p.write_text(t2)
    print(f"[ksu-grant] removed PRODUCT_COPY_FILES ksud from {p.name}")
PY
  fi
  # Drop any leftover PRODUCT_PACKAGES ksud (system binary is no longer shipped).
  python3 - "$mk" <<'PY'
from pathlib import Path
import re, sys
p = Path(sys.argv[1])
t = p.read_text()
orig = t
t = re.sub(r"\n# AuroraOS: ksud via cc_prebuilt_binary[^\n]*\nPRODUCT_PACKAGES \+= ksud\n", "\n", t)
t = re.sub(r"\nPRODUCT_PACKAGES \+= ksud\n", "\n", t)
if t != orig:
    p.write_text(t)
    print(f"[ksu-grant] removed PRODUCT_PACKAGES ksud from {p.name}")
PY
}

for mk in \
  "$PROP_DIR/voltage_cerro.mk" \
  "$PROP_DIR/device.mk" \
  "$ROOT/devices/nubia/cerro/voltage_cerro.mk" \
  "$ROOT/devices/nubia/cerro/device.mk"; do
  [[ -f "$mk" ]] || continue
  ensure_mk "$mk"
done

SETTINGS="$SOURCE_DIR/packages/apps/Settings"
if [[ -d "$SETTINGS" ]]; then
  mkdir -p "$SETTINGS/src/com/custom/settings/fragments" \
           "$SETTINGS/res/xml" \
           "$SETTINGS/res/values" \
           "$SETTINGS/res/values-zh-rCN" \
           "$SETTINGS/res/values-en"
  cp -a "$VENDOR/settings/src/com/custom/settings/fragments/AuroraKsuGrantFragment.java" \
        "$SETTINGS/src/com/custom/settings/fragments/"
  cp -a "$VENDOR/settings/src/com/custom/settings/fragments/AuroraKsuManagerPickerSettings.kt" \
        "$SETTINGS/src/com/custom/settings/fragments/"
  cp -a "$VENDOR/settings/res/xml/aurora_ksu_grant_settings.xml" "$SETTINGS/res/xml/"
  cp -a "$VENDOR/settings/res/values/aurora_ksu_grant_strings.xml" "$SETTINGS/res/values/"
  [[ -f "$VENDOR/settings/res/values-en/aurora_ksu_grant_strings.xml" ]] && \
    cp -a "$VENDOR/settings/res/values-en/aurora_ksu_grant_strings.xml" "$SETTINGS/res/values-en/"
  if [[ -f "$VENDOR/settings/res/values-zh-rCN/aurora_ksu_grant_strings.xml" ]]; then
    cp -a "$VENDOR/settings/res/values-zh-rCN/aurora_ksu_grant_strings.xml" \
      "$SETTINGS/res/values-zh-rCN/aurora_ksu_grant_strings.xml"
  fi
  python3 "$VENDOR/patches/patch_settings_ksu_grant.py" "$SETTINGS"
  echo "[ksu-grant] Settings page + gateway"
fi

# Loading UI + suspend (replaces kill-loop freezer).
# Keep under packages/apps so Soong sees it outside cerro soong_namespace.
LOADING_DST="$SOURCE_DIR/packages/apps/AuroraKsuLoading"
if [[ -d "$VENDOR/loading" ]]; then
  rm -rf "$LOADING_DST"
  mkdir -p "$LOADING_DST"
  cp -a "$VENDOR/loading/." "$LOADING_DST/"
  mkdir -p "$ROOT/devices/nubia/cerro/AuroraKsuLoading"
  cp -a "$VENDOR/loading/." "$ROOT/devices/nubia/cerro/AuroraKsuLoading/"
  for mk in \
    "$PROP_DIR/voltage_cerro.mk" \
    "$PROP_DIR/device.mk" \
    "$ROOT/devices/nubia/cerro/voltage_cerro.mk" \
    "$ROOT/devices/nubia/cerro/device.mk"; do
    [[ -f "$mk" ]] || continue
    if ! grep -q 'AuroraKsuLoading' "$mk"; then
      cat >>"$mk" <<'EOF'

# AuroraOS: KernelSU late-load loading chrome + app lockdown
PRODUCT_PACKAGES += AuroraKsuLoading
EOF
      echo "[ksu-grant] PRODUCT_PACKAGES AuroraKsuLoading -> $(basename "$mk")"
    fi
  done
  echo "[ksu-grant] staged AuroraKsuLoading -> packages/apps/AuroraKsuLoading"
fi

python3 "$VENDOR/patches/patch_activity_starter_ksu_lockdown.py" "$SOURCE_DIR"

echo "[ksu-grant] done"
