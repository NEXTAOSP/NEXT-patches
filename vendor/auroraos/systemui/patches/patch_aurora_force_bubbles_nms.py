#!/usr/bin/env python3
"""Revert the old NMS FLAG_BUBBLE force-bubble patches.

App bubbles (launcher 消息气泡) do not go through BubbleExtractor.
This script is now a no-op on a clean tree and a revert on a dirty tree.
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: force notification bubbles"


def revert_extractor(path: Path) -> None:
    if not path.is_file():
        return
    text = path.read_text(encoding="utf-8")
    if MARKER not in text and "isPlasmaForceBubbles" not in text:
        print(f"[notif-bubbles] {path.name}: no old NMS force-bubble patch")
        return
    # Restore from git is preferred; this is a last-resort textual revert.
    print(f"[notif-bubbles] WARN: {path.name} still has old force-bubble code; "
          "run git checkout on this file")
    sys.exit(1)


def revert_nms(path: Path) -> None:
    if not path.is_file():
        return
    text = path.read_text(encoding="utf-8")
    if MARKER not in text:
        print(f"[notif-bubbles] {path.name}: no old NMS force-bubble patch")
        return
    old = (
        "                        // AuroraOS: force notification bubbles: "
        "keep FLAG_BUBBLE so force-bubble extractor does not strip it.\n"
        "                        r.getNotification().flags |= FLAG_ONLY_ALERT_ONCE | FLAG_BUBBLE;\n"
    )
    new = (
        "                        r.getNotification().flags |= FLAG_ONLY_ALERT_ONCE;\n"
    )
    if old not in text:
        print(f"[notif-bubbles] WARN: {path.name} still has old force-bubble code; "
              "run git checkout on this file")
        sys.exit(1)
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[notif-bubbles] reverted {path.name}")


def main() -> None:
    if len(sys.argv) != 3:
        raise SystemExit(
            f"usage: {sys.argv[0]} <BubbleExtractor.java> <NotificationManagerService.java>"
        )
    revert_extractor(Path(sys.argv[1]))
    revert_nms(Path(sys.argv[2]))


if __name__ == "__main__":
    main()
