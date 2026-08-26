#!/usr/bin/env python3
"""PlasmaOS: brand Lunaris Launcher3 as PlasmaAOSP Launcher."""
from __future__ import annotations

import re
import shutil
import sys
from pathlib import Path

MARKER = "PlasmaOS: Lunaris launcher branding"
ROOT = Path(__file__).resolve().parents[1]
BRANDING = ROOT / "branding" / "res"
APP_NAME_EN = "PlasmaAOSP Launcher"


def copy_branding_res(launcher: Path) -> None:
    for src in BRANDING.rglob("*.xml"):
        rel = src.relative_to(BRANDING)
        dst = launcher / "res" / rel
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, dst)
        print(f"[plasma-launcher-brand] -> {dst}")


def patch_app_name(path: Path, name: str) -> None:
    if not path.is_file():
        return
    text = path.read_text(encoding="utf-8")
    if MARKER in text and name in text:
        print(f"[plasma-launcher-brand] already patched {path.name}")
        return
    text2 = re.sub(
        r'<string name="app_name"[^>]*>.*?</string>',
        f'<string name="app_name" translatable="false">{name}</string>'
        f'<!-- {MARKER} -->',
        text,
        count=1,
        flags=re.S,
    )
    if "derived_app_name" in text2:
        text2 = re.sub(
            r'<string name="derived_app_name"[^>]*>.*?</string>',
            '<string name="derived_app_name" translatable="false">@string/app_name</string>',
            text2,
            count=1,
            flags=re.S,
        )
    path.write_text(text2, encoding="utf-8")
    print(f"[plasma-launcher-brand] patched {path}")


def rebrand_user_visible(launcher: Path) -> None:
    patterns = (
        (re.compile(r"\bLunarisAOSP\b"), "PlasmaAOSP"),
        (re.compile(r"\bLunaris AOSP\b"), "PlasmaAOSP"),
        (re.compile(r"\bLunaris\b"), "PlasmaAOSP"),
    )
    skip_names = {"plasma_launcher_branding.xml", "strings.xml"}
    for path in launcher.rglob("*"):
        if path.name in skip_names:
            continue
        if path.suffix not in {".xml", ".java", ".kt", ".properties"}:
            continue
        if "test" in path.parts:
            continue
        text = path.read_text(encoding="utf-8", errors="replace")
        new = text
        for pat, repl in patterns:
            new = pat.sub(repl, new)
        if new != text:
            path.write_text(new, encoding="utf-8")
            print(f"[plasma-launcher-brand] rebrand {path.relative_to(launcher)}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <packages/apps/Launcher3>")
    launcher = Path(sys.argv[1])
    copy_branding_res(launcher)
    patch_app_name(launcher / "res/values/strings.xml", APP_NAME_EN)
    patch_app_name(launcher / "res/values-zh-rCN/strings.xml", "PlasmaAOSP 桌面")
    qs = launcher / "quickstep/res/values/strings.xml"
    if qs.is_file():
        text = qs.read_text(encoding="utf-8")
        if 'name="derived_app_name"' in text:
            text = re.sub(
                r'<string name="derived_app_name"[^>]*>.*?</string>',
                f'<string name="derived_app_name" translatable="false">{APP_NAME_EN}</string>',
                text,
                count=1,
                flags=re.S,
            )
            qs.write_text(text, encoding="utf-8")
            print(f"[plasma-launcher-brand] patched {qs}")
    rebrand_user_visible(launcher)


if __name__ == "__main__":
    main()
