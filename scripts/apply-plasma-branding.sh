#!/usr/bin/env bash
# Apply AuroraAOSP visible branding into SOURCE_DIR (Voltage/ASCP tree).
# Does not rename vendor/plasmaos paths (internal apply IDs stay PLASMA_*).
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
    -e 's/>ArtistAOSP</>AuroraAOSP</g' \
    -e 's/example="VoltageOS"/example="AuroraAOSP"/g' \
    -e 's/example="PlasmaAOSP"/example="AuroraAOSP"/g' \
    -e 's/VoltageOS features/AuroraAOSP features/g' \
    -e 's/Help improve VoltageOS/Help improve AuroraAOSP/g' \
    -e 's/Help improve PlasmaAOSP/Help improve AuroraAOSP/g' \
    "$f"
  echo "[plasma-brand] patched $(basename "$(dirname "$f")")/$(basename "$f")"
done

# Voltage about / brand defaults if present
COMMON="$SOURCE_DIR/vendor/voltage/config/common.mk"
if [[ -f "$COMMON" ]]; then
  sed -i \
    -e 's/PRODUCT_BRAND ?= VoltageOS/PRODUCT_BRAND ?= AuroraAOSP/' \
    -e 's/PRODUCT_BRAND ?= PlasmaAOSP/PRODUCT_BRAND ?= AuroraAOSP/' \
    -e 's/PRODUCT_BRAND ?= ArtistAOSP/PRODUCT_BRAND ?= AuroraAOSP/' \
    "$COMMON"
  echo "[plasma-brand] PRODUCT_BRAND default -> AuroraAOSP"
fi

VER="$SOURCE_DIR/vendor/voltage/config/version.mk"
if [[ -f "$VER" ]]; then
  # Soften display strings without breaking curl device list
  if ! grep -q 'AuroraAOSP branding' "$VER"; then
    cat >> "$VER" <<'EOF'

# AuroraAOSP branding (display names — keep after Voltage defaults)
ifneq ($(AURORA_AOSP_VERSION)$(PLASMA_AOSP_VERSION),)
AURORA_AOSP_VERSION ?= $(PLASMA_AOSP_VERSION)
VOLTAGE_DISPLAY_VERSION := AuroraAOSP-$(AURORA_AOSP_VERSION)-$(VOLTAGE_BUILD_TYPE)
VOLTAGE_MOD_VERSION := $(TARGET_PRODUCT)-AuroraAOSP-$(AURORA_AOSP_VERSION)-$(shell date +%Y%m%d)
VOLTAGE_FINGERPRINT := AuroraAOSP/$(VOLTAGE_MOD_VERSION)/$(TARGET_PRODUCT_SHORT)/$(VOLTAGE_BUILD_DATE)
endif
EOF
    echo "[plasma-brand] appended version.mk Aurora overrides"
  fi
  sed -i \
    -e 's/VOLTAGE_DISPLAY_VERSION := VoltageOS-/VOLTAGE_DISPLAY_VERSION := AuroraAOSP-/' \
    -e 's/VOLTAGE_DISPLAY_VERSION := PlasmaAOSP-/VOLTAGE_DISPLAY_VERSION := AuroraAOSP-/' \
    -e 's/VOLTAGE_DISPLAY_VERSION := ArtistAOSP-/VOLTAGE_DISPLAY_VERSION := AuroraAOSP-/' \
    -e 's|VOLTAGE_FINGERPRINT := VoltageOS/|VOLTAGE_FINGERPRINT := AuroraAOSP/|' \
    -e 's|VOLTAGE_FINGERPRINT := PlasmaAOSP/|VOLTAGE_FINGERPRINT := AuroraAOSP/|' \
    "$VER"
fi

# Sync branding makefile + product mk from devices truth source
if [[ -d "$ROOT/devices/nubia/cerro" ]]; then
  mkdir -p "$SOURCE_DIR/device/nubia/cerro"
  cp -a "$ROOT/devices/nubia/cerro/plasma_branding.mk" "$SOURCE_DIR/device/nubia/cerro/" 2>/dev/null || true
  if [[ -f "$ROOT/devices/nubia/cerro/voltage_cerro.mk" ]]; then
    cp -a "$ROOT/devices/nubia/cerro/voltage_cerro.mk" "$SOURCE_DIR/device/nubia/cerro/"
    echo "[plasma-brand] synced voltage_cerro.mk + plasma_branding.mk"
  fi
fi

# Prefer user lunch (ro.build.type=user). Keep userdebug as optional combo.
AP="$SOURCE_DIR/device/nubia/cerro/AndroidProducts.mk"
if [[ -f "$AP" ]] && grep -q 'voltage_cerro.mk' "$AP"; then
  if ! grep -q 'voltage_cerro-cp2a-user$' "$AP" && ! grep -q 'voltage_cerro-cp2a-user ' "$AP"; then
    sed -i '/COMMON_LUNCH_CHOICES += voltage_cerro-cp2a-userdebug/i COMMON_LUNCH_CHOICES += voltage_cerro-cp2a-user' "$AP" \
      || printf '\nCOMMON_LUNCH_CHOICES += voltage_cerro-cp2a-user\n' >> "$AP"
    echo "[plasma-brand] lunch voltage_cerro-cp2a-user"
  fi
fi

BRAND_VENDOR="$ROOT/vendor/plasmaos/branding"
SETTINGS="$SOURCE_DIR/packages/apps/Settings"
if [[ -d "$SETTINGS" ]]; then
  VOLTAGE_STR="$SETTINGS/res/values/voltage_strings.xml"
  BRAND_STR="$BRAND_VENDOR/settings/overlays/res/values/plasma_voltage_about.xml"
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
print(f"[plasma-brand] merged strings into {dst}")
PY
  fi
  PATCH_PY="$BRAND_VENDOR/settings/patches/patch_voltage_maintainer_preference.py"
  if [[ -f "$PATCH_PY" ]]; then
    python3 "$PATCH_PY" "$SETTINGS"
  fi
  # Visible ROM name in About / Plus (do not touch voltageos.permission)
  find "$SETTINGS/res" -name '*.xml' -print0 2>/dev/null | xargs -0 sed -i \
    -e 's/>PlasmaAOSP</>AuroraAOSP</g' \
    -e 's/>ArtistAOSP</>AuroraAOSP</g' \
    -e 's/>VoltageOS version</>AuroraAOSP version</g' \
    -e 's/>VoltageOS</>AuroraAOSP</g' \
    -e 's/PlasmaAOSP Plus!/AuroraAOSP Plus!/g' \
    -e 's/ArtistAOSP Plus!/AuroraAOSP Plus!/g' \
    -e 's/PlasmaAOSP/AuroraAOSP/g' \
    -e 's/ArtistAOSP/AuroraAOSP/g' \
    2>/dev/null || true
fi

# Visible toasts that named the ROM
TOAST="$SOURCE_DIR/packages/apps/Settings/res/values/voltage_toasts.xml"
if [[ -f "$TOAST" ]]; then
  sed -i -e 's/VoltageOS/AuroraAOSP/g' -e 's/PlasmaAOSP/AuroraAOSP/g' "$TOAST"
fi

# AuroraAOSP logos (About / SetupWizard / SystemUI bolt) — truth in vendor/auroraos/branding
if [[ -x "$ROOT/scripts/apply-aurora-branding.sh" ]]; then
  SOURCE_DIR="$SOURCE_DIR" bash "$ROOT/scripts/apply-aurora-branding.sh" || true
fi

echo "[plasma-brand] done for SOURCE_DIR=$SOURCE_DIR"
