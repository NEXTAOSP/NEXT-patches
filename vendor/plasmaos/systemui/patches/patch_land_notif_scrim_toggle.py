#!/usr/bin/env python3
"""PlasmaOS: landscape notification scrim toggle (default hide).

Secure key: plasma_land_notif_scrim (0=hide default, 1=show)
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: landscape notification scrim toggle"


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[plasma-land-scrim] already patched {path}")
        return

    if "private void applyState()" not in text:
        print(f"[plasma-land-scrim] 跳过: applyState not found in {path}")
        return
    if "public void attachViews(ScrimView behindScrim" not in text:
        print(f"[plasma-land-scrim] 跳过: attachViews not found in {path}")
        return

    field_anchor = "    private float mNotificationsAlpha = NOT_INITIALIZED;"
    if field_anchor not in text:
        print("[plasma-land-scrim] 跳过: mNotificationsAlpha field missing")
        return
    field_insert = (
        field_anchor
        + "\n\n"
        + f"    // {MARKER}\n"
        + "    private static final String PLASMA_LAND_NOTIF_SCRIM ="
        + ' "plasma_land_notif_scrim";\n'
        + "    private boolean mShowLandNotifScrim;\n"
    )
    text = text.replace(field_anchor, field_insert, 1)

    if "import android.content.res.Configuration;" not in text:
        if "import android.content.Context;" in text:
            text = text.replace(
                "import android.content.Context;",
                "import android.content.Context;\nimport android.content.res.Configuration;",
                1,
            )
        else:
            text = text.replace(
                "package com.android.systemui.statusbar.phone;",
                "package com.android.systemui.statusbar.phone;\n\n"
                "import android.content.res.Configuration;",
                1,
            )

    attach_anchor = (
        "    public void attachViews(ScrimView behindScrim, ScrimView notificationsScrim,\n"
        "                            ScrimView scrimInFront) {\n"
        "        mNotificationsScrim = notificationsScrim;\n"
        "        mScrimBehind = behindScrim;\n"
        "        mScrimInFront = scrimInFront;"
    )
    if attach_anchor not in text:
        print("[plasma-land-scrim] 跳过: attachViews body anchor missing")
        return
    attach_extra = f"""
        // {MARKER}
        mShowLandNotifScrim = Settings.Secure.getIntForUser(
                mContext.getContentResolver(), PLASMA_LAND_NOTIF_SCRIM, 0,
                UserHandle.USER_CURRENT) == 1;
        mContext.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(PLASMA_LAND_NOTIF_SCRIM),
                false,
                new ContentObserver(mHandler) {{
                    @Override
                    public void onChange(boolean selfChange) {{
                        mShowLandNotifScrim = Settings.Secure.getIntForUser(
                                mContext.getContentResolver(), PLASMA_LAND_NOTIF_SCRIM, 0,
                                UserHandle.USER_CURRENT) == 1;
                        applyAndDispatchState();
                    }}
                }},
                UserHandle.USER_ALL);"""
    text = text.replace(attach_anchor, attach_anchor + attach_extra, 1)

    if "import android.database.ContentObserver;" not in text:
        text = text.replace(
            "import android.content.Context;",
            "import android.content.Context;\nimport android.database.ContentObserver;",
            1,
        )
    if "import android.os.UserHandle;" not in text:
        text = text.replace(
            "import android.os.Handler;",
            "import android.os.Handler;\nimport android.os.UserHandle;",
            1,
        )

    end_anchor = (
        "        if (mState != ScrimState.UNLOCKED) {\n"
        "            mAnimatingPanelExpansionOnUnlock = false;\n"
        "        }\n"
        "\n"
        "        assertAlphasValid();\n"
        "    }"
    )
    if end_anchor not in text:
        print("[plasma-land-scrim] 跳过: applyState end anchor missing")
        return
    end_insert = (
        "        if (mState != ScrimState.UNLOCKED) {\n"
        "            mAnimatingPanelExpansionOnUnlock = false;\n"
        "        }\n"
        "\n"
        f"        // {MARKER}\n"
        "        if (!mShowLandNotifScrim\n"
        "                && mContext.getResources().getConfiguration().orientation\n"
        "                        == Configuration.ORIENTATION_LANDSCAPE) {\n"
        "            mNotificationsAlpha = 0f;\n"
        "        }\n"
        "\n"
        "        assertAlphasValid();\n"
        "    }"
    )
    text = text.replace(end_anchor, end_insert, 1)

    path.write_text(text, encoding="utf-8")
    print(f"[plasma-land-scrim] patched {path}")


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
