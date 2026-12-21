#!/usr/bin/env bash
set -euo pipefail

# Unified NEXTAOSP QS pipeline:
#   1. Runs scripts/port-mist-rising-qs.py (MistOS 17 Compose QS + RisingOS MixedGrid + Prism bridge)
#   2. Applies any exported/custom .patch files under patches/nextaosp/qs/01..05

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
PATCH_BASE="$REPO_ROOT/patches/nextaosp/qs"

AOSP_ROOT=""
REFS_DIR="$REPO_ROOT/refs/nextaosp-qs"
MODE="dry-run"
EXTRA_ARGS=()

while [[ $# -gt 0 ]]; do
    case "$1" in
        --root)
            AOSP_ROOT="$2"
            shift 2
            ;;
        --refs)
            REFS_DIR="$2"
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
        --export-patches)
            EXTRA_ARGS+=("--export-patches")
            shift
            ;;
        *)
            echo "Unknown option: $1" >&2
            echo "Usage: $0 --root <aosp_tree> [--refs <dir>] [--export-patches] [--dry-run | --apply | --verify]" >&2
            exit 1
            ;;
    esac
done

if [[ -z "$AOSP_ROOT" ]]; then
    echo "Error: --root <aosp_tree> is required." >&2
    exit 1
fi

echo "=== NEXTAOSP QS Pipeline ($MODE) ==="

python3 "$SCRIPT_DIR/port-mist-rising-qs.py" \
    --root "$AOSP_ROOT" \
    --refs "$REFS_DIR" \
    "${EXTRA_ARGS[@]}" \
    "--$MODE"

if [[ "$MODE" == "verify" ]]; then
    exit 0
fi

# Apply any .patch files present in stage directories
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
