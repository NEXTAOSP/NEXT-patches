#!/usr/bin/env python3
"""Add per-type UDFPS lock icon scale API to UdfpsIconDrawable."""
from __future__ import annotations

import sys
from pathlib import Path

METHOD = """
    /** PlasmaOS: custom icons at 1.0; Lunaris prebuilt pack may use overlay scale. */
    protected float getLockIconDrawScale() {
        if (mCurrentIconType == ICON_TYPE_CUSTOM) {
            return 1.0f;
        }
        return mContext.getResources().getFloat(R.dimen.config_udfps_prebuilt_icon_scale);
    }
"""


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if "getLockIconDrawScale" in text:
        print(f"[plasma-udfps] already patched {path}")
        return
    anchor = "    private void updateIcon() {"
    if anchor not in text:
        raise SystemExit(f"{path}: missing updateIcon anchor")
    text = text.replace(anchor, METHOD + "\n" + anchor, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[plasma-udfps] patched {path}")


def main() -> None:
    patch(Path(sys.argv[1]))


if __name__ == "__main__":
    main()
