#!/usr/bin/env python3
"""Expose launcher-style app bubbles (showAppBubble) to SystemUI."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: app bubble from notifications"


def patch_bubbles_interface(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[notif-bubbles] already patched {path.name}")
        return
    old = """    void expandStackAndSelectBubble(Bubble bubble);

    /**
     * This method has different behavior depending on:
"""
    new = f"""    void expandStackAndSelectBubble(Bubble bubble);

    /**
     * {MARKER}: same path as launcher long-press 消息气泡
     * (IBubbles.showAppBubble / BubbleController.expandStackAndSelectBubble(Intent)).
     */
    void expandStackAndSelectAppBubble(Intent intent, UserHandle user);

    /**
     * This method has different behavior depending on:
"""
    if old not in text:
        raise SystemExit(f"{path.name}: expandStackAndSelectBubble(Bubble) anchor not found")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[notif-bubbles] patched {path.name}")


def patch_bubbles_impl(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[notif-bubbles] already patched {path.name}")
        return
    old = """        @Override
        public void expandStackAndSelectBubble(Bubble bubble) {
            mMainExecutor.execute(() -> {
                BubbleController.this.expandStackAndSelectBubble(bubble);
            });
        }
"""
    new = f"""        @Override
        public void expandStackAndSelectBubble(Bubble bubble) {{
            mMainExecutor.execute(() -> {{
                BubbleController.this.expandStackAndSelectBubble(bubble);
            }});
        }}

        @Override
        public void expandStackAndSelectAppBubble(Intent intent, UserHandle user) {{
            // {MARKER}
            mMainExecutor.execute(() -> BubbleController.this.expandStackAndSelectBubble(
                    intent, user, EntryPoint.NOTIFICATION_BUBBLE_BUTTON,
                    /* bubbleBarLocation= */ null));
        }}
"""
    if old not in text:
        raise SystemExit(f"{path.name}: BubblesImpl expandStackAndSelectBubble(Bubble) not found")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[notif-bubbles] patched {path.name} BubblesImpl")


def patch_bubbles_manager(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[notif-bubbles] already patched {path.name}")
        return
    if "import android.content.Intent;" not in text:
        text = text.replace(
            "import android.content.Context;\n",
            "import android.content.Context;\nimport android.content.Intent;\n",
            1,
        )
    old = """    public void expandStackAndSelectBubble(Bubble bubble) {
        mBubbles.expandStackAndSelectBubble(bubble);
    }
"""
    new = f"""    public void expandStackAndSelectBubble(Bubble bubble) {{
        mBubbles.expandStackAndSelectBubble(bubble);
    }}

    /**
     * {MARKER}: launcher 消息气泡 path (app bubble, not conversation FLAG_BUBBLE).
     */
    public void showAppBubble(Intent intent, UserHandle user) {{
        if (intent == null || user == null) {{
            return;
        }}
        mShadeController.collapseShade(true);
        mBubbles.expandStackAndSelectAppBubble(intent, user);
    }}
"""
    if old not in text:
        raise SystemExit(f"{path.name}: expandStackAndSelectBubble(Bubble) not found")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[notif-bubbles] patched {path.name}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <frameworks/base>")
    fb = Path(sys.argv[1])
    patch_bubbles_interface(fb / "libs/WindowManager/Shell/src/com/android/wm/shell/bubbles/Bubbles.java")
    patch_bubbles_impl(
        fb / "libs/WindowManager/Shell/src/com/android/wm/shell/bubbles/BubbleController.java"
    )
    patch_bubbles_manager(
        fb / "packages/SystemUI/src/com/android/systemui/wmshell/BubblesManager.java"
    )


if __name__ == "__main__":
    main()
