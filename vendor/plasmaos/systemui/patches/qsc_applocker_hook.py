#!/usr/bin/env python3
"""Restore AxAppLocker hook on QuickSettingsControllerImpl."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: applocker qs hook"
METHOD = """
    public final void onAppLockerUpdated(String packageName) {
        NotificationStackScrollLayoutController controller = mNotificationStackScrollLayoutController;
        if (controller == null || controller.getView() == null) {
            return;
        }

        NotificationStackScrollLayout view = controller.getView();
        view.post(() -> view.onAppLockerUpdate(packageName));
    }
"""


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text or "onAppLockerUpdated" in text:
        print(f"[artistos-applocker] already patched {path}")
        return
    anchor = "\n}"
    idx = text.rfind(anchor)
    if idx == -1:
        raise SystemExit(f"{path}: closing brace missing")
    text = text[:idx] + f"\n    // {MARKER}\n{METHOD}\n" + text[idx:]
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-applocker] patched {path}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} QuickSettingsControllerImpl.java")
    patch(Path(sys.argv[1]))
