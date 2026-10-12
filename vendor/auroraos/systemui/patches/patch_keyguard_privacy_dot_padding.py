#!/usr/bin/env python3
"""AuroraOS: Keyguard status bar uses aurora_privacy_dot_min_padding setting."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: keyguard privacy dot padding"


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[keyguard-privacy] already patched {path}")
        return

    if "void loadDimens()" not in text:
        print(f"[keyguard-privacy] skip: loadDimens missing")
        return

    for imp in (
        "import android.provider.Settings;",
        "import android.os.UserHandle;",
    ):
        if imp not in text:
            anchor = "import android.content.res.Resources;"
            text = text.replace(anchor, anchor + "\n" + imp, 1)

    old = """        mMinDotWidth = res.getDimensionPixelSize(
                R.dimen.ongoing_appops_dot_min_padding);"""
    new = f"""        // {MARKER}
        int paddingDp = Settings.System.getIntForUser(
                getContext().getContentResolver(),
                "aurora_privacy_dot_min_padding",
                -1,
                UserHandle.USER_CURRENT);
        if (paddingDp < 0) {{
            mMinDotWidth = res.getDimensionPixelSize(
                    R.dimen.ongoing_appops_dot_min_padding);
        }} else {{
            mMinDotWidth = (int) (paddingDp * res.getDisplayMetrics().density);
        }}"""
    if old not in text:
        print(f"[keyguard-privacy] skip: anchor missing")
        return
    text = text.replace(old, new, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[keyguard-privacy] patched {path}")


def main() -> int:
    if len(sys.argv) < 2:
        print("usage: patch_keyguard_privacy_dot_padding.py <KeyguardStatusBarView.java>")
        return 1
    patch(Path(sys.argv[1]))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
