#!/usr/bin/env bash
# Apply EvolutionX-style custom UDFPS icon + Prism Engine deep integration to VoltageOS 17:
#   01: vendor/auroraos/prism-engine (SystemUdfpsSpec extension)
#   02: vendor/auroraos/prism-studio (PrismSystemBridge UDFPS read/write/image staging + UdfpsStudioActivity + Manifest + StudioActivity entry)
#   03: frameworks/base (PrismSystemTheme.Udfps + PrismUdfpsRenderer + UdfpsIconDrawable/UdfpsFpIconDrawable + DeviceEntryIconView/Binder)
#   04: packages/apps/Powerhub (powerhub_udfps.xml + EN/ZH strings)
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
PATCH_DIR="$REPO_ROOT/patches/nextaosp/udfps-prism"
SRC_ROOT="${1:-$REPO_ROOT/source-voltageos}"
MODE="${2:---apply}"

PRISM_ENGINE="$SRC_ROOT/vendor/auroraos/prism-engine"
PRISM_STUDIO="$SRC_ROOT/vendor/auroraos/prism-studio"
FW_BASE="$SRC_ROOT/frameworks/base"
POWERHUB="$SRC_ROOT/packages/apps/Powerhub"

for d in "$PRISM_ENGINE" "$PRISM_STUDIO" "$FW_BASE" "$POWERHUB"; do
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

copy_file() {
    local src="$1"
    local dst="$2"
    local label
    label="$(basename "$dst")"
    if [[ -f "$dst" ]] && cmp -s "$src" "$dst"; then
        echo "[SKIP] Already matches: $label"
        return 0
    fi
    if [[ "$MODE" == "--check" ]]; then
        echo "[OK] Would copy: $label"
    else
        mkdir -p "$(dirname "$dst")"
        cp -a "$src" "$dst"
        echo "[COPIED] $label"
    fi
}

echo "=== 1/4 prism-engine: SystemUdfpsSpec ==="
apply_patch "$PRISM_ENGINE" "$PATCH_DIR/01-prism-engine-udfps-spec.patch"

echo "=== 2/4 prism-studio: Bridge + UdfpsStudioActivity ==="
copy_file "$PATCH_DIR/files/UdfpsStudioActivity.kt" \
    "$PRISM_STUDIO/prism-studio/src/main/kotlin/org/prismengine/studio/UdfpsStudioActivity.kt"
apply_patch "$PRISM_STUDIO" "$PATCH_DIR/02-prism-studio-udfps-wiring.patch"

echo "=== 3/4 frameworks/base: SystemUI UDFPS Prism renderer ==="
copy_file "$PATCH_DIR/files/PrismUdfpsRenderer.kt" \
    "$FW_BASE/packages/SystemUI/src/com/android/systemui/prism/PrismUdfpsRenderer.kt"
apply_patch "$FW_BASE" "$PATCH_DIR/03-frameworks-base-udfps-prism.patch"

echo "=== 4/4 Powerhub: UDFPS Studio entry & strings ==="
apply_patch "$POWERHUB" "$PATCH_DIR/04-powerhub-udfps-prism-xml.patch"
if [[ "$MODE" != "--check" ]]; then
    python3 - "$POWERHUB" <<'PY'
from pathlib import Path
import sys

powerhub = Path(sys.argv[1])
entries = [
    (
        powerhub / "res/values/powerhub_strings.xml",
        """    <!-- Prism UDFPS Studio -->
    <string name="udfps_prism_studio_title">Fingerprint icon studio (Prism)</string>
    <string name="udfps_prism_studio_summary">Pick custom image and customize size, tint, opacity, corner mask, offset, rotation, AOD, and pulse animation</string>
""",
    ),
    (
        powerhub / "res/values-zh/powerhub_strings.xml",
        """    <!-- Prism UDFPS Studio -->
    <string name="udfps_prism_studio_title">指纹图标工坊（Prism）</string>
    <string name="udfps_prism_studio_summary">自选图片，并调节尺寸、着色、透明度、圆角遮罩、偏移、旋转、息屏 AOD 与呼吸动效</string>
""",
    ),
]
for path, block in entries:
    text = path.read_text(encoding="utf-8")
    if "udfps_prism_studio_title" in text:
        print(f"[SKIP] Strings already present: {path.relative_to(powerhub)}")
        continue
    assert "</resources>" in text, f"Missing </resources> in {path}"
    path.write_text(text.replace("</resources>", "\n" + block + "\n</resources>", 1), encoding="utf-8")
    print(f"[PATCHED] Added strings: {path.relative_to(powerhub)}")
PY
fi

echo "=== Done ($MODE) ==="
