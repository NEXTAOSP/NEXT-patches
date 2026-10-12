#!/usr/bin/env bash
# AuroraOS privexec: renamed Shizuku-protocol authorizer + InstallerX preinstall + Settings/SystemUI.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
VENDOR="$ROOT/vendor/auroraos/privexec"
MARKER="// AuroraOS: privexec stealth"

# shellcheck source=load-aurora-patch-toggles.sh
source "$ROOT/scripts/load-aurora-patch-toggles.sh"

if ! patch_enabled AURORA_PRIVEXEC; then
  echo "[privexec] OFF AURORA_PRIVEXEC (skip)"
  exit 0
fi

# --- Soong app into packages/apps ---
APP_DST="$SOURCE_DIR/packages/apps/AuroraPrivexec"
rm -rf "$APP_DST"
mkdir -p "$APP_DST"
cp -a "$VENDOR/app/." "$APP_DST/"
echo "[privexec] -> $APP_DST"

# --- starter / init / allowlist ---
PROP_DIR="$SOURCE_DIR/device/nubia/cerro"
mkdir -p "$PROP_DIR/aurora_privexec" "$ROOT/devices/nubia/cerro/aurora_privexec"
cp -a "$VENDOR/aurora_privexec.rc" "$PROP_DIR/aurora_privexec/"
cp -a "$VENDOR/aurora_privexec.sh" "$PROP_DIR/aurora_privexec/"
cp -a "$VENDOR/aurora_sync_adb_root.sh" "$PROP_DIR/aurora_privexec/"
cp -a "$VENDOR/aurora_privexec_allow.txt" "$PROP_DIR/aurora_privexec/"
cp -a "$VENDOR/aurora_privexec.rc" "$ROOT/devices/nubia/cerro/aurora_privexec/"
cp -a "$VENDOR/aurora_privexec.sh" "$ROOT/devices/nubia/cerro/aurora_privexec/"
cp -a "$VENDOR/aurora_sync_adb_root.sh" "$ROOT/devices/nubia/cerro/aurora_privexec/"
cp -a "$VENDOR/aurora_privexec_allow.txt" "$ROOT/devices/nubia/cerro/aurora_privexec/"
chmod +x "$PROP_DIR/aurora_privexec/aurora_privexec.sh" \
         "$PROP_DIR/aurora_privexec/aurora_sync_adb_root.sh" \
         "$ROOT/devices/nubia/cerro/aurora_privexec/aurora_privexec.sh" \
         "$ROOT/devices/nubia/cerro/aurora_privexec/aurora_sync_adb_root.sh"

ensure_privexec_mk() {
  local mk="$1"
  [[ -f "$mk" ]] || return 0
  if grep -q 'aurora_privexec.rc' "$mk"; then
    return 0
  fi
  cat >> "$mk" <<'EOF'

# AuroraOS privexec (shell authorizer + optional InstallerX)
PRODUCT_PACKAGES += \
    AuroraPrivexec

PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/aurora_privexec/aurora_privexec.rc:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/init/aurora_privexec.rc \
    $(LOCAL_PATH)/aurora_privexec/aurora_privexec.sh:$(TARGET_COPY_OUT_SYSTEM_EXT)/bin/aurora_privexec.sh \
    $(LOCAL_PATH)/aurora_privexec/aurora_sync_adb_root.sh:$(TARGET_COPY_OUT_SYSTEM_EXT)/bin/aurora_sync_adb_root.sh \
    $(LOCAL_PATH)/aurora_privexec/aurora_privexec_allow.txt:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/aurora_privexec_allow.txt
EOF
  echo "[privexec] appended product block to $(basename "$mk")"
}

ensure_adb_root_sync_copy() {
  local mk="$1"
  [[ -f "$mk" ]] || return 0
  if grep -q 'aurora_sync_adb_root.sh' "$mk"; then
    return 0
  fi
  python3 - "$mk" <<'PY'
from pathlib import Path
import sys
p = Path(sys.argv[1])
t = p.read_text(encoding="utf-8")
old = "    $(LOCAL_PATH)/aurora_privexec/aurora_privexec.sh:$(TARGET_COPY_OUT_SYSTEM_EXT)/bin/aurora_privexec.sh \\"
new = old + "\n    $(LOCAL_PATH)/aurora_privexec/aurora_sync_adb_root.sh:$(TARGET_COPY_OUT_SYSTEM_EXT)/bin/aurora_sync_adb_root.sh \\"
if old not in t:
    sys.exit(0)
p.write_text(t.replace(old, new, 1), encoding="utf-8")
print(f"[privexec] added aurora_sync_adb_root.sh to {p}")
PY
}

ensure_privexec_mk "$SOURCE_DIR/device/nubia/cerro/voltage_cerro.mk"
ensure_privexec_mk "$ROOT/devices/nubia/cerro/voltage_cerro.mk"
ensure_adb_root_sync_copy "$SOURCE_DIR/device/nubia/cerro/voltage_cerro.mk"
ensure_adb_root_sync_copy "$ROOT/devices/nubia/cerro/voltage_cerro.mk"

