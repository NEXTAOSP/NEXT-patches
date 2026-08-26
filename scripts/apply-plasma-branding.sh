#!/usr/bin/env bash
# Apply PlasmaAOSP visible branding into SOURCE_DIR (Voltage/ASCP tree).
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
    -e 's/>VoltageOS</>PlasmaAOSP</g' \
    -e 's/example="VoltageOS"/example="PlasmaAOSP"/g' \
    -e 's/VoltageOS features/PlasmaAOSP features/g' \
    -e 's/Help improve VoltageOS/Help improve PlasmaAOSP/g' \
    "$f"
  echo "[plasma-brand] patched $(basename "$(dirname "$f")")/$(basename "$f")"
done

# Voltage about / brand defaults if present
COMMON="$SOURCE_DIR/vendor/voltage/config/common.mk"
if [[ -f "$COMMON" ]] && grep -q 'PRODUCT_BRAND ?= VoltageOS' "$COMMON"; then
  sed -i 's/PRODUCT_BRAND ?= VoltageOS/PRODUCT_BRAND ?= PlasmaAOSP/' "$COMMON"
  echo "[plasma-brand] PRODUCT_BRAND default -> PlasmaAOSP"
fi

VER="$SOURCE_DIR/vendor/voltage/config/version.mk"
if [[ -f "$VER" ]]; then
  # Soften display strings without breaking curl device list
  if ! grep -q 'PlasmaAOSP branding' "$VER"; then
    cat >> "$VER" <<'EOF'

# PlasmaAOSP branding (Artist apply — keep after Voltage defaults)
ifneq ($(PLASMA_AOSP_VERSION),)
VOLTAGE_DISPLAY_VERSION := PlasmaAOSP-$(PLASMA_AOSP_VERSION)-$(VOLTAGE_BUILD_TYPE)
VOLTAGE_MOD_VERSION := $(TARGET_PRODUCT)-PlasmaAOSP-$(PLASMA_AOSP_VERSION)-$(shell date +%Y%m%d)
endif
EOF
    echo "[plasma-brand] appended version.mk Plasma overrides"
  fi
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
fi

echo "[plasma-brand] done for SOURCE_DIR=$SOURCE_DIR"
