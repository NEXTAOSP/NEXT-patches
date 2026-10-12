#!/usr/bin/env bash
# PlasmaOS privexec: renamed Shizuku-protocol authorizer + InstallerX preinstall + Settings/SystemUI.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
VENDOR="$ROOT/vendor/plasmaos/privexec"
MARKER="// PlasmaOS: privexec stealth"

# shellcheck source=load-plasma-patch-toggles.sh
source "$ROOT/scripts/load-plasma-patch-toggles.sh"

if ! patch_enabled PLASMA_PRIVEXEC; then
  echo "[privexec] OFF PLASMA_PRIVEXEC (skip)"
  exit 0
fi

# --- Soong app into packages/apps ---
APP_DST="$SOURCE_DIR/packages/apps/PlasmaPrivexec"
rm -rf "$APP_DST"
mkdir -p "$APP_DST"
cp -a "$VENDOR/app/." "$APP_DST/"
echo "[privexec] -> $APP_DST"

# --- starter / init / allowlist ---
PROP_DIR="$SOURCE_DIR/device/nubia/cerro"
mkdir -p "$PROP_DIR/plasma_privexec" "$ROOT/devices/nubia/cerro/plasma_privexec"
cp -a "$VENDOR/plasma_privexec.rc" "$PROP_DIR/plasma_privexec/"
cp -a "$VENDOR/plasma_privexec.sh" "$PROP_DIR/plasma_privexec/"
cp -a "$VENDOR/plasma_privexec_allow.txt" "$PROP_DIR/plasma_privexec/"
cp -a "$VENDOR/plasma_privexec.rc" "$ROOT/devices/nubia/cerro/plasma_privexec/"
cp -a "$VENDOR/plasma_privexec.sh" "$ROOT/devices/nubia/cerro/plasma_privexec/"
cp -a "$VENDOR/plasma_privexec_allow.txt" "$ROOT/devices/nubia/cerro/plasma_privexec/"
chmod +x "$PROP_DIR/plasma_privexec/plasma_privexec.sh" \
         "$ROOT/devices/nubia/cerro/plasma_privexec/plasma_privexec.sh"

ensure_privexec_mk() {
  local mk="$1"
  [[ -f "$mk" ]] || return 0
  if grep -q 'plasma_privexec.rc' "$mk"; then
    return 0
  fi
  cat >> "$mk" <<'EOF'

# PlasmaOS privexec (shell authorizer + optional InstallerX)
PRODUCT_PACKAGES += \
    PlasmaPrivexec

PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/plasma_privexec/plasma_privexec.rc:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/init/plasma_privexec.rc \
    $(LOCAL_PATH)/plasma_privexec/plasma_privexec.sh:$(TARGET_COPY_OUT_SYSTEM_EXT)/bin/plasma_privexec.sh \
    $(LOCAL_PATH)/plasma_privexec/plasma_privexec_allow.txt:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/plasma_privexec_allow.txt
EOF
  echo "[privexec] appended product block to $(basename "$mk")"
}
ensure_privexec_mk "$SOURCE_DIR/device/nubia/cerro/voltage_cerro.mk"
ensure_privexec_mk "$ROOT/devices/nubia/cerro/voltage_cerro.mk"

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
    # not_system_installer_guard: do not auto PRODUCT_PACKAGES (dual-installer bootloop).
    if [[ -f "$mk" ]] && grep -q 'InstallerXRevived' "$mk"; then
      echo "[privexec] InstallerXRevived referenced in $(basename "$mk") — ensure not-system-installer APK"
    fi
  done
  echo "[privexec] preinstalled InstallerX APK"
else
  echo "[privexec] WARN: $PRE_APK missing — build with scripts/build-plasma-installerx.sh"
fi

# sepolicy
SEPOL="$SOURCE_DIR/device/nubia/sm8650-common/sepolicy/private"
if [[ -d "$SEPOL" ]]; then
  cp -a "$VENDOR/sepolicy/plasma_privexec.te" "$SEPOL/"
  if [[ -f "$VENDOR/sepolicy/file_contexts" ]]; then
    if [[ -f "$SEPOL/file_contexts" ]]; then
      if ! grep -q 'plasma_privexec' "$SEPOL/file_contexts"; then
        cat "$VENDOR/sepolicy/file_contexts" >> "$SEPOL/file_contexts"
      fi
    else
      cp -a "$VENDOR/sepolicy/file_contexts" "$SEPOL/file_contexts"
    fi
  fi
  echo "[privexec] sepolicy -> $SEPOL"
fi

# Settings
SETTINGS="$SOURCE_DIR/packages/apps/Settings"
if [[ -d "$SETTINGS" ]]; then
  mkdir -p "$SETTINGS/src/com/custom/settings/fragments" \
           "$SETTINGS/res/xml"
  cp -a "$VENDOR/settings/src/com/custom/settings/fragments/PlasmaInstallDebugFragment.java" \
        "$SETTINGS/src/com/custom/settings/fragments/"
  cp -a "$VENDOR/settings/res/xml/plasma_install_debug_settings.xml" "$SETTINGS/res/xml/"
  python3 "$VENDOR/patches/patch_settings_privexec.py" "$SETTINGS" "$VENDOR"
fi

# SystemUI
SYSUI="$SOURCE_DIR/frameworks/base/packages/SystemUI"
if [[ -d "$SYSUI" ]]; then
  mkdir -p "$SYSUI/src/com/android/systemui/plasma"
  cp -a "$VENDOR/systemui/PlasmaPrivexecStealth.java" "$SYSUI/src/com/android/systemui/plasma/"
  CS="$SYSUI/src/com/android/systemui/statusbar/phone/CentralSurfacesImpl.java"
  if [[ -f "$CS" ]]; then
    python3 "$VENDOR/patches/patch_systemui_privexec_stealth.py" "$CS"
  fi
fi

echo "[privexec] apply done ($MARKER)"
