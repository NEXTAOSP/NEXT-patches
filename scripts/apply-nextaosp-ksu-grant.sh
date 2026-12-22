#!/usr/bin/env bash
# Wire NEXTAOSP early-load KernelSU grant (Option 1: post-fs-data, no soft-reboot,
# no hot-switch, no AuroraKsuLoading) into VoltageOS 6.4 / Android 17.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
PATCH_DIR="$REPO_ROOT/patches/nextaosp/ksu-grant"
VENDOR_KSU="$REPO_ROOT/vendor/auroraos/ksu-grant"
SRC_ROOT="${1:-$REPO_ROOT/source-voltageos}"
MODE="${2:---apply}"

SYS_SEPOL="$SRC_ROOT/system/sepolicy"
DEV_SEPOL="$SRC_ROOT/device/voltage/sepolicy/common/private"
VOLT_PREBUILT="$SRC_ROOT/vendor/voltage/prebuilt/common"
COMMON_MK="$SRC_ROOT/vendor/voltage/config/common.mk"
POWERHUB="$SRC_ROOT/packages/apps/Powerhub"

if [[ ! -d "$SYS_SEPOL" || ! -d "$DEV_SEPOL" || ! -f "$COMMON_MK" ]]; then
    echo "Usage: $0 <voltageos17_source_root> [--check|--apply]" >&2
    echo "Error: Missing system/sepolicy, device/voltage/sepolicy/common/private, or vendor/voltage/config/common.mk" >&2
    exit 1
fi

WHITELIST_PATCH="$PATCH_DIR/0001-system-sepolicy-aurora-ksu-grant-whitelist.patch"

echo "=== 1/4 system/sepolicy: user-build permissive whitelist ==="
if git -C "$SYS_SEPOL" apply --reverse --check "$WHITELIST_PATCH" 2>/dev/null; then
    echo "[SKIP] Already applied: $(basename "$WHITELIST_PATCH")"
elif [[ "$MODE" == "--check" ]]; then
    git -C "$SYS_SEPOL" apply --check "$WHITELIST_PATCH"
    echo "[OK] Cleanly applicable: $(basename "$WHITELIST_PATCH")"
else
    git -C "$SYS_SEPOL" apply "$WHITELIST_PATCH"
    echo "[APPLIED] $(basename "$WHITELIST_PATCH")"
fi

echo "=== 2/4 device/voltage/sepolicy: aurora_ksu_grant.te + aurora_ksu_prop.te + property_contexts ==="
if [[ "$MODE" == "--check" ]]; then
    echo "[OK] Would stage aurora_ksu_grant.te, aurora_ksu_prop.te and append property_contexts"
else
    cp -f "$VENDOR_KSU/sepolicy/aurora_ksu_grant.te" "$DEV_SEPOL/aurora_ksu_grant.te"
    cp -f "$VENDOR_KSU/sepolicy/aurora_ksu_prop.te" "$DEV_SEPOL/aurora_ksu_prop.te"
    if ! grep -q 'sys.aurora.ksu.' "$DEV_SEPOL/property_contexts"; then
        printf '\n' >> "$DEV_SEPOL/property_contexts"
        cat "$VENDOR_KSU/sepolicy/property_contexts" >> "$DEV_SEPOL/property_contexts"
        echo "[APPENDED] property_contexts"
    else
        echo "[SKIP] property_contexts already contains sys.aurora.ksu."
    fi
fi

echo "=== 3/4 vendor/voltage/prebuilt/common: aurora_ksu_grant.{rc,sh} ==="
if [[ "$MODE" == "--check" ]]; then
    echo "[OK] Would install aurora_ksu_grant.rc and aurora_ksu_grant.sh"
else
    mkdir -p "$VOLT_PREBUILT/etc/init" "$VOLT_PREBUILT/bin"
    cp -f "$PATCH_DIR/aurora_ksu_grant.rc" "$VOLT_PREBUILT/etc/init/aurora_ksu_grant.rc"
    cp -f "$PATCH_DIR/aurora_ksu_grant.sh" "$VOLT_PREBUILT/bin/aurora_ksu_grant.sh"
    chmod 755 "$VOLT_PREBUILT/bin/aurora_ksu_grant.sh"
    echo "[COPIED] aurora_ksu_grant.{rc,sh}"
fi

echo "=== 4/4 vendor/voltage/config/common.mk: PRODUCT_COPY_FILES ==="
if grep -q 'aurora_ksu_grant.rc' "$COMMON_MK"; then
    echo "[SKIP] common.mk already copies aurora_ksu_grant.{rc,sh}"
elif [[ "$MODE" == "--check" ]]; then
    echo "[OK] Would append PRODUCT_COPY_FILES for aurora_ksu_grant.{rc,sh} to common.mk"
else
    cat >> "$COMMON_MK" << 'EOF'

# KernelSU early-load grant (post-fs-data; no CVE, no boot patch, no soft-reboot)
PRODUCT_COPY_FILES += \
    vendor/voltage/prebuilt/common/etc/init/aurora_ksu_grant.rc:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/init/aurora_ksu_grant.rc \
    vendor/voltage/prebuilt/common/bin/aurora_ksu_grant.sh:$(TARGET_COPY_OUT_SYSTEM_EXT)/bin/aurora_ksu_grant.sh
EOF
    echo "[UPDATED] vendor/voltage/config/common.mk"
fi

UI_PATCH="$PATCH_DIR/0002-powerhub-ksu-early-load-ui.patch"
echo "=== 5/5 Powerhub: KsuEarlyLoadFragment UI ==="
if [[ -d "$POWERHUB" ]]; then
    if git -C "$POWERHUB" apply --reverse --check "$UI_PATCH" 2>/dev/null; then
        echo "[SKIP] Already applied: $(basename "$UI_PATCH")"
    elif [[ "$MODE" == "--check" ]]; then
        git -C "$POWERHUB" apply --check "$UI_PATCH"
        echo "[OK] Cleanly applicable: $(basename "$UI_PATCH")"
    else
        git -C "$POWERHUB" apply "$UI_PATCH"
        echo "[APPLIED] $(basename "$UI_PATCH")"
    fi
    if [[ "$MODE" != "--check" ]]; then
        cp -f "$PATCH_DIR/powerhub/src/com/power/hub/fragments/KsuEarlyLoadFragment.java" \
            "$POWERHUB/src/com/power/hub/fragments/KsuEarlyLoadFragment.java"
        cp -f "$PATCH_DIR/powerhub/res/xml/powerhub_ksu_early_load.xml" \
            "$POWERHUB/res/xml/powerhub_ksu_early_load.xml"
        echo "[COPIED] KsuEarlyLoadFragment.java + powerhub_ksu_early_load.xml"
    fi
else
    echo "[WARN] Missing Powerhub directory: $POWERHUB (skip UI)"
fi

echo "=== Done ($MODE) ==="
