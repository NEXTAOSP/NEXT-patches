#!/usr/bin/env python3
"""Play system click sound when launching apps from workspace / all-apps."""
import sys
from pathlib import Path

path = Path(sys.argv[1])
text = path.read_text(encoding="utf-8")

marker = "// AuroraOS: click sound for app icon taps"
if marker in text:
    print(f"[plasma] {path.name}: item click sound patch already applied")
    sys.exit(0)

import_anchor = "import android.view.View;"
import_add = (
    "import android.view.View;\n"
    "import android.view.SoundEffectConstants;"
)
if import_add not in text:
    if import_anchor not in text:
        sys.exit(f"{path.name}: View import anchor not found")
    text = text.replace(import_anchor, import_add, 1)

old = """    private static void onClick(View v) {
        // Make sure that rogue clicks don't get through while allapps is launching, or after the
        // view has detached (it's possible for this to happen if the view is removed mid touch).
        if (v.getWindowToken() == null) return;"""

new = """    private static void onClick(View v) {
        // AuroraOS: click sound for app icon taps (all-apps list included)
        if (v.isSoundEffectsEnabled()) {
            v.playSoundEffect(SoundEffectConstants.CLICK);
        }
        // Make sure that rogue clicks don't get through while allapps is launching, or after the
        // view has detached (it's possible for this to happen if the view is removed mid touch).
        if (v.getWindowToken() == null) return;"""

if old not in text:
    sys.exit(f"{path.name}: onClick anchor not found")

text = text.replace(old, new, 1)
path.write_text(text, encoding="utf-8")
print(f"[plasma] patched {path.name} (all-apps / workspace click sound)")
