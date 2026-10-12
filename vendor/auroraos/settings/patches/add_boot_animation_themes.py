#!/usr/bin/env python3
"""Add AuroraOS boot animation entry to Lunaris Themes settings."""
import sys
from pathlib import Path

SNIPPET = """
        <!-- AuroraOS: Evolution-X style boot animation picker -->
        <Preference
            android:key="aurora_boot_animation"
            android:title="@string/aurora_boot_animation_title"
            android:summary="@string/aurora_boot_animation_summary"
            android:fragment="com.custom.settings.fragments.BootAnimationSettings" />
"""

ANCHOR = """    <PreferenceCategory
        android:key="extras_category"
        android:title="@string/extras_category">"""


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if 'android:key="aurora_boot_animation"' in text:
        # Repair legacy broken insert (comment inside PreferenceCategory open tag).
        broken = """    <PreferenceCategory
        <!-- AuroraOS: Evolution-X style boot animation picker -->
        <Preference
            android:key="aurora_boot_animation"
            android:title="@string/aurora_boot_animation_title"
            android:summary="@string/aurora_boot_animation_summary"
            android:fragment="com.custom.settings.fragments.BootAnimationSettings" />

    android:key="extras_category"
        android:title="@string/extras_category">"""
        if broken in text:
            text = text.replace(broken, ANCHOR + SNIPPET, 1)
            path.write_text(text, encoding="utf-8")
            print(f"[bootanimation] repaired Themes entry in {path}")
            return
        print(f"[bootanimation] {path} already has boot animation entry")
        return
    if ANCHOR not in text:
        sys.exit(f"{path}: extras_category anchor not found")
    text = text.replace(ANCHOR, ANCHOR + SNIPPET, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[bootanimation] added Themes entry in {path}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(f"usage: {sys.argv[0]} <lunaris_settings_themes.xml>")
    patch(Path(sys.argv[1]))
