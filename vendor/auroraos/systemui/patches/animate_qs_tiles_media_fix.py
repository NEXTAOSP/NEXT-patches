#!/usr/bin/env python3
"""Align AnimateQsTilesViewModel with Avium MediaInRowInLandscapeViewModel.Factory."""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "AuroraOS: avium media row factory"


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[artistos-animate-qs] already patched {path}")
        return
    new_text, count = re.subn(
        r"mediaInRowInLandscapeViewModelFactory\.create\(\s*"
        r"(LOCATION_QQS|LOCATION_QS)\s*,\s*[^)]+\)",
        r"mediaInRowInLandscapeViewModelFactory.create(\1)",
        text,
    )
    if count == 0:
        print(f"[artistos-animate-qs] no changes in {path}")
        return
    new_text = new_text.replace(
        "class AnimateQsTilesViewModel",
        f"// {MARKER}\nclass AnimateQsTilesViewModel",
        1,
    )
    path.write_text(new_text, encoding="utf-8")
    print(f"[artistos-animate-qs] patched {path} ({count} call(s))")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} AnimateQsTilesViewModel.kt")
    patch(Path(sys.argv[1]))
