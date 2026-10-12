#!/usr/bin/env bash
# Apply Neotric-OS BKA-style hide; force-disable libc custom_rom_hide via stub.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
# shellcheck disable=SC1091
source "$ROOT/scripts/load-aurora-patch-toggles.sh"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
VENDOR="$ROOT/vendor/auroraos/bka-hide"

if ! patch_enabled AURORA_BKA_HIDE; then
  echo "[bka-hide] OFF AURORA_BKA_HIDE (skip)"
  exit 0
fi

python3 "$VENDOR/patches/integrate_bka_hide.py" "$SOURCE_DIR"

# frameworks res
mkdir -p "$SOURCE_DIR/frameworks/base/core/res/res/values"
cp -a "$VENDOR/frameworks/res/values/aurora_bka_config.xml" \
  "$SOURCE_DIR/frameworks/base/core/res/res/values/"
cp -a "$VENDOR/frameworks/res/values/aurora_bka_symbols.xml" \
  "$SOURCE_DIR/frameworks/base/core/res/res/values/"
echo "[bka-hide] -> aurora_bka_config/symbols.xml"

# Personalizations UI fragments + layout for keybox pref
PERS="$SOURCE_DIR/packages/apps/Settings/Personalizations"
if [[ -d "$PERS/src" ]] || patch_enabled AURORA_PERSONALIZATIONS; then
  mkdir -p "$PERS/src/com/custom/settings/fragments" "$PERS/res/layout" "$PERS/res/values" "$PERS/res/values-zh-rCN"
  cp -a "$VENDOR/settings/HideDeveloperStatusSettings.kt" "$PERS/src/com/custom/settings/fragments/"
  cp -a "$VENDOR/settings/HideAppListSettings.kt" "$PERS/src/com/custom/settings/fragments/"
  mkdir -p "$PERS/res/xml" "$PERS/res/menu"
  cp -a "$ROOT/vendor/auroraos/personalizations/res/xml/aurora_hide_list.xml" "$PERS/res/xml/" 2>/dev/null || true
  cp -a "$ROOT/vendor/auroraos/personalizations/res/menu/aurora_hide_list_menu.xml" "$PERS/res/menu/" 2>/dev/null || true
  cp -a "$VENDOR/settings/KeyboxDataPreference.java" "$PERS/src/com/custom/settings/fragments/"
  cp -a "$VENDOR/settings/PifDataPreference.java" "$PERS/src/com/custom/settings/fragments/" 2>/dev/null || true
  if [[ -f "$VENDOR/settings/res/layout/pref_with_delete.xml" ]]; then
    cp -a "$VENDOR/settings/res/layout/pref_with_delete.xml" "$PERS/res/layout/"
  fi
  # Ensure list layouts exist (reuse rom-hide layouts)
  cp -a "$ROOT/vendor/auroraos/personalizations/res/layout/aurora_rom_hide_exclude_layout.xml" \
    "$PERS/res/layout/" 2>/dev/null || true
  cp -a "$ROOT/vendor/auroraos/personalizations/res/layout/aurora_rom_hide_exclude_list_item.xml" \
    "$PERS/res/layout/" 2>/dev/null || true

  # Inject keybox import + community-fetch prefs into privacy screen (idempotent)
  PRIV_XML="$PERS/res/xml/aurora_privacy_protection.xml"
  SNIPPET="$VENDOR/settings/res/xml/aurora_keybox_category_snippet.xml"
  if [[ -f "$PRIV_XML" && -f "$SNIPPET" ]]; then
    if grep -q 'aurora_keybox_category' "$PRIV_XML"; then
      echo "[bka-hide] privacy XML already has keybox category"
    else
      python3 - "$PRIV_XML" "$SNIPPET" <<'PY'
from pathlib import Path
import sys
priv = Path(sys.argv[1])
snip = Path(sys.argv[2]).read_text(encoding="utf-8").rstrip() + "\n"
text = priv.read_text(encoding="utf-8")
marker = "    <!-- AuroraOS: keybox category injected by apply-aurora-bka-hide.sh when AURORA_BKA_HIDE=1 -->\n"
if marker in text:
    text = text.replace(marker, snip + "\n" + marker, 1)
elif "</PreferenceScreen>" in text:
    text = text.replace("</PreferenceScreen>", snip + "\n</PreferenceScreen>", 1)
else:
    raise SystemExit("privacy XML: no insertion point for keybox category")
priv.write_text(text, encoding="utf-8")
print("[bka-hide] injected keybox category into aurora_privacy_protection.xml")
PY
    fi
  else
    echo "[bka-hide] WARN: missing $PRIV_XML or snippet; keybox UI not injected"
  fi
  echo "[bka-hide] -> Personalizations HideDeveloper/HideAppList/Keybox/PIF"
fi

echo "[bka-hide] done"
