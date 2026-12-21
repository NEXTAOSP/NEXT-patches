#!/usr/bin/env bash
set -euo pipefail

# Stage NEXTAOSP QS Compose modules (RisingOS MixedGrid widgets + Prism bridge)
# and apply modular patches from patches/nextaosp/qs/ onto a VoltageOS 17 tree.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
PATCH_BASE="$REPO_ROOT/patches/nextaosp/qs"

AOSP_ROOT=""
MODE="dry-run"

while [[ $# -gt 0 ]]; do
    case "$1" in
        --root)
            AOSP_ROOT="$2"
            shift 2
            ;;
        --dry-run)
            MODE="dry-run"
            shift
            ;;
        --apply)
            MODE="apply"
            shift
            ;;
        --verify)
            MODE="verify"
            shift
            ;;
        *)
            echo "Unknown option: $1" >&2
            echo "Usage: $0 --root <aosp_tree> [--dry-run | --apply | --verify]" >&2
            exit 1
            ;;
    esac
done

if [[ -z "$AOSP_ROOT" ]]; then
    echo "Error: --root <aosp_tree> is required." >&2
    exit 1
fi

SYSUI_COMPOSE_DIR="$AOSP_ROOT/frameworks/base/packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose"

stage_file() {
    local src="$1"
    local dst="$2"
    if [[ "$MODE" == "apply" ]]; then
        mkdir -p "$(dirname "$dst")"
        cp -f "$src" "$dst"
        echo "[staged] $dst"
    else
        echo "[plan]   $src -> $dst"
    fi
}

echo "=== NEXTAOSP QS Pipeline ($MODE) ==="

# 1. Stage standalone Compose modules (RisingOS MixedGrid widgets + Prism QS bridge)
stage_file "$PATCH_BASE/03-rising-compose-widgets-mixedgrid/RisingQsWidgetsMixedGrid.kt" \
           "$SYSUI_COMPOSE_DIR/RisingQsWidgetsMixedGrid.kt"
stage_file "$PATCH_BASE/04-prism-qs-binding/PrismQsSurfaceBridge.kt" \
           "$SYSUI_COMPOSE_DIR/PrismQsSurfaceBridge.kt"

# 2. Apply any .patch files in stage order
for stage in \
    01-mist-ax-qs-core \
    02-mist-media-shaders-blur \
    03-rising-compose-widgets-mixedgrid \
    04-prism-qs-binding \
    05-settings-qs-studio-entry
do
    stage_dir="$PATCH_BASE/$stage"
    [[ -d "$stage_dir" ]] || continue
    target_repo="$AOSP_ROOT/frameworks/base"
    if [[ "$stage" == "05-settings-qs-studio-entry" ]]; then
        target_repo="$AOSP_ROOT/packages/apps/Settings"
    fi

    shopt -s nullglob
    for patch_file in "$stage_dir"/*.patch; do
        echo "[patch] ($stage) $(basename "$patch_file")"
        if [[ "$MODE" == "apply" ]]; then
            git -C "$target_repo" apply --check "$patch_file"
            git -C "$target_repo" apply "$patch_file"
        else
            git -C "$target_repo" apply --check "$patch_file"
        fi
    done
    shopt -u nullglob
done

echo "=== Done ($MODE) ==="
