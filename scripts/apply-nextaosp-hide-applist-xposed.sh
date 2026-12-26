#!/usr/bin/env bash
# Add "Auto-hide Xposed modules" to the Spoofing -> Hidden apps page.
#   0001: frameworks/base (HideAppListUtils/Cache/Service, ComputerEngine, Settings key + validator)
#   0002: packages/apps/Powerhub (Hidden apps page toggle, list rows, EN/ZH strings)
#
# The feature builds on the existing HideAppList base (committed in the NEXTAOSP
# forks) and is intentionally not registered in build-nextaosp.sh SERIES.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
PATCH_DIR="$REPO_ROOT/patches/nextaosp/hide-applist-xposed"
SRC_ROOT=""
MODE="--apply"
for arg in "$@"; do
    case "$arg" in
        --check|--apply) MODE="$arg" ;;
        *) SRC_ROOT="$arg" ;;
    esac
done
SRC_ROOT="${SRC_ROOT:-$REPO_ROOT/source-voltageos}"

FW_BASE="$SRC_ROOT/frameworks/base"
POWERHUB="$SRC_ROOT/packages/apps/Powerhub"

for d in "$FW_BASE" "$POWERHUB"; do
    if [[ ! -d "$d" ]]; then
        echo "Usage: $0 <voltageos17_source_root> [--check|--apply]" >&2
        echo "Error: Missing directory: $d" >&2
        exit 1
    fi
done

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

echo "=== 1/2 frameworks/base: Xposed detection + effective hidden list ==="
apply_patch "$FW_BASE" "$PATCH_DIR/0001-frameworks-base-hide-applist-xposed.patch"

echo "=== 2/2 packages/apps/Powerhub: Hidden apps toggle + strings ==="
apply_patch "$POWERHUB" "$PATCH_DIR/0002-powerhub-hide-applist-xposed.patch"

echo "=== Done ($MODE) ==="
