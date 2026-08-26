#!/usr/bin/env python3
"""PlasmaOS: refresh PhoneStatusBarView when content insets change (privacy pad live)."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: refresh status bar on insets change"


def patch_view(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[plasma-sb-refresh] already patched {path.name}")
        return
    anchor = "    private void updateSafeInsets() {"
    if anchor not in text:
        raise SystemExit(f"updateSafeInsets missing in {path}")
    insert = f"""    /** {MARKER} */
    public void refreshContentInsets() {{
        updateSafeInsets();
        requestLayout();
    }}

{anchor}"""
    path.write_text(text.replace(anchor, insert, 1), encoding="utf-8")
    print(f"[plasma-sb-refresh] patched {path.name}")


def patch_controller(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[plasma-sb-refresh] already patched {path.name}")
        return

    if "import com.android.systemui.statusbar.layout.StatusBarContentInsetsChangedListener" not in text:
        text = text.replace(
            "import com.android.systemui.statusbar.layout.StatusBarContentInsetsProvider",
            "import com.android.systemui.statusbar.layout.StatusBarContentInsetsChangedListener\n"
            "import com.android.systemui.statusbar.layout.StatusBarContentInsetsProvider",
            1,
        )

    old = """        statusBarContentInsetsProvider?.let {
            mView.setHasCornerCutoutFetcher { it.currentRotationHasCornerCutout() }
            mView.setInsetsFetcher { it.getStatusBarContentInsetsForCurrentRotation() }
        }"""
    new = f"""        statusBarContentInsetsProvider?.let {{
            mView.setHasCornerCutoutFetcher {{ it.currentRotationHasCornerCutout() }}
            mView.setInsetsFetcher {{ it.getStatusBarContentInsetsForCurrentRotation() }}
            // {MARKER}
            it.addCallback(
                object : StatusBarContentInsetsChangedListener {{
                    override fun onStatusBarContentInsetsChanged() {{
                        mView.refreshContentInsets()
                    }}
                }}
            )
        }}"""
    if old not in text:
        raise SystemExit(f"controller anchor missing in {path}")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[plasma-sb-refresh] patched {path.name}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <SOURCE_DIR>")
    root = Path(sys.argv[1])
    view = (
        root
        / "frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/phone/PhoneStatusBarView.java"
    )
    ctrl = (
        root
        / "frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/phone/PhoneStatusBarViewController.kt"
    )
    if not view.is_file() or not ctrl.is_file():
        raise SystemExit("PhoneStatusBarView(Controller) missing")
    patch_view(view)
    patch_controller(ctrl)
