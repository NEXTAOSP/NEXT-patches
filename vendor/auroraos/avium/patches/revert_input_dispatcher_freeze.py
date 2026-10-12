#!/usr/bin/env python3
"""Remove mDispatchFrozenExt touch-freeze logic from Avium gesture patches (idempotent)."""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "AuroraOS: touch freeze removed"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-touch] patched {path}")


def patch_dispatcher_h(source: Path) -> None:
    path = source / "frameworks/native/services/inputflinger/dispatcher/InputDispatcher.h"
    if not path.is_file():
        print(f"[artistos-touch] skip missing {path}")
        return
    text = read(path)
    if MARKER in text:
        print(f"[artistos-touch] {path} already reverted")
        return
    if "mDispatchFrozenExt" not in text:
        print(f"[artistos-touch] {path} has no mDispatchFrozenExt")
        return
    text = text.replace("    bool mDispatchFrozenExt GUARDED_BY(mLock);\n", "")
    text = text.replace(
        "    bool mBlockNextSystemGesture GUARDED_BY(mLock);\n",
        f"    // {MARKER}\n    bool mBlockNextSystemGesture GUARDED_BY(mLock);\n",
        1,
    )
    write(path, text)


def patch_dispatcher_cpp(source: Path) -> None:
    path = source / "frameworks/native/services/inputflinger/dispatcher/InputDispatcher.cpp"
    if not path.is_file():
        print(f"[artistos-touch] skip missing {path}")
        return
    text = read(path)
    if MARKER in text:
        print(f"[artistos-touch] {path} already reverted")
        return
    if "mDispatchFrozenExt" not in text:
        print(f"[artistos-touch] {path} has no mDispatchFrozenExt")
        return

    text = text.replace("        mDispatchFrozenExt(false),\n", "")

    frozen_block = (
        "\n    if (mDispatchFrozenExt) {\n"
        "        if (DEBUG_FOCUS) {\n"
        "            ALOGD(\"Dispatch frozen for system gesture. Waiting some more.\");\n"
        "        }\n"
        "        return;\n"
        "    }\n"
    )
    text = text.replace(frozen_block, "")

    old_gesture = """\
        if (policyFlags & POLICY_FLAG_SYSTEM_GESTURE_DOWN) {
            mBlockNextSystemGesture = true;
            mDispatchFrozenExt = true;
            mSystemGestureDownTime = args.eventTime;
        } else if (policyFlags & POLICY_FLAG_SYSTEM_GESTURE_MOVE) {
            if (args.eventTime - mSystemGestureDownTime < 300 * 1000000LL) {
                mLock.unlock();
                return;
            }
            if (mBlockNextSystemGesture || mDispatchFrozenExt) {
                mBlockNextSystemGesture = false;
                mDispatchFrozenExt = false;
                needWakeFromSystemGesture = true;
            }
        } else if (policyFlags & POLICY_FLAG_SYSTEM_GESTURE_MOVE_TRIGGERED) {
            mLock.unlock();
            return;
        } else if (policyFlags & POLICY_FLAG_SYSTEM_GESTURE_RESET) {
            mBlockNextSystemGesture = true;
            mDispatchFrozenExt = false;
            needWakeFromSystemGesture = true;
        } else if (policyFlags & POLICY_FLAG_SYSTEM_GESTURE_CANCELED) {
            mBlockNextSystemGesture = false;
            mDispatchFrozenExt = false;
            needWakeFromSystemGesture = true;
        }"""

    new_gesture = f"""\
        // {MARKER}
        if (policyFlags & POLICY_FLAG_SYSTEM_GESTURE_DOWN) {{
            mBlockNextSystemGesture = true;
            mSystemGestureDownTime = args.eventTime;
        }} else if (policyFlags & POLICY_FLAG_SYSTEM_GESTURE_MOVE) {{
            if (args.eventTime - mSystemGestureDownTime < 300 * 1000000LL) {{
                mLock.unlock();
                return;
            }}
            if (mBlockNextSystemGesture) {{
                mBlockNextSystemGesture = false;
                needWakeFromSystemGesture = true;
            }}
        }} else if (policyFlags & POLICY_FLAG_SYSTEM_GESTURE_MOVE_TRIGGERED) {{
            mLock.unlock();
            return;
        }} else if (policyFlags & POLICY_FLAG_SYSTEM_GESTURE_RESET) {{
            mBlockNextSystemGesture = true;
            needWakeFromSystemGesture = true;
        }} else if (policyFlags & POLICY_FLAG_SYSTEM_GESTURE_CANCELED) {{
            mBlockNextSystemGesture = false;
            needWakeFromSystemGesture = true;
        }}"""

    if old_gesture in text:
        text = text.replace(old_gesture, new_gesture, 1)
    else:
        text = re.sub(
            r"\n\s*if \(policyFlags & POLICY_FLAG_SYSTEM_GESTURE_DOWN\) \{.*?POLICY_FLAG_SYSTEM_GESTURE_CANCELED.*?\n\s*\}",
            "\n" + new_gesture,
            text,
            count=1,
            flags=re.DOTALL,
        )

    write(path, text)


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source_dir>")
    source = Path(sys.argv[1])
    patch_dispatcher_h(source)
    patch_dispatcher_cpp(source)


if __name__ == "__main__":
    main()
