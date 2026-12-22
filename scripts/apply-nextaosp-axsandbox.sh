#!/usr/bin/env bash
set -euo pipefail

# Unified NEXTAOSP AxSandbox wiring script:
#   - Optionally clones/updates NEXTAOSP/vendor_axion_sandbox (17) & packages_apps_AxSandbox (17)
#   - Stages AIDL/Parcelable & SystemUI AxAppLockerHelper files
#   - Idempotently wires manifest, vendor/voltage, and frameworks/base (Core, Services,
#     NetworkPolicy, SettingsProvider, WM, and SystemUI)

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

AOSP_ROOT=""
MODE="dry-run"
SYNC_REPOS=0

while [[ $# -gt 0 ]]; do
    case "$1" in
        --root)
            AOSP_ROOT="$2"
            shift 2
            ;;
        --sync-repos)
            SYNC_REPOS=1
            shift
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
            echo "Usage: $0 --root <nextaosp_tree> [--sync-repos] [--dry-run | --apply | --verify]" >&2
            exit 1
            ;;
    esac
done

if [[ -z "$AOSP_ROOT" ]]; then
    echo "Error: --root <nextaosp_tree> is required." >&2
    exit 1
fi

clone_or_update() {
    local rel_path="$1"
    local repo_url="$2"
    local branch="$3"
    local dest="$AOSP_ROOT/$rel_path"

    if [[ "$MODE" != "apply" ]]; then
        if [[ -d "$dest/.git" ]]; then
            echo "[PLAN-SYNC] Update $rel_path ($branch)"
        else
            echo "[PLAN-SYNC] Clone $repo_url ($branch) -> $dest"
        fi
        return 0
    fi

    if [[ -d "$dest/.git" ]]; then
        echo "[SYNC] Updating $rel_path ($branch)..."
        git -C "$dest" fetch origin "$branch"
        git -C "$dest" checkout -B "$branch" "origin/$branch"
    else
        echo "[SYNC] Cloning $repo_url ($branch) -> $dest..."
        mkdir -p "$(dirname "$dest")"
        git clone --branch "$branch" "$repo_url" "$dest"
    fi
}

echo "=== NEXTAOSP AxSandbox Integration ($MODE) ==="

if [[ "$SYNC_REPOS" -eq 1 && "$MODE" != "verify" ]]; then
    clone_or_update "vendor/axion/sandbox" "https://github.com/NEXTAOSP/vendor_axion_sandbox.git" "17"
    clone_or_update "packages/apps/AxSandbox" "https://github.com/NEXTAOSP/packages_apps_AxSandbox.git" "17"
fi

python3 "$SCRIPT_DIR/apply-nextaosp-axsandbox.py" \
    --root "$AOSP_ROOT" \
    "--$MODE"

echo "=== Done ($MODE) ==="
