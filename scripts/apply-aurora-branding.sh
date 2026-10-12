#!/usr/bin/env bash
# Apply AuroraAOSP visible branding into SOURCE_DIR (Voltage/ASCP tree).
# Does not rename vendor/auroraos paths (internal apply IDs stay AURORA_*).
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"

# SetupWizard os_name
for f in \
  "$SOURCE_DIR/packages/apps/SetupWizard/res/values/strings.xml" \
  "$SOURCE_DIR/packages/apps/SetupWizard/res/values-zh-rCN/strings.xml"; do
  [[ -f "$f" ]] || continue
  sed -i \
    -e 's/>VoltageOS</>AuroraAOSP</g' \
    -e 's/>PlasmaAOSP</>AuroraAOSP</g' \
    -e 's/example="VoltageOS"/example="AuroraAOSP"/g' \
    -e 's/VoltageOS features/AuroraAOSP features/g' \
    -e 's/Help improve VoltageOS/Help improve AuroraAOSP/g' \
    -e 's/Help improve PlasmaAOSP/Help improve AuroraAOSP/g' \
    "$f"
  echo "[aurora-brand] patched $(basename "$(dirname "$f")")/$(basename "$f")"
done

# Voltage about / brand defaults if present
COMMON="$SOURCE_DIR/vendor/voltage/config/common.mk"
if [[ -f "$COMMON" ]] && grep -q 'PRODUCT_BRAND ?= VoltageOS' "$COMMON"; then
  sed -i 's/PRODUCT_BRAND ?= VoltageOS/PRODUCT_BRAND ?= AuroraAOSP/' "$COMMON"
  echo "[aurora-brand] PRODUCT_BRAND default -> AuroraAOSP"
fi

VER="$SOURCE_DIR/vendor/voltage/config/version.mk"
if [[ -f "$VER" ]]; then
  # Soften display strings without breaking curl device list
  if ! grep -q 'AuroraAOSP branding' "$VER"; then
    cat >> "$VER" <<'EOF'

# AuroraAOSP branding (Artist apply — keep after Voltage defaults)
ifneq ($(AURORA_AOSP_VERSION),)
VOLTAGE_DISPLAY_VERSION := AuroraAOSP-$(AURORA_AOSP_VERSION)-$(VOLTAGE_BUILD_TYPE)
VOLTAGE_MOD_VERSION := $(TARGET_PRODUCT)-AuroraAOSP-$(AURORA_AOSP_VERSION)-$(shell date +%Y%m%d)
endif
EOF
    echo "[aurora-brand] appended version.mk Plasma overrides"
  fi
fi

# Sync branding makefile + product mk from devices truth source
if [[ -d "$ROOT/devices/nubia/cerro" ]]; then
  mkdir -p "$SOURCE_DIR/device/nubia/cerro"
  cp -a "$ROOT/devices/nubia/cerro/aurora_branding.mk" "$SOURCE_DIR/device/nubia/cerro/" 2>/dev/null || true
  if [[ -f "$ROOT/devices/nubia/cerro/voltage_cerro.mk" ]]; then
    cp -a "$ROOT/devices/nubia/cerro/voltage_cerro.mk" "$SOURCE_DIR/device/nubia/cerro/"
    echo "[aurora-brand] synced voltage_cerro.mk + aurora_branding.mk"
  fi
fi

# Prefer user lunch (ro.build.type=user). Keep userdebug as optional combo.
AP="$SOURCE_DIR/device/nubia/cerro/AndroidProducts.mk"
if [[ -f "$AP" ]] && grep -q 'voltage_cerro.mk' "$AP"; then
  if ! grep -q 'voltage_cerro-cp2a-user$' "$AP" && ! grep -q 'voltage_cerro-cp2a-user ' "$AP"; then
    sed -i '/COMMON_LUNCH_CHOICES += voltage_cerro-cp2a-userdebug/i COMMON_LUNCH_CHOICES += voltage_cerro-cp2a-user' "$AP" \
      || printf '\nCOMMON_LUNCH_CHOICES += voltage_cerro-cp2a-user\n' >> "$AP"
    echo "[aurora-brand] lunch voltage_cerro-cp2a-user"
  fi
