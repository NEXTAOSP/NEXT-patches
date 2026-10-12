#!/usr/bin/env python3
"""AuroraOS: block third-party Activity starts during KSU late-load lockdown."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: KSU late-load lockdown"

HOOK = f"""
        // {MARKER}: deny user-app Activity starts until soft-reboot (except allow_pkg).
        if (err == ActivityManager.START_SUCCESS && aInfo != null
                && "1".equals(android.os.SystemProperties.get("sys.aurora.ksu.lockdown", "0"))) {{
            final int appUid = aInfo.applicationInfo != null ? aInfo.applicationInfo.uid : -1;
            if (android.os.UserHandle.getAppId(appUid) >= android.os.Process.FIRST_APPLICATION_UID) {{
                final String pkg = aInfo.packageName;
                final String allow = android.os.SystemProperties.get("sys.aurora.ksu.allow_pkg", "");
                if (!"org.auroraos.ksuloading".equals(pkg)
                        && (allow.isEmpty() || !allow.equals(pkg))) {{
                    Slog.w(TAG, "{MARKER}: block start " + pkg);
                    err = ActivityManager.START_ABORTED;
                }}
            }}
        }}
"""


def main() -> int:
    if len(sys.argv) < 2:
        print("usage: patch_activity_starter_ksu_lockdown.py <SOURCE_DIR>", file=sys.stderr)
        return 2
    root = Path(sys.argv[1])
    path = root / "frameworks/base/services/core/java/com/android/server/wm/ActivityStarter.java"
    if not path.is_file():
        print(f"[ksu-lockdown] skip missing {path}")
        return 0
    text = path.read_text()
    if MARKER in text:
        print("[ksu-lockdown] ActivityStarter already patched")
        return 0
    anchor = "        final int userId = UserHelper.getUserId(aInfo);"
    if anchor not in text:
        print("[ksu-lockdown] ERROR: anchor not found", file=sys.stderr)
        return 1
    text = text.replace(anchor, HOOK + "\n" + anchor, 1)
    path.write_text(text)
    print(f"[ksu-lockdown] patched {path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
