#!/usr/bin/env python3
"""Disable Room schema export for Settings battery usage DB (Soong has no schema dir)."""
import sys
from pathlib import Path

TARGET = Path(sys.argv[1])
text = TARGET.read_text(encoding="utf-8")
needle = "@Database(\n        entities = {"
replacement = "@Database(\n        exportSchema = false,\n        entities = {"

if "exportSchema = false" in text:
    print(f"[plasma] {TARGET.name}: exportSchema already false")
elif needle in text:
    text = text.replace(needle, replacement, 1)
    TARGET.write_text(text, encoding="utf-8")
    print(f"[plasma] patched {TARGET} (Room exportSchema=false)")
else:
    sys.exit(f"{TARGET}: @Database entities anchor not found")
