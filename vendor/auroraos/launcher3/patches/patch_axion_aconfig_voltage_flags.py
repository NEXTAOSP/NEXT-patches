#!/usr/bin/env python3
"""Inject Voltage-only aconfig flags required by frameworks iconloaderlib."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: force_monochrome_app_icons_adapt_colors"
FLAG_BLOCK = '''
flag {
  name: "force_monochrome_app_icons_adapt_colors"
  namespace: "launcher"
  description: "Adapt colors for monochromatic icons, only valid if force_monochrome_app_icons is enabled"
  bug: "418850749"
  metadata {
    purpose: PURPOSE_BUGFIX
  }
}
'''


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <Launcher3 root>")
    path = Path(sys.argv[1]) / "aconfig" / "launcher.aconfig"
    text = path.read_text(encoding="utf-8")
    if "force_monochrome_app_icons_adapt_colors" in text:
        print(f"[axion-aconfig] skip {path.name}")
        return
    anchor = '  name: "force_monochrome_app_icons"\n'
    if anchor not in text:
        raise SystemExit(f"{path}: force_monochrome_app_icons anchor missing")
    # Insert after the full force_monochrome_app_icons flag block
    idx = text.find(anchor)
    end = text.find("\nflag {", idx + 1)
    if end < 0:
        raise SystemExit(f"{path}: cannot find next flag after monochrome")
    text = text[:end] + "\n" + FLAG_BLOCK + text[end:]
    path.write_text(text, encoding="utf-8")
    print(f"[axion-aconfig] patched {path}")


if __name__ == "__main__":
    main()
