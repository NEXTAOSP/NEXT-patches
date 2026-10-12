#!/usr/bin/env python3
import sys
from pathlib import Path

path = Path(sys.argv[1])
text = path.read_text(encoding="utf-8")
needle = '        val BrightnessSlider = ElementKey("BrightnessSlider")\n'
insert = needle + '        val InfinityModule = ElementKey("InfinityModule")\n'
if "InfinityModule" not in text:
    if needle not in text:
        sys.exit(f"{path}: BrightnessSlider anchor not found")
    text = text.replace(needle, insert, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[plasma] patched {path.name} (InfinityModule element)")
else:
    print(f"[plasma] {path.name} already has InfinityModule")
