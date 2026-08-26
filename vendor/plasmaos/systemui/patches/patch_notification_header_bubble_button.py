#!/usr/bin/env python3
"""Add a sibling bubble ImageView to the LEFT of the 2025 expand pill.

Do NOT wrap expand_button in another layout: NotificationHeaderView's
HeaderTouchListener uses expand_button.getLeft() in header coordinates.
Nesting it made tap-expand fire the row click instead.
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: header bubble button"
WRAP_ID = "plasma_header_end_buttons"

ORIGINAL_INCLUDE = """    <include layout="@layout/notification_2025_expand_button"
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:layout_gravity="top|end"
        android:layout_alignParentEnd="true" />
"""

SIBLING_AND_INCLUDE = """    <!-- PlasmaOS: header bubble button -->
    <ImageView
        android:id="@+id/plasma_header_bubble_button"
        android:layout_width="@dimen/notification_2025_expand_button_pill_height"
        android:layout_height="@dimen/notification_2025_expand_button_pill_height"
        android:layout_toStartOf="@id/expand_button"
        android:layout_alignParentTop="true"
        android:layout_marginEnd="4dp"
        android:layout_marginTop="@dimen/notification_2025_margin"
        android:padding="@dimen/notification_2025_expand_button_horizontal_icon_padding"
        android:background="@drawable/notification_2025_expand_button_pill_bg"
        android:scaleType="centerInside"
        android:clickable="true"
        android:focusable="true"
        android:visibility="gone"
        android:importantForAccessibility="yes" />

    <include layout="@layout/notification_2025_expand_button"
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:layout_gravity="top|end"
        android:layout_alignParentEnd="true" />
"""


def _strip_old_wrap(text: str) -> str:
    """Undo the LinearLayout wrap from the first implementation."""
    if WRAP_ID not in text:
        return text
    start = text.find(f'android:id="@+id/{WRAP_ID}"')
    if start < 0:
        start = text.find(f"android:id=\"@+id/{WRAP_ID}\"")
    # Walk back to <LinearLayout
    lin = text.rfind("<LinearLayout", 0, start if start >= 0 else len(text))
    end = text.find("</LinearLayout>", lin if lin >= 0 else 0)
    if lin < 0 or end < 0:
        raise SystemExit("wrapped header LinearLayout not found for revert")
    end += len("</LinearLayout>")
    text = text[:lin] + ORIGINAL_INCLUDE.rstrip() + text[end:]
    text = text.replace(
        'android:layout_toStartOf="@id/plasma_header_end_buttons"',
        'android:layout_toStartOf="@id/expand_button"',
    )
    return text


def patch_header(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    text = _strip_old_wrap(text)
    if "plasma_header_bubble_button" in text and WRAP_ID not in text:
        print(f"[notif-bubbles] already patched {path.name}")
        path.write_text(text, encoding="utf-8")
        return
    if ORIGINAL_INCLUDE not in text:
        raise SystemExit(f"{path.name}: expand_button include not found")
    text = text.replace(ORIGINAL_INCLUDE, SIBLING_AND_INCLUDE, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[notif-bubbles] patched {path.name} (sibling button)")


def patch_symbols(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    text = text.replace(
        '  <java-symbol type="id" name="plasma_header_end_buttons" />\n', ""
    )
    if "plasma_header_bubble_button" in text:
        path.write_text(text, encoding="utf-8")
        print(f"[notif-bubbles] symbols already have bubble button id")
        return
    old = '  <java-symbol type="id" name="expand_button" />\n'
    if old not in text:
        raise SystemExit(f"{path.name}: expand_button java-symbol not found")
    text = text.replace(
        old, old + '  <java-symbol type="id" name="plasma_header_bubble_button" />\n', 1
    )
    path.write_text(text, encoding="utf-8")
    print(f"[notif-bubbles] patched {path.name}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <frameworks/base>")
    fb = Path(sys.argv[1])
    res = fb / "core/res/res/layout"
    patch_header(res / "notification_2025_template_header.xml")
    patch_header(res / "notification_2025_conversation_header.xml")
    patch_symbols(fb / "core/res/res/values/symbols.xml")


if __name__ == "__main__":
    main()
