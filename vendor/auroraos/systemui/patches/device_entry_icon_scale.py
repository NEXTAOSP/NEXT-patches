#!/usr/bin/env python3
"""Remove global UDFPS icon scale from DeviceEntryIconView (prebuilt scale is in UdfpsFpIconDrawable)."""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "// AuroraOS: udfps lock icon scale"
BLOCK_RE = re.compile(
    rf"\n\s*{re.escape(MARKER)}.*?iconView\.scaleY = udfpsScale\n\s*\}}\n",
    re.DOTALL,
)


def patch(path: Path) -> bool:
    text = path.read_text(encoding="utf-8")
    if MARKER not in text:
        print(f"[plasma-udfps] no global scale block in {path}")
        return False
    new_text, n = BLOCK_RE.subn("\n", text, count=1)
    if n != 1:
        raise SystemExit(f"{path}: could not remove udfps scale block")
    path.write_text(new_text, encoding="utf-8")
    print(f"[plasma-udfps] removed global scale from {path}")
    return True


def main() -> None:
    patch(Path(sys.argv[1]))


if __name__ == "__main__":
    main()
