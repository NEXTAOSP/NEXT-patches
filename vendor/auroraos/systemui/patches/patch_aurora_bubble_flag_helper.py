#!/usr/bin/env python3
"""Enable launcher-style create-any-bubble (Avium 消息气泡).

Voltage aconfig flags enable_create_any_bubble / enable_bubble_anything are
off. BubbleController.expandStackAndSelectBubble(Intent) returns immediately
when BubbleFlagHelper.enableCreateAnyBubble() is false, so IBubbles.showAppBubble
is a no-op. Avium turns the platform flag on; we force the helper true.

MARKER: AuroraOS: enable create-any-bubble
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: enable create-any-bubble"

OLD = """    public static boolean enableCreateAnyBubble() {
        return enableBubbleAnything() || Flags.enableCreateAnyBubble();
    }
"""

NEW = f"""    public static boolean enableCreateAnyBubble() {{
        // {MARKER}: Avium/launcher 消息气泡. Voltage aconfig is off;
        // BubbleController.expandStackAndSelectBubble(Intent) no-ops without this.
        return true;
    }}
"""


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <frameworks/base>")
    path = (
        Path(sys.argv[1])
        / "libs/WindowManager/Shell/shared/src/com/android/wm/shell/shared/bubbles/BubbleFlagHelper.java"
    )
    if not path.is_file():
        raise SystemExit(f"missing {path}")
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[notif-bubbles] already patched {path.name}")
        return
    if OLD not in text:
        raise SystemExit(f"{path.name}: enableCreateAnyBubble() body not found")
    path.write_text(text.replace(OLD, NEW, 1), encoding="utf-8")
    print(f"[notif-bubbles] patched {path.name}")


if __name__ == "__main__":
    main()
