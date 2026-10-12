#!/usr/bin/env python3
"""Add qs_ui_refactor aconfig flag required by Avium NewQsUI."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = 'name: "qs_ui_refactor"'
BLOCK = """flag {
    name: "qs_ui_refactor"
    namespace: "systemui"
    description: "Enables the new QS UI pipeline that follows recommended architecture and uses"
      " Compose for the UI."
    bug: "325099249"
}

"""


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text and "flag {\nflag {" not in text:
        print(f"[artistos-avium-flag] already has qs_ui_refactor in {path}")
        return
    # Repair a broken prior patch.
    text = text.replace(
        "flag {\nflag {\n    name: \"qs_ui_refactor\"",
        "flag {\n    name: \"qs_ui_refactor\"",
    )
    text = text.replace(
        "}\n\n        name: \"qs_ui_refactor_compose_fragment\"",
        "}\n\nflag {\n    name: \"qs_ui_refactor_compose_fragment\"",
    )
    if MARKER in text:
        path.write_text(text, encoding="utf-8")
        print(f"[artistos-avium-flag] repaired {path}")
        return
    anchor = 'flag {\n    name: "qs_ui_refactor_compose_fragment"'
    if anchor not in text:
        raise SystemExit(f"{path}: compose_fragment flag anchor missing")
    text = text.replace(anchor, BLOCK + anchor, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-avium-flag] patched {path}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} systemui.aconfig")
    patch(Path(sys.argv[1]))
