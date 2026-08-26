#!/usr/bin/env python3
"""Apply Avium/Nameless Pop-Up (mini-window) WMS hooks onto current AOSP base (idempotent)."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: Avium PopUp WMS"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[popup-wms] patched {path}")


def insert_once(text: str, anchor: str, insertion: str, label: str) -> str:
    if MARKER in text or insertion.strip() in text:
        return text
    if anchor not in text:
        raise SystemExit(f"{label}: anchor not found")
    return text.replace(anchor, insertion + anchor, 1)


def patch_wms(source: Path) -> None:
    path = source / "frameworks/base/services/core/java/com/android/server/wm/WindowManagerService.java"
    text = read(path)
    if "WindowManagerServiceExt.getInstance().init" in text:
        print(f"[popup-wms] skip {path.name} (already patched)")
        return
    text = insert_once(
        text,
        "        mLatencyTracker = LatencyTracker.getInstance(context);\n\n        mSettingsObserver",
        "        mLatencyTracker = LatencyTracker.getInstance(context);\n\n"
        f"        // {MARKER}\n"
        "        WindowManagerServiceExt.getInstance().init(this);\n\n"
        "        mSettingsObserver",
        "wms-init",
    )
    text = insert_once(
        text,
        "        mSnapshotController.systemReady();\n        UiThread.getHandler().post(mSettingsObserver::loadSettings);",
        "        mSnapshotController.systemReady();\n"
        f"        // {MARKER}\n"
        "        WindowManagerServiceExt.getInstance().systemReady();\n"
        "        UiThread.getHandler().post(mSettingsObserver::loadSettings);",
        "wms-systemReady",
    )
  # onUserSwitched
    anchor = "    public void onUserSwitched() {\n        synchronized (mGlobalLock) {"
    if anchor in text and "PopUpWindowController.getInstance().onUserSwitched()" not in text:
        text = text.replace(
            anchor,
            "    public void onUserSwitched() {\n"
            f"        // {MARKER}\n"
            "        WindowManagerServiceExt.getInstance().onUserSwitched();\n"
            "        synchronized (mGlobalLock) {\n"
            "            PopUpWindowController.getInstance().onUserSwitched();",
            1,
        )
    write(path, text)


def patch_window_container(source: Path) -> None:
    path = source / "frameworks/base/services/core/java/com/android/server/wm/WindowContainer.java"
    text = read(path)
    if "mWindowContainerExt" in text:
        print(f"[popup-wms] skip {path.name} (already patched)")
        return
    text = insert_once(
        text,
        "    protected TrustedOverlayHost mOverlayHost;\n\n    WindowContainer(WindowManagerService wms) {",
        "    protected TrustedOverlayHost mOverlayHost;\n\n"
        f"    // {MARKER}\n"
        "    WindowContainerExt mWindowContainerExt;\n\n"
        "    WindowContainer(WindowManagerService wms) {",
        "wc-field",
    )
    text = insert_once(
        text,
        "        mSurfaceAnimator = new SurfaceAnimator(this, this::onAnimationFinished, wms);\n    }",
        "        mSurfaceAnimator = new SurfaceAnimator(this, this::onAnimationFinished, wms);\n"
        f"        // {MARKER}\n"
        "        mWindowContainerExt = new WindowContainerExt(this);\n    }",
        "wc-ctor",
    )
    write(path, text)


def patch_activity_starter(source: Path) -> None:
    path = source / "frameworks/base/services/core/java/com/android/server/wm/ActivityStarter.java"
    text = read(path)
    if "PopUpWindowController.getInstance().computeBeforeExecuteRequest" in text:
        print(f"[popup-wms] skip {path.name} (already patched)")
        return
    text = insert_once(
        text,
        "        mRequest = request;\n        mIntent = intent;",
        "        mRequest = request;\n        mIntent = intent;\n"
        f"        // {MARKER}\n"
        "        PopUpWindowController.getInstance().computeBeforeExecuteRequest(mRequest);",
        "as-before-exec",
    )
    if "isStartingPopUpView" not in text:
        anchor = (
            "                && !isStartingHome\n"
        )
        # fallback: search for a unique block near launch checks
        for old, new in [
            (
                "        final boolean avoidMoveToFront = mLaunchMode == LAUNCH_SINGLE_INSTANCE\n",
                f"        // {MARKER}\n"
                "        final boolean isStartingPopUpView = options != null\n"
                "                && WindowConfiguration.isPopUpWindowMode(options.getLaunchWindowingMode())\n"
                "                && !mRequest.freezeRecentTaskReordering;\n"
                "        final boolean avoidMoveToFront = mLaunchMode == LAUNCH_SINGLE_INSTANCE\n",
            ),
        ]:
            if old in text:
                text = text.replace(old, new, 1)
                break
    if "PopUpWindowController.getInstance().computeLaunchParams" not in text:
        anchor = "        computeLaunchParams(mOptions, mLaunchParams, targetTask);"
        if anchor in text:
            text = text.replace(
                anchor,
                f"        // {MARKER}\n"
                "        PopUpWindowController.getInstance().computeLaunchParams(mLaunchParams, mOptions, targetTask);\n"
                "        computeLaunchParams(mOptions, mLaunchParams, targetTask);",
                1,
            )
    write(path, text)


def patch_task(source: Path) -> None:
    path = source / "frameworks/base/services/core/java/com/android/server/wm/Task.java"
    text = read(path)
    if "mWindowContainerExt.initTask" in text:
        print(f"[popup-wms] skip {path.name} (already patched)")
        return
    text = insert_once(
        text,
        "        super(wms, container, info, intent, voiceSession);\n",
        "        super(wms, container, info, intent, voiceSession);\n"
        f"        // {MARKER}\n"
        "        mWindowContainerExt.initTask(this);\n",
        "task-init",
    )
    write(path, text)


def main() -> None:
    source = Path(sys.argv[1] if len(sys.argv) > 1 else ".").resolve()
    patch_wms(source)
    patch_window_container(source)
    try:
        patch_activity_starter(source)
    except SystemExit as e:
        print(f"[popup-wms] warn activity_starter: {e}")
    try:
        patch_task(source)
    except SystemExit as e:
        print(f"[popup-wms] warn task: {e}")
    print("[popup-wms] done")


if __name__ == "__main__":
    main()