fi

BRAND_VENDOR="$ROOT/vendor/auroraos/branding"
SETTINGS="$SOURCE_DIR/packages/apps/Settings"
if [[ -d "$SETTINGS" ]]; then
  VOLTAGE_STR="$SETTINGS/res/values/voltage_strings.xml"
  BRAND_STR="$BRAND_VENDOR/settings/overlays/res/values/aurora_voltage_about.xml"
  if [[ -f "$VOLTAGE_STR" && -f "$BRAND_STR" ]]; then
    python3 - "$VOLTAGE_STR" "$BRAND_STR" <<'PY'
import re, sys
from pathlib import Path
dst, src = Path(sys.argv[1]), Path(sys.argv[2])
text = dst.read_text(encoding="utf-8")
for m in re.finditer(r'<string name="([^"]+)">([^<]*)</string>', src.read_text(encoding="utf-8")):
    name, val = m.group(1), m.group(2)
    pat = rf'<string name="{name}">[^<]*</string>'
    repl = f'<string name="{name}">{val}</string>'
    if re.search(pat, text):
        text = re.sub(pat, repl, text)
    else:
        text = text.replace("</resources>", f"    {repl}\n</resources>")
dst.write_text(text, encoding="utf-8")
print(f"[aurora-brand] merged strings into {dst}")
PY
  fi
  PATCH_PY="$BRAND_VENDOR/settings/patches/patch_voltage_maintainer_preference.py"
  if [[ -f "$PATCH_PY" ]]; then
    python3 "$PATCH_PY" "$SETTINGS"
  fi
fi


# AuroraAOSP: replace Voltage wordmark / bolt drawables
BRAND_DRAW="$BRAND_VENDOR/settings/res/drawable"
if [[ -d "$SETTINGS" && -d "$BRAND_DRAW" ]]; then
  mkdir -p "$SETTINGS/res/drawable"
  if [[ -f "$BRAND_DRAW/voltage_logo.png" ]]; then
    rm -f "$SETTINGS/res/drawable/voltage_logo.xml"
    cp -a "$BRAND_DRAW/voltage_logo.png" "$SETTINGS/res/drawable/voltage_logo.png"
    echo "[aurora-brand] Settings voltage_logo -> aurora orb PNG"
  fi
  SW="$SOURCE_DIR/packages/apps/SetupWizard/res/drawable"
  if [[ -d "$SW" && -f "$BRAND_DRAW/voltage_logo.png" ]]; then
    # SetupWizard uses @drawable/logo
    cp -a "$BRAND_DRAW/voltage_logo.png" "$SW/logo.png"
    rm -f "$SW/logo.xml"
    echo "[aurora-brand] SetupWizard logo -> aurora orb PNG"
  fi
fi
SYSUI_DRAW="$SOURCE_DIR/frameworks/base/packages/SystemUI/res/drawable"
if [[ -f "$BRAND_DRAW/ic_voltage_logo.xml" && -d "$SYSUI_DRAW" ]]; then
  cp -a "$BRAND_DRAW/ic_voltage_logo.xml" "$SYSUI_DRAW/ic_voltage_logo.xml"
  echo "[aurora-brand] SystemUI ic_voltage_logo -> Aurora mark"
fi
# Powerhub string: Show Voltage Logo -> Show Aurora logo
for f in \
  "$SETTINGS/Powerhub/res/values/powerhub_strings.xml" \
  "$SETTINGS/Powerhub/res/values-zh-rCN/powerhub_strings.xml"; do
  [[ -f "$f" ]] || continue
  sed -i \
    -e 's/Show Voltage Logo/Show Aurora logo/g' \
    -e 's/显示 Voltage 标志/显示 Aurora 标志/g' \
    -e 's/Voltage Logo/Aurora logo/g' \
    "$f" 2>/dev/null || true
done

echo "[aurora-brand] done for SOURCE_DIR=$SOURCE_DIR"
