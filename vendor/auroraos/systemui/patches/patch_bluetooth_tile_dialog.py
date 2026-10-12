#!/usr/bin/env python3
"""Add InfinityX qs_bt_show_dialog toggle to BluetoothTile."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: qs_bt_show_dialog"
TARGET = "frameworks/base/packages/SystemUI/src/com/android/systemui/qs/tiles/BluetoothTile.java"
OLD = """    private void handleClickEvent(@Nullable Expandable expandable) {
        if (mFeatureFlags.isEnabled(Flags.BLUETOOTH_QS_TILE_DIALOG)) {
            mDetailsContentViewModel.get().showDialog(expandable);
        } else {"""
NEW = f"""    private void handleClickEvent(@Nullable Expandable expandable) {{
        // {MARKER}
        boolean showDialog = Settings.System.getIntForUser(mContext.getContentResolver(),
                Settings.System.QS_BT_SHOW_DIALOG, 1, UserHandle.USER_CURRENT) != 0;
        if (showDialog && mFeatureFlags.isEnabled(Flags.BLUETOOTH_QS_TILE_DIALOG)) {{
            mDetailsContentViewModel.get().showDialog(expandable);
        }} else {{"""


def patch(source_dir: Path) -> None:
    path = source_dir / TARGET
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[artistos-bt-tile] already patched {path}")
        return
    if OLD not in text:
        raise SystemExit(f"[artistos-bt-tile] unexpected {path}")
    if "import android.os.UserHandle;" not in text:
        text = text.replace(
            "import android.os.Handler;",
            "import android.os.Handler;\nimport android.os.UserHandle;",
            1,
        )
    if "import android.provider.Settings;" not in text:
        text = text.replace(
            "import android.service.quicksettings.Tile;",
            "import android.provider.Settings;\nimport android.service.quicksettings.Tile;",
            1,
        )
    text = text.replace(OLD, NEW, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-bt-tile] patched {path}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source_dir>")
    patch(Path(sys.argv[1]))
