#!/usr/bin/env python3
"""Drop Smartspacer SDK dep when vendor module is absent (Lunaris tree without sdk-client)."""
import re
import sys
from pathlib import Path

bp = Path(sys.argv[1])
text = bp.read_text(encoding="utf-8")
changed = False

if '"Smartspacer_sdk-client",' in text:
    text = text.replace('        "Smartspacer_sdk-client",\n', "")
    changed = True

# exclude_srcs + ** globs breaks Soong; drop smartspacer sources from tree instead.

if changed:
    bp.write_text(text, encoding="utf-8")
    print(f"[plasma] patched {bp} (strip Smartspacer SDK)")
else:
    print(f"[plasma] {bp.name}: Smartspacer SDK already stripped")
