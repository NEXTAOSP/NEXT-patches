#!/usr/bin/env python3
"""Apply ExthmUseful (便利建议) framework hooks into synced AOSP tree."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: ExthmUseful"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-exthm] patched {path}")


def patch_clipboard_service(source: Path) -> None:
    path = source / (
        "frameworks/base/services/core/java/com/android/server/clipboard/ClipboardService.java"
    )
    text = read(path)
    if MARKER in text and "org.avium.aviumuseful" in text:
        print(f"[artistos-exthm] skip {path.name} (already patched)")
        return

    if 'if ("org.avium.aviumuseful".equals(callingPackage))' in text:
        print(f"[artistos-exthm] skip {path.name} (AviumUseful hook present)")
        return

    anchor = '        if (mPm.checkPermission(android.Manifest.permission.READ_CLIPBOARD_IN_BACKGROUND,\n'
    if anchor not in text:
        raise SystemExit(f"{path}: READ_CLIPBOARD_IN_BACKGROUND anchor missing")

    insertion = f"""        // {MARKER}: allow AviumUseful clipboard suggestions in background
        if ("org.avium.aviumuseful".equals(callingPackage)) {{
            allowed = true;
        }} else if ("org.exthm.exthmuseful".equals(callingPackage)) {{
            allowed = true;
        }} else """
    text = text.replace(anchor, insertion + anchor, 1)
    write(path, text)


def patch_screen_undim_detector(source: Path) -> None:
    path = source / (
        "frameworks/base/services/core/java/com/android/server/power/ScreenUndimDetector.java"
    )
    text = read(path)
    if MARKER in text:
        print(f"[artistos-exthm] skip {path.name} (already patched)")
        return

    imports = """import android.content.Intent;
import android.os.UserHandle;

"""
    if "import android.content.Intent;" not in text:
        text = text.replace("import android.content.Context;\n", "import android.content.Context;\n" + imports, 1)

    anchor = '    private Context mContext;\n'
    block = f"""    private static final String EXTHM_SCREEN_RELIGHT_ACTION =
            "org.exthm.action.SCREEN_NEED_RELIGHT";
    // {MARKER}

"""
    if anchor not in text:
        raise SystemExit(f"{path}: context field anchor missing")
    text = text.replace(anchor, anchor + block, 1)

    anchor = "        switch (currentPolicy) {\n"
    helper = f"""
        // {MARKER}: notify ExthmUseful when the display dims or brightens
        if (mContext != null) {{
            if (currentPolicy == POLICY_BRIGHT && newPolicy == POLICY_DIM) {{
                sendScreenRelightBroadcast(1);
            }} else if (currentPolicy == POLICY_DIM
                    && (newPolicy == POLICY_BRIGHT || newPolicy == POLICY_OFF
                            || newPolicy == POLICY_DOZE)) {{
                sendScreenRelightBroadcast(0);
            }}
        }}

"""
    text = text.replace(anchor, helper + anchor, 1)

    anchor = "    static class InternalClock {"
    method = f"""
    private void sendScreenRelightBroadcast(int state) {{
        Intent intent = new Intent(EXTHM_SCREEN_RELIGHT_ACTION);
        intent.putExtra("state", state);
        intent.addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY);
        mContext.sendBroadcastAsUser(intent, UserHandle.SYSTEM);
    }}

"""
    text = text.replace(anchor, method + anchor, 1)
    write(path, text)


def patch_notification_listener(source: Path) -> None:
    path = source / (
        "frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/"
        "NotificationListener.java"
    )
    text = read(path)
    if "EXTHM_USEFUL_PACKAGE" in text:
        print(f"[artistos-exthm] skip {path.name} (already patched)")
        return

    anchor = "    private long mSkippingRankingUpdatesSince = -1;\n"
    block = """
    /*
     * PlasmaOS: ExthmUseful foreground service notifications should not appear
     * in the status bar shade.
     */
    private static final String EXTHM_USEFUL_PACKAGE = "org.exthm.exthmuseful";
    private static final String AVIUM_USEFUL_PACKAGE = "org.avium.aviumuseful";

"""
    text = text.replace(anchor, anchor + block, 1)

    anchor = "        if (DEBUG) Log.d(TAG, \"onNotificationPosted: \" + sbn);\n        if (sbn != null && !onPluginNotificationPosted(sbn, rankingMap)) {"
    insert = """        if (DEBUG) Log.d(TAG, "onNotificationPosted: " + sbn);

        if (sbn != null && EXTHM_USEFUL_PACKAGE.equals(sbn.getPackageName())) {
            return;
        }
        if (sbn != null && AVIUM_USEFUL_PACKAGE.equals(sbn.getPackageName())) {
            return;
        }
        if (sbn != null && !onPluginNotificationPosted(sbn, rankingMap)) {"""
    if anchor not in text:
        raise SystemExit(f"{path}: onNotificationPosted anchor missing")
    text = text.replace(anchor, insert, 1)
    write(path, text)


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1])
    if not (source / "build").is_dir():
        raise SystemExit(f"source tree not ready: {source}")

    patch_clipboard_service(source)
    patch_screen_undim_detector(source)
    patch_notification_listener(source)
    print("[artistos-exthm] apply_exthm_framework.py done")


if __name__ == "__main__":
    main()
