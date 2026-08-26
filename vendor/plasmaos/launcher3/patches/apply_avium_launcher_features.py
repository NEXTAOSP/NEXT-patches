#!/usr/bin/env python3
"""Integrate AviumUI FeatureSettings launcher dependencies (blur + screen OCR)."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: AviumLauncherFeatures"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-launcher-features] patched {path}")


def patch_quickstep_transition(source: Path) -> None:
    path = (
        source
        / "packages/apps/Launcher3/quickstep/src/com/android/launcher3/"
        "QuickstepTransitionManager.java"
    )
    text = read(path)
    if MARKER in text:
        print("[artistos-launcher-features] skip QuickstepTransitionManager (already patched)")
        return

    if "import android.os.SystemProperties;" not in text:
        text = text.replace(
            "import android.os.Handler;\n",
            "import android.os.Handler;\nimport android.os.SystemProperties;\n",
            1,
        )

    anchor = (
        "        LauncherState launcherState = mLauncher.getStateManager().getState();\n"
        "        boolean allowBlurringLauncher =\n"
        "                launcherState != OVERVIEW && BlurUtils.supportsBlursOnWindows();\n"
    )
    block = (
        f"        // {MARKER}\n"
        "        final boolean isAllowBlurLauncher =\n"
        '                SystemProperties.getBoolean("persist.avium.launcherblur", false);\n'
        "        LauncherState launcherState = mLauncher.getStateManager().getState();\n"
        "        boolean allowBlurringLauncher =\n"
        "                launcherState != OVERVIEW && BlurUtils.supportsBlursOnWindows();\n"
    )
    if anchor not in text:
        raise SystemExit(f"{path}: allowBlurringLauncher anchor missing")
    text = text.replace(anchor, block, 1)

    anchor = "        if (allowBlurringLauncher) {\n"
    block = "        if (allowBlurringLauncher && isAllowBlurLauncher) {\n"
    if text.count(anchor) < 1:
        raise SystemExit(f"{path}: blur block anchor missing")
    text = text.replace(anchor, block, 1)
    write(path, text)


def patch_touch_interaction_service(source: Path) -> None:
    path = (
        source
        / "packages/apps/Launcher3/quickstep/src/com/android/quickstep/"
        "TouchInteractionService.java"
    )
    text = read(path)
    if MARKER in text:
        print("[artistos-launcher-features] skip TouchInteractionService (already patched)")
        return

    imports = (
        "import android.content.ComponentName;\n"
        "import android.os.Handler;\n"
        "import android.os.SystemProperties;\n"
    )
    if "import android.content.ComponentName;" not in text:
        text = text.replace("import android.content.Intent;\n", "import android.content.Intent;\n" + imports, 1)

    anchor = "    private final TISBinder mTISBinder = new TISBinder(this);\n"
    block = anchor + f"""
    // {MARKER}: long-press gesture handle to launch MoonOCR
    private static final long SCREEN_OCR_LONG_PRESS_TIMEOUT_MS = 500;
    private static final String MOON_OCR_PACKAGE = "org.exthm.rmoonorc";
    private static final String MOON_OCR_SERVICE = "org.exthm.rmoonorc.service.OcrService";
    private static final String MOON_OCR_DIRECT_CAPTURE_ACTION =
            "org.exthm.rmoonorc.action.DIRECT_CAPTURE";
    private boolean mScreenOcrGestureActive = false;
    private boolean mScreenOcrTriggered = false;
    private final Handler mScreenOcrHandler = new Handler(Looper.getMainLooper());
    private final Runnable mScreenOcrLongPressRunnable = () -> {{
        if (!SystemProperties.getBoolean("persist.avium.screenocr", false)) {{
            return;
        }}
        mScreenOcrTriggered = true;
        Intent intent = new Intent(MOON_OCR_DIRECT_CAPTURE_ACTION);
        intent.setComponent(new ComponentName(MOON_OCR_PACKAGE, MOON_OCR_SERVICE));
        startForegroundService(intent);
    }};

    private boolean isInGestureHandleRegion(MotionEvent e) {{
        float density = getResources().getDisplayMetrics().density;
        int defaultHeight = 7;
        int propHeight = SystemProperties.getInt("persist.avium.screenocr_high",
                SystemProperties.getInt("persist.exthm.screenocr_high", defaultHeight));
        int height = (int) (propHeight * density);
        int bottomOffset = (int) (8 * density);
        float y = e.getY();
        int screenH = getResources().getDisplayMetrics().heightPixels;
        return y >= (screenH - bottomOffset - height) && y <= (screenH - bottomOffset);
    }}

    /** @return true when the touch should not continue into launcher gesture handling */
    private boolean handleScreenOcrTouch(MotionEvent e) {{
        if (!SystemProperties.getBoolean("persist.avium.screenocr", false)) {{
            return false;
        }}
        if (mScreenOcrTriggered) {{
            if (e.getActionMasked() == ACTION_UP || e.getActionMasked() == ACTION_CANCEL) {{
                mScreenOcrTriggered = false;
                mScreenOcrGestureActive = false;
            }}
            return true;
        }}
        switch (e.getActionMasked()) {{
            case ACTION_DOWN:
                if (isInGestureHandleRegion(e)) {{
                    mScreenOcrGestureActive = true;
                    mScreenOcrHandler.postDelayed(
                            mScreenOcrLongPressRunnable, SCREEN_OCR_LONG_PRESS_TIMEOUT_MS);
                }}
                break;
            case ACTION_MOVE:
                if (mScreenOcrGestureActive && !isInGestureHandleRegion(e)) {{
                    mScreenOcrGestureActive = false;
                    mScreenOcrHandler.removeCallbacks(mScreenOcrLongPressRunnable);
                }}
                break;
            case ACTION_UP:
            case ACTION_CANCEL:
                mScreenOcrHandler.removeCallbacks(mScreenOcrLongPressRunnable);
                if (mScreenOcrGestureActive) {{
                    mScreenOcrGestureActive = false;
                    return true;
                }}
                break;
            default:
                break;
        }}
        return false;
    }}
"""
    if anchor not in text:
        raise SystemExit(f"{path}: TISBinder anchor missing")
    text = text.replace(anchor, block, 1)

    anchor = "        MotionEvent event = (MotionEvent) ev;\n\n        TestLogging.recordMotionEvent("
    block = (
        "        MotionEvent event = (MotionEvent) ev;\n"
        f"        if (handleScreenOcrTouch(event)) {{ // {MARKER}\n"
        "            return;\n"
        "        }\n\n"
        "        TestLogging.recordMotionEvent("
    )
    if anchor not in text:
        raise SystemExit(f"{path}: onInputEvent motion anchor missing")
    write(path, text.replace(anchor, block, 1))


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1])
    if not (source / "build").is_dir():
        raise SystemExit(f"source tree not ready: {source}")
    patch_quickstep_transition(source)
    patch_touch_interaction_service(source)
    print("[artistos-launcher-features] done")


if __name__ == "__main__":
    main()
