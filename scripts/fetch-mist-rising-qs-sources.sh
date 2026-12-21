#!/usr/bin/env bash
set -euo pipefail

# Fetch pinned upstream reference trees for NEXTAOSP QS integration:
#   1. MistOS 17 frameworks_base_qpr2 (17.0)
#   2. MistOS 17 packages_apps_Mistify (17.0)
#   3. RisingOS-Revived android_frameworks_base (sixteen)

REF_DIR="${1:-$(pwd)/refs/nextaosp-qs}"
mkdir -p "$REF_DIR"

clone_or_update() {
    local name="$1"
    local url="$2"
    local branch="$3"
    local dest="$REF_DIR/$name"

    if [ -d "$dest/.git" ]; then
        echo "[fetch] Updating $name ($branch)..."
        git -C "$dest" fetch --depth=50 origin "$branch"
        git -C "$dest" checkout -B "$branch" "origin/$branch"
    else
        echo "[fetch] Cloning $name ($branch)..."
        git clone --depth=50 --branch "$branch" "$url" "$dest"
    fi
}

clone_or_update "mist-frameworks_base_qpr2" "https://github.com/Project-Mist-OS/frameworks_base_qpr2.git" "17.0"
clone_or_update "mist-packages_apps_Mistify" "https://github.com/Project-Mist-OS/packages_apps_Mistify.git" "17.0"
clone_or_update "rising-frameworks_base" "https://github.com/RisingOS-Revived/android_frameworks_base.git" "sixteen"

echo ""
echo "[verify] Checking key upstream QS files..."
for path in \
    "$REF_DIR/mist-frameworks_base_qpr2/packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/AxQsMixedGrid.kt" \
    "$REF_DIR/mist-frameworks_base_qpr2/packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/AxQsImageFill.kt" \
    "$REF_DIR/mist-frameworks_base_qpr2/packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/AxExtendedBrightness.kt" \
    "$REF_DIR/mist-packages_apps_Mistify/res/xml/mist_settings_panel_customisations.xml" \
    "$REF_DIR/rising-frameworks_base/packages/SystemUI/src/com/android/systemui/qs/QsControlsView.java"
do
    if [ -f "$path" ]; then
        echo "  [OK] $path"
    else
        echo "  [MISSING] $path" >&2
        exit 1
    fi
done

echo "[done] Reference sources ready under $REF_DIR"
