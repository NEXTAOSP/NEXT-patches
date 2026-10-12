#!/usr/bin/env python3
"""Move privacy toggles from Lunaris System (miscellaneous) to AuroraOS Privacy Protection."""
import re
import sys
from pathlib import Path

SPOOFING_MARKER = "<!-- AuroraOS: spoofing toggles moved to Privacy Protection -->"
SENSOR_MARKER = "<!-- AuroraOS: sensor block moved to Privacy Protection -->"


def remove_spoofing_category(text: str) -> tuple[str, bool]:
    if SPOOFING_MARKER in text:
        return text, False
    pattern = re.compile(
        r"\n\s*<PreferenceCategory\s*\n\s*android:title=\"@string/miscellaneous_spoofing_category\">"
        r"[\s\S]*?</PreferenceCategory>\s*",
        re.MULTILINE,
    )
    new_text, n = pattern.subn("\n" + SPOOFING_MARKER + "\n\n", text, count=1)
    return new_text, n == 1


def remove_sensor_block(text: str) -> tuple[str, bool]:
    if SENSOR_MARKER in text:
        return text, False
    pattern = re.compile(
        r"\n\s*<!-- Sensor block per package -->\s*\n\s*<Preference\s*\n"
        r"\s*android:key=\"sensor_block_settings\"[\s\S]*?SensorBlock\"/>",
        re.MULTILINE,
    )
    new_text, n = pattern.subn("\n" + SENSOR_MARKER + "\n", text, count=1)
    return new_text, n == 1


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <lunaris_settings_miscellaneous.xml>")
    path = Path(sys.argv[1])
    text = path.read_text(encoding="utf-8")
    changed = False

    text, removed = remove_spoofing_category(text)
    if removed:
        changed = True
        print(f"[plasma] removed spoofing category from {path.name}")

    text, removed = remove_sensor_block(text)
    if removed:
        changed = True
        print(f"[plasma] removed sensor block from {path.name}")

    if not changed:
        print(f"[plasma] {path.name}: privacy toggles already removed from miscellaneous")
    else:
        path.write_text(text, encoding="utf-8")


if __name__ == "__main__":
    main()
