#!/usr/bin/env python3
"""AuroraOS: hide the QS/shade notification-stack scrim in all styles and orientations.

Keeps lockscreen KEYGUARD/AOD notification scrim. No Settings toggle.
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "AuroraOS: hide QS notification stack scrim"
OLD_MARKER = "AuroraOS: landscape notification scrim toggle"

APPLY_END_ANCHOR = (
    "        if (mState != ScrimState.UNLOCKED) {\n"
    "            mAnimatingPanelExpansionOnUnlock = false;\n"
    "        }\n"
    "\n"
    "        assertAlphasValid();\n"
    "    }"
)

APPLY_END_INSERT = (
    "        if (mState != ScrimState.UNLOCKED) {\n"
    "            mAnimatingPanelExpansionOnUnlock = false;\n"
    "        }\n"
    "\n"
    f"        // {MARKER}\n"
    "        if (mState == ScrimState.UNLOCKED || mState == ScrimState.SHADE_LOCKED) {\n"
    "            mNotificationsAlpha = 0f;\n"
    "        }\n"
    "\n"
    "        assertAlphasValid();\n"
    "    }"
)

UPDATE_ANCHOR = (
    "        if (!mUseDualTone) {\n"
    "            mNotificationsAlpha = 0;\n"
    "            if (mNotificationsScrim.getVisibility() != View.GONE) {\n"
    "                mNotificationsScrim.setVisibility(View.GONE);\n"
    "            }\n"
    "        } else {\n"
    "            if (mNotificationsScrim.getVisibility() == View.GONE && mNotificationsAlpha > 0) {\n"
    "                mNotificationsScrim.setVisibility(View.VISIBLE);\n"
    "            }\n"
    "        }\n"
)

UPDATE_INSERT = (
    f"        // {MARKER}: updateScrims — all QS panel styles, portrait and landscape\n"
    "        final boolean hideQsNotifScrim =\n"
    "                mState == ScrimState.UNLOCKED || mState == ScrimState.SHADE_LOCKED;\n"
    "        if (hideQsNotifScrim) {\n"
    "            mNotificationsAlpha = 0;\n"
    "        }\n"
    "\n"
    + UPDATE_ANCHOR
    + "        if (hideQsNotifScrim\n"
    "                && mNotificationsScrim.getVisibility() != View.GONE) {\n"
    "            mNotificationsScrim.setVisibility(View.GONE);\n"
    "        }\n"
)


def upgrade_legacy(text: str) -> str:
    text = re.sub(
        r"\n    // AuroraOS: landscape notification scrim toggle\n"
        r"    private static final String AURORA_LAND_NOTIF_SCRIM ="
        r' "aurora_land_notif_scrim";\n'
        r"    private boolean mShowLandNotifScrim;\n\n",
        "\n",
        text,
        count=1,
    )
    text = re.sub(
        r"\n        // AuroraOS: landscape notification scrim toggle\n"
        r"        mShowLandNotifScrim = Settings\.Secure\.getIntForUser\(\n"
        r"                mContext\.getContentResolver\(\), AURORA_LAND_NOTIF_SCRIM, 0,\n"
        r"                UserHandle\.USER_CURRENT\) == 1;\n"
        r"        mContext\.getContentResolver\(\)\.registerContentObserver\(\n"
        r"                Settings\.Secure\.getUriFor\(AURORA_LAND_NOTIF_SCRIM\),\n"
        r"                false,\n"
        r"                new ContentObserver\(mHandler\) \{\n"
        r"                    @Override\n"
        r"                    public void onChange\(boolean selfChange\) \{\n"
        r"                        mShowLandNotifScrim = Settings\.Secure\.getIntForUser\(\n"
        r"                                mContext\.getContentResolver\(\), AURORA_LAND_NOTIF_SCRIM, 0,\n"
        r"                                UserHandle\.USER_CURRENT\) == 1;\n"
        r"                        applyAndDispatchState\(\);\n"
        r"                    \}\n"
        r"                \},\n"
        r"                UserHandle\.USER_ALL\);\n",
        "\n",
        text,
        count=1,
    )
    text = re.sub(
        r"\n        // AuroraOS: landscape notification scrim toggle\n"
        r"        if \(!mShowLandNotifScrim\n"
        r"                && mContext\.getResources\(\)\.getConfiguration\(\)\.orientation\n"
        r"                        == Configuration\.ORIENTATION_LANDSCAPE\) \{\n"
        r"            mNotificationsAlpha = 0f;\n"
        r"        \}\n",
        f"\n        // {MARKER}\n"
        "        if (mState == ScrimState.UNLOCKED || mState == ScrimState.SHADE_LOCKED) {\n"
        "            mNotificationsAlpha = 0f;\n"
        "        }\n",
        text,
        count=1,
    )
    old_update = (
        "        // AuroraOS: landscape notification scrim toggle: updateScrims"
        " — honor toggle for all QS panel styles\n"
        "        final boolean hideLandNotifScrim = !mShowLandNotifScrim\n"
        "                && mContext.getResources().getConfiguration().orientation\n"
        "                        == Configuration.ORIENTATION_LANDSCAPE;\n"
        "        if (hideLandNotifScrim) {\n"
        "            mNotificationsAlpha = 0;\n"
        "        }\n"
    )
    new_update = (
        f"        // {MARKER}: updateScrims — all QS panel styles, portrait and landscape\n"
        "        final boolean hideQsNotifScrim =\n"
        "                mState == ScrimState.UNLOCKED || mState == ScrimState.SHADE_LOCKED;\n"
        "        if (hideQsNotifScrim) {\n"
        "            mNotificationsAlpha = 0;\n"
        "        }\n"
    )
    text = text.replace(old_update, new_update, 1)
    text = text.replace("hideLandNotifScrim", "hideQsNotifScrim")
    if "Configuration.ORIENTATION_LANDSCAPE" not in text:
        text = text.replace("import android.content.res.Configuration;\n", "")
    return text


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[plasma-notif-scrim] already patched {path}")
        return

    if OLD_MARKER in text:
        new_text = upgrade_legacy(text)
        if MARKER not in new_text:
            print("[plasma-notif-scrim] legacy upgrade incomplete")
            return
        path.write_text(new_text, encoding="utf-8")
        print(f"[plasma-notif-scrim] upgraded legacy toggle {path}")
        return

    if APPLY_END_ANCHOR not in text:
        print("[plasma-notif-scrim] 跳过: applyState end missing")
        return
    if UPDATE_ANCHOR not in text:
        print("[plasma-notif-scrim] 跳过: updateScrims dual-tone missing")
        return

    text = text.replace(APPLY_END_ANCHOR, APPLY_END_INSERT, 1)
    text = text.replace(UPDATE_ANCHOR, UPDATE_INSERT, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[plasma-notif-scrim] patched {path}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <SOURCE_DIR or ScrimController.java>")
    arg = Path(sys.argv[1])
    if arg.is_dir():
        arg = (
            arg
            / "frameworks/base/packages/SystemUI/src/com/android/systemui"
            / "statusbar/phone/ScrimController.java"
        )
    if not arg.is_file():
        raise SystemExit(f"missing {arg}")
    patch(arg)
