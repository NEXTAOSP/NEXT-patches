#!/usr/bin/env python3
"""Inject PlasmaOS font families into vendor/extras fonts_customization.xml."""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "</fonts-modification>"
PLASMA_NEEDLE = "<!-- PlasmaOS:"


def strip_xml_declaration(text: str) -> str:
    lines = text.splitlines()
    while lines and lines[0].strip().startswith("<?xml"):
        lines.pop(0)
    return "\n".join(lines).strip()


def strip_old_plasma_block(body: str) -> str:
    pos = body.find(PLASMA_NEEDLE)
    if pos != -1:
        body = body[:pos].rstrip()
    while True:
        lines = body.splitlines()
        if not lines:
            break
        last = lines[-1].strip()
        if last.startswith("<?xml") or last == "":
            body = "\n".join(lines[:-1]).rstrip()
            continue
        break
    return body


def patch_fonts_customization(fc_path: Path, snippet_path: Path) -> None:
    text = fc_path.read_text(encoding="utf-8")
    if MARKER not in text:
        raise SystemExit(f"{fc_path}: missing {MARKER}")

    snippet = strip_xml_declaration(snippet_path.read_text(encoding="utf-8"))
    if PLASMA_NEEDLE not in snippet:
        raise SystemExit(f"{snippet_path}: missing PlasmaOS marker comment")

    body = strip_old_plasma_block(text[: text.index(MARKER)].rstrip())
    fc_path.write_text(f"{body}\n\n{snippet}\n{MARKER}\n", encoding="utf-8")
    print(f"[artistos-fonts] patched {fc_path}")


def main() -> None:
    if len(sys.argv) != 3:
        raise SystemExit(f"usage: {sys.argv[0]} <fonts_customization.xml> <plasma_snippet.xml>")
    patch_fonts_customization(Path(sys.argv[1]), Path(sys.argv[2]))


if __name__ == "__main__":
    main()
