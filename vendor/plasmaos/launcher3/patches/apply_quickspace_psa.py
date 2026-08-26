#!/usr/bin/env python3
"""Force PlasmaOS Quickspace PSA arrays into Launcher3 cr_strings (EN + zh-rCN)."""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]  # vendor/plasmaos/launcher3
PATCHES = Path(__file__).resolve().parent


def extract_arrays(snippet: str) -> dict[str, str]:
    out: dict[str, str] = {}
    for name in ("quickspace_psa_midnight", "quickspace_psa_random"):
        m = re.search(
            rf'(    <string-array name="{name}">.*?</string-array>)',
            snippet,
            re.S,
        )
        if not m:
            raise SystemExit(f"missing {name} in snippet")
        out[name] = m.group(1)
    return out


def replace_arrays(text: str, arrays: dict[str, str]) -> str:
    for name, block in arrays.items():
        pat = re.compile(
            rf'    <string-array name="{name}">.*?</string-array>',
            re.S,
        )
        if not pat.search(text):
            raise SystemExit(f"{name} not found in target")
        text = pat.sub(block, text, count=1)
    return text


def main() -> None:
    if len(sys.argv) < 2:
        raise SystemExit(f"usage: {sys.argv[0]} <SOURCE_DIR>")
    source = Path(sys.argv[1])
    l3 = source / "packages/apps/Launcher3/res"

    en_arrays = extract_arrays((PATCHES / "quickspace_psa_en.xml").read_text(encoding="utf-8"))
    zh_arrays = extract_arrays((PATCHES / "quickspace_psa_zh.xml").read_text(encoding="utf-8"))

    en_path = l3 / "values/cr_strings.xml"
    if not en_path.is_file():
        print(f"[plasma-psa] 跳过: 无 {en_path}（Voltage/非 Lunaris Launcher3）")
        return
    en_text = replace_arrays(en_path.read_text(encoding="utf-8"), en_arrays)
    en_path.write_text(en_text, encoding="utf-8")
    print(f"[plasma-psa] patched {en_path}")

    zh_path = l3 / "values-zh-rCN/cr_strings.xml"
    vendor_zh = ROOT / "res/values-zh-rCN/cr_strings.xml"
    if vendor_zh.is_file():
        zh_text = replace_arrays(vendor_zh.read_text(encoding="utf-8"), zh_arrays)
    elif zh_path.is_file():
        zh_text = replace_arrays(zh_path.read_text(encoding="utf-8"), zh_arrays)
    else:
        zh_text = (
            '<?xml version="1.0" encoding="utf-8"?>\n'
            '<resources xmlns:xliff="urn:oasis:names:tc:xliff:document:1.2">\n\n'
            + zh_arrays["quickspace_psa_midnight"]
            + "\n"
            + zh_arrays["quickspace_psa_random"]
            + "\n\n</resources>\n"
        )
    zh_path.parent.mkdir(parents=True, exist_ok=True)
    zh_path.write_text(zh_text, encoding="utf-8")
    print(f"[plasma-psa] wrote {zh_path}")


if __name__ == "__main__":
    main()