# Prebuilt InstallerX if present
PRE_APK="$VENDOR/prebuilt/InstallerX.apk"
if [[ -f "$PRE_APK" ]]; then
  for dst in \
    "$SOURCE_DIR/device/nubia/cerro/prebuilts/InstallerX" \
    "$ROOT/devices/nubia/cerro/prebuilts/InstallerX"; do
    mkdir -p "$dst"
    cp -a "$PRE_APK" "$dst/InstallerX.apk"
    cat > "$dst/Android.bp" <<'EOF'
android_app_import {
    name: "InstallerXRevived",
    apk: "InstallerX.apk",
    certificate: "platform",
    privileged: false,
    dex_preopt: { enabled: false },
    presigned: false,
}
EOF
  done
  for mk in "$SOURCE_DIR/device/nubia/cerro/voltage_cerro.mk" "$ROOT/devices/nubia/cerro/voltage_cerro.mk"; do
    # Skip auto PRODUCT_PACKAGES — unpatched prebuilt causes dual-installer bootloop.
    # Re-enable in voltage_cerro.mk only after build-aurora-installerx.sh strips INSTALL_PACKAGE.
    if [[ -f "$mk" ]] && grep -q 'InstallerXRevived' "$mk"; then
      echo "[privexec] InstallerXRevived already referenced in $(basename "$mk") (ensure not-system-installer APK)"
    fi
  done
  echo "[privexec] preinstalled InstallerX APK"
  # not_system_installer_guard: do not auto-enable PRODUCT_PACKAGES here if APK still
  # declares ACTION_INSTALL_PACKAGE (bootloops PMS). Keep devices/.../voltage_cerro.mk
  # InstallerXRevived commented until: bash scripts/build-aurora-installerx.sh

else
  echo "[privexec] WARN: $PRE_APK missing — build with scripts/build-aurora-installerx.sh"
fi

# sepolicy
SEPOL="$SOURCE_DIR/device/nubia/sm8650-common/sepolicy/private"
if [[ -d "$SEPOL" ]]; then
  cp -a "$VENDOR/sepolicy/aurora_privexec.te" "$SEPOL/"
  if [[ -f "$VENDOR/sepolicy/file_contexts" ]]; then
    if [[ -f "$SEPOL/file_contexts" ]]; then
      # Rename leftover plasma labels; never append a duplicate path.
      sed -i 's|plasma_privexec|aurora_privexec|g' "$SEPOL/file_contexts"
      awk 'NF && !seen[$0]++' "$SEPOL/file_contexts" > "$SEPOL/file_contexts.dedup" \
        && mv "$SEPOL/file_contexts.dedup" "$SEPOL/file_contexts"
      if ! grep -q 'aurora_privexec' "$SEPOL/file_contexts"; then
        cat "$VENDOR/sepolicy/file_contexts" >> "$SEPOL/file_contexts"
      fi
    else
      cp -a "$VENDOR/sepolicy/file_contexts" "$SEPOL/file_contexts"
    fi
  fi
  echo "[privexec] sepolicy -> $SEPOL"
fi

python3 "$VENDOR/patches/patch_strip_adbroot_sepolicy.py" "$SOURCE_DIR"
python3 "$VENDOR/patches/patch_custom_rom_hide_adbroot.py" "$SOURCE_DIR" \
    "$ROOT/vendor/auroraos/bionic/custom_rom_hide.cpp"

# Settings
SETTINGS="$SOURCE_DIR/packages/apps/Settings"
if [[ -d "$SETTINGS" ]]; then
  mkdir -p "$SETTINGS/src/com/custom/settings/fragments" \
           "$SETTINGS/res/xml" \
           "$SETTINGS/res/values" \
           "$SETTINGS/res/values-zh-rCN"
  rm -f "$SETTINGS/src/com/custom/settings/fragments/AuroraPrivexecListsHelper.java"
  cp -a "$VENDOR/settings/src/com/custom/settings/fragments/PlasmaInstallDebugFragment.java" \
        "$SETTINGS/src/com/custom/settings/fragments/"
  cp -a "$VENDOR/settings/src/com/custom/settings/fragments/AuroraPrivexecAppPickerSettings.kt" \
        "$SETTINGS/src/com/custom/settings/fragments/"
  cp -a "$VENDOR/settings/res/xml/aurora_install_debug_settings.xml" "$SETTINGS/res/xml/"
  cp -a "$VENDOR/settings/res/values/aurora_install_debug_strings.xml" "$SETTINGS/res/values/"
  cp -a "$VENDOR/settings/res/values-zh-rCN/aurora_install_debug_strings.xml" \
        "$SETTINGS/res/values-zh-rCN/"
  python3 "$VENDOR/patches/patch_settings_privexec.py" "$SETTINGS" "$VENDOR"
  python3 "$VENDOR/patches/patch_powerhub_misc_privexec.py" "$SETTINGS"
fi

# SystemUI
SYSUI="$SOURCE_DIR/frameworks/base/packages/SystemUI"
if [[ -d "$SYSUI" ]]; then
  mkdir -p "$SYSUI/src/com/android/systemui/plasma"
  cp -a "$VENDOR/systemui/AuroraPrivexecStealth.java" "$SYSUI/src/com/android/systemui/plasma/"
  CS="$SYSUI/src/com/android/systemui/statusbar/phone/CentralSurfacesImpl.java"
  if [[ -f "$CS" ]]; then
    python3 "$VENDOR/patches/patch_systemui_privexec_stealth.py" "$CS"
  fi
fi

echo "[privexec] apply done ($MARKER)"
