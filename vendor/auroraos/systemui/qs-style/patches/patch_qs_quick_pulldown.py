#!/usr/bin/env python3
"""One-finger status-bar QS pulldown (Lineage/Infinity qs_quick_pulldown)."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "// AuroraOS: one-finger QS pulldown"

IMPORTS = """import android.database.ContentObserver;
import android.os.UserHandle;
import android.provider.Settings;
"""

FIELD = """
    // AuroraOS: one-finger QS pulldown
    private int mOneFingerQuickSettingsIntercept;
    private ContentObserver mOneFingerQuickSettingsInterceptObserver;
"""

INIT = """
        // AuroraOS: one-finger QS pulldown
        mOneFingerQuickSettingsInterceptObserver = new ContentObserver(null) {
            @Override
            public void onChange(boolean selfChange) {
                mOneFingerQuickSettingsIntercept = Settings.System.getIntForUser(
                        mPanelView.getContext().getContentResolver(),
                        Settings.System.STATUS_BAR_QUICK_QS_PULLDOWN,
                        0,
                        UserHandle.USER_CURRENT);
            }
        };
        mPanelView.getContext().getContentResolver().registerContentObserver(
                Settings.System.getUriFor(Settings.System.STATUS_BAR_QUICK_QS_PULLDOWN),
                false,
                mOneFingerQuickSettingsInterceptObserver,
                UserHandle.USER_ALL);
        mOneFingerQuickSettingsInterceptObserver.onChange(true);
"""

OLD_EVENT = """    boolean isOpenQsEvent(MotionEvent event) {
        final int pointerCount = event.getPointerCount();
        final int action = event.getActionMasked();

        final boolean
                twoFingerDrag =
                action == MotionEvent.ACTION_POINTER_DOWN && pointerCount == 2;

        final boolean
                stylusButtonClickDrag =
                action == MotionEvent.ACTION_DOWN && (event.isButtonPressed(
                        MotionEvent.BUTTON_STYLUS_PRIMARY) || event.isButtonPressed(
                        MotionEvent.BUTTON_STYLUS_SECONDARY));

        final boolean
                mouseButtonClickDrag =
                action == MotionEvent.ACTION_DOWN && (event.isButtonPressed(
                        MotionEvent.BUTTON_SECONDARY) || event.isButtonPressed(
                        MotionEvent.BUTTON_TERTIARY));

        return twoFingerDrag || stylusButtonClickDrag || mouseButtonClickDrag;
    }
"""

NEW_EVENT = """    boolean isOpenQsEvent(MotionEvent event) {
        final int pointerCount = event.getPointerCount();
        final int action = event.getActionMasked();

        final boolean
                twoFingerDrag =
                action == MotionEvent.ACTION_POINTER_DOWN && pointerCount == 2;

        final boolean
                stylusButtonClickDrag =
                action == MotionEvent.ACTION_DOWN && (event.isButtonPressed(
                        MotionEvent.BUTTON_STYLUS_PRIMARY) || event.isButtonPressed(
                        MotionEvent.BUTTON_STYLUS_SECONDARY));

        final boolean
                mouseButtonClickDrag =
                action == MotionEvent.ACTION_DOWN && (event.isButtonPressed(
                        MotionEvent.BUTTON_SECONDARY) || event.isButtonPressed(
                        MotionEvent.BUTTON_TERTIARY));

        // AuroraOS: one-finger QS pulldown
        float w = 0f;
        if (mPanelView != null) {
            w = mPanelView.getMeasuredWidth();
        }
        if (w <= 0f && mQs != null && mQs.getView() != null) {
            w = mQs.getView().getMeasuredWidth();
        }
        final float x = event.getX();
        final float region = w / 4.f;
        boolean showQsOverride = false;
        final boolean isRtl = mPanelView != null && mPanelView.isLayoutRtl();
        switch (mOneFingerQuickSettingsIntercept) {
            case 1: // Right edge → QS (left → notifications)
                showQsOverride = isRtl ? x < region : w - region < x;
                break;
            case 2: // Left edge → QS
                showQsOverride = isRtl ? w - region < x : x < region;
                break;
            case 3: // Entire status bar → QS
                showQsOverride = true;
                break;
            default:
                break;
        }
        showQsOverride &= mBarState == StatusBarState.SHADE;

        return twoFingerDrag || showQsOverride || stylusButtonClickDrag || mouseButtonClickDrag;
    }
"""


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    changed = False
    if "import android.database.ContentObserver;" not in text:
        text = text.replace(
            "import android.content.res.Resources;\n",
            "import android.content.res.Resources;\n" + IMPORTS,
            1,
        )
        changed = True
    if "mOneFingerQuickSettingsIntercept;" not in text:
        text = text.replace(
            "    private int mBarState;\n",
            "    private int mBarState;\n" + FIELD,
            1,
        )
        changed = True
    if "STATUS_BAR_QUICK_QS_PULLDOWN" not in text or "mOneFingerQuickSettingsInterceptObserver.onChange" not in text:
        if "mOneFingerQuickSettingsInterceptObserver.onChange" not in text:
            text = text.replace(
                "        dumpManager.registerDumpable(this);\n",
                "        dumpManager.registerDumpable(this);\n" + INIT,
                1,
            )
            changed = True
    if OLD_EVENT in text:
        text = text.replace(OLD_EVENT, NEW_EVENT, 1)
        changed = True
    elif "case 1: // Right edge → QS" in text or "case 1: // Right side pulldown" in text:
        pass
    else:
        print(f"[qs-pulldown] WARN: isOpenQsEvent body not found in {path}", file=sys.stderr)
    if changed:
        path.write_text(text, encoding="utf-8")
        print(f"[qs-pulldown] patched {path}")
    else:
        print(f"[qs-pulldown] already applied {path}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit("usage: patch_qs_quick_pulldown.py <QuickSettingsControllerImpl.java>")
    path = Path(sys.argv[1])
    if not path.is_file():
        raise SystemExit(f"missing {path}")
    patch(path)


if __name__ == "__main__":
    main()
