#!/usr/bin/env python3
"""Undo the mistaken PowerHub Misc host for privexec lists.

Lists stay on 安装与调试; only the picker UI clones Hide App List.
MARKER that we remove: AuroraOS: privexec lists on PowerHub Misc
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: privexec lists on PowerHub Misc"


def unpatch_xml(path: Path) -> None:
    if not path.is_file():
        return
    text = path.read_text(encoding="utf-8")
    if MARKER not in text:
        print(f"[privexec] {path.name} already without PowerHub lists")
        return
    start = text.find(f"    <!-- {MARKER} -->")
    end = text.find('    <Preference\n        android:key="button_category"')
    if start < 0 or end < 0 or end <= start:
        raise SystemExit(f"{path}: cannot reverse PowerHub misc XML insert")
    text = text[:start] + text[end:]
    path.write_text(text, encoding="utf-8")
    print(f"[privexec] restored {path.name}")


def unpatch_java(path: Path) -> None:
    if not path.is_file():
        return
    text = path.read_text(encoding="utf-8")
    if MARKER not in text:
        print(f"[privexec] {path.name} already without PowerHub lists")
        return
    old = """        addPreferencesFromResource(R.xml.powerhub_misc);
        // AuroraOS: privexec lists on PowerHub Misc
        com.custom.settings.fragments.AuroraPrivexecListsHelper.bind(this);

        final ContentResolver resolver = getContentResolver();
"""
    new = """        addPreferencesFromResource(R.xml.powerhub_misc);

        final ContentResolver resolver = getContentResolver();
"""
    if old not in text:
        raise SystemExit(f"{path}: cannot reverse MiscSettings bind")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[privexec] restored {path.name}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <packages/apps/Settings>")
    settings = Path(sys.argv[1])
    unpatch_xml(settings / "Powerhub/res/xml/powerhub_misc.xml")
    unpatch_java(settings / "Powerhub/src/com/power/hub/fragments/MiscSettings.java")


if __name__ == "__main__":
    main()
