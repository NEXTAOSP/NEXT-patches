#!/usr/bin/env bash
# Apply VoltageOS 17 Prism Engine hooks (Items 1-4):
#   01: frameworks/native Region Glass v2 + BlurFilter vibrancy merge + HWC empty-blur-regions fix
#   02: frameworks/base ResourcesImpl global icon hook + SplashscreenContentDrawer + WallpaperManagerService motion hooks
#   03: frameworks/base Liquid Glass v2 SystemUI (PrismLiquidGlass, PrismQsElementGlass, PrismGlassStartable + CoreStartable binding, QS/Notification hooks)
#   04: frameworks/base Volume Panel & Compose Power Menu Prism hooks + SystemUI resources/sources
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
PATCH_DIR="$REPO_ROOT/patches/voltage17"
SRC_ROOT="${1:-$PWD}"
MODE="${2:---apply}"

FW_NATIVE="$SRC_ROOT/frameworks/native"
FW_BASE="$SRC_ROOT/frameworks/base"

if [[ ! -d "$FW_NATIVE" || ! -d "$FW_BASE" ]]; then
    echo "Usage: $0 <voltageos17_source_root> [--check|--apply]"
    echo "Error: Could not find frameworks/native and frameworks/base under: $SRC_ROOT"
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

echo "=== 1/4 frameworks/native: Region Glass v2 + HWC fix ==="
apply_patch "$FW_NATIVE" "$PATCH_DIR/01-frameworks_native-region-glass-v2-and-hwc-fix.patch"

echo "=== 2/4 frameworks/base: ResourcesImpl + Motion hooks ==="
apply_patch "$FW_BASE" "$PATCH_DIR/02-frameworks_base-resources-and-motion-hooks.patch"

echo "=== 3/4 frameworks/base: Liquid Glass v2 SystemUI ==="
if [[ "$MODE" != "--check" ]]; then
    python3 - "$REPO_ROOT" "$FW_BASE" << 'PYEOF'
import os, sys
repo_root, fw_base = sys.argv[1], sys.argv[2]
raw = open(os.path.join(repo_root, "patches/uwu/liquid-glass-v2/frameworks-base-systemui-glass-v2.patch")).read()
for target_name in ("PrismLiquidGlass.kt", "PrismQsElementGlass.kt"):
    dst = os.path.join(fw_base, "packages/SystemUI/src/com/android/systemui/prism", target_name)
    if os.path.exists(dst):
        print(f"[SKIP] Already present: {target_name}")
        continue
    for sec in raw.split("diff --git ")[1:]:
        if target_name in sec.splitlines()[0]:
            lines = []
            in_hunk = False
            for ln in sec.splitlines():
                if ln.startswith("@@ "):
                    in_hunk = True
                    continue
                if in_hunk and ln.startswith("+"):
                    lines.append(ln[1:])
            os.makedirs(os.path.dirname(dst), exist_ok=True)
            with open(dst, "w") as out:
                out.write("\n".join(lines) + "\n")
            print(f"[EXTRACTED] {target_name}")
            break
PYEOF
fi
apply_patch "$FW_BASE" "$PATCH_DIR/03-frameworks_base-liquid-glass-v2-systemui.patch"

echo "=== 4/4 frameworks/base: Volume Panel & Power Menu Prism ==="
if [[ "$MODE" != "--check" ]]; then
    cp -a "$REPO_ROOT/vendor/auroraos/volume-power-prism/systemui/res/." "$FW_BASE/packages/SystemUI/res/"
    cp -a "$REPO_ROOT/vendor/auroraos/volume-power-prism/systemui/src/." "$FW_BASE/packages/SystemUI/src/"
    # Bridge VoltageOS native advanced_reboot_secured into AuroraPowerMenuConfig.kt
    python3 - "$FW_BASE/packages/SystemUI/src/com/android/systemui/globalactions/compose/AuroraPowerMenuConfig.kt" << 'PYEOF'
import sys
p = sys.argv[1]
s = open(p).read()
if '"advanced_reboot_secured"' not in s:
    old = """    @JvmStatic
    fun isAdvancedRebootSecuredAllowed(context: Context): Boolean =
        Settings.Secure.getIntForUser(
            context.contentResolver,
            SETTING_ADVANCED_REBOOT_SECURED,
            0,
            UserHandle.USER_CURRENT,
        ) == 1"""
    new = old + """ || Settings.Secure.getIntForUser(
            context.contentResolver,
            "advanced_reboot_secured",
            0,
            UserHandle.USER_CURRENT,
        ) == 1"""
    if old in s:
        open(p, "w").write(s.replace(old, new, 1))
        print("[PATCHED] AuroraPowerMenuConfig.kt bridged to VoltageOS advanced_reboot_secured")
PYEOF
    echo "[COPIED] volume-power-prism SystemUI res/ & src/"
fi
apply_patch "$FW_BASE" "$PATCH_DIR/04-frameworks_base-volume-power-prism.patch"

echo "=== All VoltageOS 17 Prism hooks ready! ==="
echo "Remember: build and flash BOTH systemimage and systemextimage together for Region Glass v2."
EOF
