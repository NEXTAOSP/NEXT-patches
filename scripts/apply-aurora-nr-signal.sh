#!/usr/bin/env bash
# AuroraOS: Nubia-like 5G NR signal bar thresholds (Plus switch).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE_DIR="${SOURCE_DIR:-$ROOT/source}"
VENDOR="$ROOT/vendor/auroraos"

# shellcheck source=load-aurora-patch-toggles.sh
source "$ROOT/scripts/load-aurora-patch-toggles.sh"

if ! patch_enabled AURORA_NR_SIGNAL_DISPLAY; then
  echo "[nr-signal] OFF AURORA_NR_SIGNAL_DISPLAY (skip)"
  exit 0
fi

python3 "$VENDOR/telephony/patches/patch_nr_signal_display.py" "$SOURCE_DIR"

python3 - "$SOURCE_DIR" "$VENDOR" <<'PY'
from pathlib import Path
import re
import sys

source = Path(sys.argv[1])
vendor = Path(sys.argv[2])
dash = source / "packages/apps/Settings/Personalizations/res/xml/aurora_features_dashboard.xml"
pref = '''    <com.voltage.support.preferences.SystemSettingSwitchPreference
        android:key="aurora_nr_signal_display"
        android:title="@string/aurora_nr_signal_display_title"
        android:summary="@string/aurora_nr_signal_display_summary"
        android:defaultValue="true" />
'''
if dash.is_file():
    t = dash.read_text(encoding="utf-8")
    if "aurora_nr_signal_display" not in t:
        needle = 'android:key="aurora_sb_land_cutout_reserve"'
        i = t.find(needle)
        if i >= 0:
            close = t.find("/>", i)
            t = t[: close + 2] + "\n\n" + pref + t[close + 2 :]
            dash.write_text(t, encoding="utf-8")
            print("[nr-signal] plus dashboard")
        else:
            t = t.replace("</PreferenceScreen>", pref + "</PreferenceScreen>")
            dash.write_text(t, encoding="utf-8")
            print("[nr-signal] plus dashboard appended")
    else:
        print("[nr-signal] plus dashboard already has switch")

def merge(dst: Path, src: Path) -> None:
    if not src.is_file() or not dst.is_file():
        return
    chunk = src.read_text(encoding="utf-8")
    m = re.search(
        r"<!-- AuroraOS nr signal BEGIN -->.*?<!-- AuroraOS nr signal END -->",
        chunk,
        re.S,
    )
    if not m:
        return
    block = m.group(0)
    text = dst.read_text(encoding="utf-8")
    if "<!-- AuroraOS nr signal BEGIN -->" in text:
        text = re.sub(
            r"<!-- AuroraOS nr signal BEGIN -->.*?<!-- AuroraOS nr signal END -->",
            block,
            text,
            flags=re.S,
        )
    elif "aurora_nr_signal_display_title" not in text:
        text = text.replace("</resources>", block + "\n</resources>")
    dst.write_text(text, encoding="utf-8")
    print(f"[nr-signal] strings {dst}")

pers = source / "packages/apps/Settings/Personalizations"
merge(pers / "res/values/aurora_strings.xml", vendor / "personalizations/res/values/aurora_strings.xml")
merge(
    pers / "res/values-zh-rCN/aurora_strings.xml",
    vendor / "personalizations/res/values-zh-rCN/aurora_strings.xml",
)
PY

echo "[nr-signal] apply done"
