#!/usr/bin/env python3
"""Drop Lunaris Evo MaterialControlPanel from QSFragmentCompose (Pixel / infinite grid path)."""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "AuroraOS: remove MaterialControlPanel"


def patch_compose(path: Path) -> bool:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        return False
    original = text
    text = re.sub(
        r"\nimport com\.android\.systemui\.qs\.panels\.ui\.compose\.MaterialControlPanel",
        "",
        text,
        count=1,
    )
    text = re.sub(
        r"\n\s*Element\(Elements\.MaterialControlPanel, Modifier\.fillMaxWidth\(\)\) \{\n"
        r"\s*MaterialControlPanel\(\n"
        r"\s*modifier = Modifier\n"
        r"\s*\.fillMaxWidth\(\)\n"
        r"\s*\.padding\(horizontal = qsHorizontalMargin\(\)\),\n"
        r"\s*verticalPadding = 4\.dp,\n"
        r"\s*\)\n"
        r"\s*\}",
        "",
        text,
    )
    if text == original:
        return False
    text = text.replace(
        "class QSFragmentCompose",
        f"// {MARKER}\nclass QSFragmentCompose",
        1,
    )
    path.write_text(text, encoding="utf-8")
    return True


def patch_elements(path: Path) -> bool:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        return False
    original = text
    text = re.sub(
        r"\n\s*val MaterialControlPanel = ElementKey\(\"MaterialControlPanel\"\)",
        "",
        text,
        count=1,
    )
    if text == original:
        return False
    path.write_text(text, encoding="utf-8")
    return True


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <SystemUI-src>")
    root = Path(sys.argv[1])
    changed = 0
    compose = root / "src/com/android/systemui/qs/composefragment/QSFragmentCompose.kt"
    elements = root / "src/com/android/systemui/qs/shared/ui/QuickSettings.kt"
    if compose.is_file() and patch_compose(compose):
        changed += 1
        print(f"[artistos-qs-strip] patched {compose}")
    if elements.is_file() and patch_elements(elements):
        changed += 1
        print(f"[artistos-qs-strip] patched {elements}")
    print(f"[artistos-qs-strip] {changed} file(s) updated")


if __name__ == "__main__":
    main()
