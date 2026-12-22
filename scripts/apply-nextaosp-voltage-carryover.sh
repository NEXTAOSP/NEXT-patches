#!/usr/bin/env bash
# Apply carried-over VoltageOS patches for NEXTAOSP (VoltageOS 6.4 / Android 17):
#   0001: Launcher3 navbar burn-in protection default off + zh-rCN strings
#   0002: frameworks/base CellSignalStrengthNr Nubia-like 5G NR thresholds
#   0003: Powerhub status bar toggle + strings for 5G NR thresholds
#   0004: frameworks/base BootAnimation persist.sys.bootanimation_style selector with fallback
#   + override vendor/voltage/bootanimation/{1280,1920,2560}.zip with custom bootanimation.zip
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
PATCH_DIR="$REPO_ROOT/patches/nextaosp/voltage-carryover"
SRC_ROOT="${1:-$REPO_ROOT/source-voltageos}"
MODE="${2:---apply}"

LAUNCHER="$SRC_ROOT/packages/apps/Launcher3"
FW_BASE="$SRC_ROOT/frameworks/base"
POWERHUB="$SRC_ROOT/packages/apps/Powerhub"
VOLT_BA="$SRC_ROOT/vendor/voltage/bootanimation"
CUSTOM_BA_ZIP="$REPO_ROOT/vendor/auroraos/bootanimation/prebuilts/bootanimation.zip"

if [[ ! -d "$LAUNCHER" || ! -d "$FW_BASE" || ! -d "$POWERHUB" ]]; then
    echo "Usage: $0 <voltageos17_source_root> [--check|--apply]" >&2
    echo "Error: Missing Launcher3, frameworks/base, or Powerhub under: $SRC_ROOT" >&2
    exit 1
fi

apply_patch() {
    local target="$1"
    local patch_file="$2"
    local name
    name="$(basename "$patch_file")"
    if git -C "$target" apply --reverse --check "$patch_file" 2>/dev/null; then
        echo "[SKIP] Already applied: $name"
        return 0
    fi
    if [[ "$MODE" == "--check" ]]; then
        git -C "$target" apply --check "$patch_file"
        echo "[OK] Cleanly applicable: $name"
    else
        git -C "$target" apply "$patch_file"
        echo "[APPLIED] $name"
    fi
}

echo "=== 1/4 Launcher3: burn-in protection default off + zh-rCN ==="
apply_patch "$LAUNCHER" "$PATCH_DIR/0001-launcher3-burnin-default-off.patch"

echo "=== 2/4 frameworks/base: 5G NR signal display thresholds ==="
apply_patch "$FW_BASE" "$PATCH_DIR/0002-frameworks-base-nr-signal-display.patch"

echo "=== 3/4 Powerhub: 5G NR signal display toggle ==="
apply_patch "$POWERHUB" "$PATCH_DIR/0003-powerhub-nr-signal-display-ui.patch"

echo "=== 4/4 frameworks/base: BootAnimation style selector ==="
apply_patch "$FW_BASE" "$PATCH_DIR/0004-frameworks-base-bootanimation-style-select.patch"

if [[ -f "$CUSTOM_BA_ZIP" && -d "$VOLT_BA" ]]; then
    if [[ "$MODE" == "--check" ]]; then
        echo "[OK] Would override vendor/voltage/bootanimation/{1280,1920,2560}.zip <- $(basename "$CUSTOM_BA_ZIP")"
    else
        src_sum="$(sha256sum "$CUSTOM_BA_ZIP" | awk '{print $1}')"
        for res in 1280 1920 2560; do
            dst="$VOLT_BA/${res}.zip"
            if [[ -f "$dst" && "$(sha256sum "$dst" | awk '{print $1}')" == "$src_sum" ]]; then
                echo "[SKIP] Already matches: vendor/voltage/bootanimation/${res}.zip"
            else
                cp -f "$CUSTOM_BA_ZIP" "$dst"
                echo "[COPIED] vendor/voltage/bootanimation/${res}.zip <- $(basename "$CUSTOM_BA_ZIP")"
            fi
        done
    fi
else
    echo "[WARN] Skip bootanimation zip override (missing $CUSTOM_BA_ZIP or $VOLT_BA)"
fi

echo "=== Done ($MODE) ==="
