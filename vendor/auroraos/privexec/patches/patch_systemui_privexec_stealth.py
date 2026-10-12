#!/usr/bin/env python3
"""Hook AuroraPrivexecStealth into CentralSurfacesImpl.start()."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: privexec stealth"


def main() -> None:
    path = Path(sys.argv[1])
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[privexec] CentralSurfaces already patched")
        return
    imp = "import com.android.systemui.plasma.AuroraPrivexecStealth;\n"
    if imp not in text:
        text = text.replace(
            "package com.android.systemui.statusbar.phone;\n",
            "package com.android.systemui.statusbar.phone;\n\n" + imp,
            1,
        )
    # Prefer start() body
    anchor = "    public void start() {\n"
    if anchor not in text:
        raise SystemExit(f"[privexec] start() missing in {path}")
    insert = f"""    public void start() {{
        // {MARKER}
        AuroraPrivexecStealth.start(mContext);
"""
    text = text.replace(anchor, insert, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[privexec] patched {path}")


if __name__ == "__main__":
    main()
