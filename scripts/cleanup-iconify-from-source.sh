#!/usr/bin/env bash
# Remove all AuroraAOSP Iconify integration from source/ and stale out/ artifacts.
# See vendor/auroraos/disabled/iconify/README.md
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
AURORAOS="$ROOT/vendor/auroraos"

if [[ ! -d "$SOURCE_DIR/build" ]]; then
  echo "[cleanup-iconify] 跳过: source/ 未就绪"
  exit 0
fi

removed=0

rm_tree() {
  local p="$1"
  if [[ -e "$p" ]]; then
    rm -rf "$p"
    echo "[cleanup-iconify] removed $p"
    removed=1
  fi
}

rm_file() {
  local p="$1"
  if [[ -f "$p" ]]; then
    rm -f "$p"
    echo "[cleanup-iconify] removed $p"
    removed=1
  fi
}

# Vendor Iconify tree (RRO + prebuilt APK + native libs)
rm_tree "$SOURCE_DIR/vendor/auroraos/iconify"
rm_tree "$ROOT/vendor/auroraos/iconify"

# Settings Personalizations (legacy)
PERS="$SOURCE_DIR/packages/apps/Settings/Personalizations"
rm_file "$PERS/src/com/custom/settings/fragments/IconifyCustomization.java"
rm_file "$PERS/res/xml/aurora_iconify.xml"

# Stale install / soong outputs (safe if missing)
OUT="$SOURCE_DIR/out/target/product/cerro"
rm_tree "$OUT/system_ext/priv-app/IconifyPrebuilt"
rm_tree "$OUT/system_ext/bin/priv-app/IconifyPrebuilt"
for pkg in IconifyOverlayQS IconifyOverlayStatusBar IconifyOverlayVolume IconifyOverlayColors; do
  rm_tree "$OUT/system_ext/overlay/${pkg}.apk"
  rm_tree "$OUT/system_ext/overlay/$pkg"
done
rm_tree "$SOURCE_DIR/out/soong/.intermediates/vendor/auroraos/iconify"
rm_tree "$SOURCE_DIR/out/soong/.intermediates/provenance_metadata/vendor/auroraos/iconify"

# Broader stale out/ sweep (soong intermediates, obj, symbols)
if [[ -d "$SOURCE_DIR/out" ]]; then
  while IFS= read -r -d '' p; do
    rm_tree "$p"
  done < <(
    find "$SOURCE_DIR/out" \
      \( -ipath '*IconifyPrebuilt*' -o -ipath '*IconifyOverlay*' \
         -o -ipath '*/vendor/auroraos/iconify/*' -o -ipath '*aurora_iconify*' \
         -o -ipath '*/obj/FAKE/iconify_*' \) \
      -print0 2>/dev/null || true
  )
fi

# Strip IconifyPrebuilt / iconify.mk from product makefiles if a prior apply left them
python3 - "$ROOT" "$SOURCE_DIR" <<'PY'
import re
import sys
from pathlib import Path

root = Path(sys.argv[1])
source = Path(sys.argv[2])
changed = False

mk_globs = list(root.glob("vendor/auroraos/product/*.mk"))
mk_globs += list(root.glob("devices/**/*.mk"))
mk_globs += list(source.glob("vendor/auroraos/product/*.mk"))
mk_globs += list(source.glob("device/nubia/cerro/*.mk"))
mk_globs += list(source.glob("vendor/extras/config.mk"))
mk_globs += list(source.glob("vendor/addons/config.mk"))

patterns = [
    (re.compile(r"^\s*\$\(call inherit-product[^\n]*iconify[^\n]*\)\s*\n", re.M | re.I), ""),
    (re.compile(r"^\s*\$\(call inherit-product-if-exists[^\n]*iconify[^\n]*\)\s*\n", re.M | re.I), ""),
    (re.compile(r"^\s*#.*[Ii]conify.*\n", re.M), ""),
    (re.compile(r"^\s*PRODUCT_PACKAGES\s*\+?=\s*\\\s*\n(?:\s*Iconify[^\n]*\\\s*\n)*\s*Iconify[^\n]*\n", re.M), ""),
    (re.compile(r"^\s*Iconify[A-Za-z0-9_]+\s*\\\s*\n", re.M), ""),
    (re.compile(r"^\s*Iconify[A-Za-z0-9_]+\s*\n", re.M), ""),
    (re.compile(r"^\s*vendor/auroraos/iconify\s*\\\s*\n", re.M), ""),
]

for path in sorted(set(mk_globs)):
    if not path.is_file():
        continue
    text = path.read_text(encoding="utf-8")
    if "iconify" not in text.lower() and "Iconify" not in text:
        continue
    new = text
    for pat, repl in patterns:
        new = pat.sub(repl, new)
    # Drop orphan trailing backslashes on PRODUCT_PACKAGES blocks
    new = re.sub(r"(PRODUCT_PACKAGES\s*\+=\s*\\)\s*\n(\s*[^\\#\s])", r"\1\n\2", new)
    if new != text:
        path.write_text(new, encoding="utf-8")
        print(f"[cleanup-iconify] stripped Iconify refs from {path}")
        changed = True

bp_paths = [
    source / "vendor/auroraos/iconify/prebuilt/Android.bp",
    source / "device/nubia/cerro/prebuilts/apps/Android.bp",
    root / "devices/nubia/cerro/prebuilts/apps/Android.bp",
]
block_re = re.compile(
    r"\nandroid_app_import\s*\{[^{}]*name:\s*\"IconifyPrebuilt\"[^{}]*\}\n",
    re.S,
)
for path in bp_paths:
    if not path.is_file():
        continue
    text = path.read_text(encoding="utf-8")
    if "IconifyPrebuilt" not in text:
        continue
    new = block_re.sub("\n", text)
    if new != text:
        path.write_text(new, encoding="utf-8")
        print(f"[cleanup-iconify] removed IconifyPrebuilt from {path}")
        changed = True

sys.exit(0)
PY

# SettingsGateway: drop IconifyCustomization if still registered
GW="$SOURCE_DIR/packages/apps/Settings/src/com/android/settings/core/gateway/SettingsGateway.java"
if [[ -f "$GW" ]]; then
  python3 - "$GW" <<'PY'
import sys
from pathlib import Path

path = Path(sys.argv[1])
text = path.read_text(encoding="utf-8")
stale = (
    "import com.custom.settings.fragments.IconifyCustomization;\n",
    "            IconifyCustomization.class.getName(),\n",
)
new = text
for s in stale:
    new = new.replace(s, "")
if new != text:
    path.write_text(new, encoding="utf-8")
    print(f"[cleanup-iconify] cleaned IconifyCustomization from {path}")
PY
fi

if [[ "$removed" -eq 0 ]]; then
  echo "[cleanup-iconify] 无 Iconify 残留（或已清理）"
else
  echo "[cleanup-iconify] 完成；建议下次全量编译前: cd source && m installclean 或删 out/target/product/cerro 后重编"
fi
