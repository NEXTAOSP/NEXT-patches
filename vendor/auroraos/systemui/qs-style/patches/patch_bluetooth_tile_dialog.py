#!/usr/bin/env python3
"""Gate Bluetooth tile dialog on Settings.System.QS_BT_SHOW_DIALOG (InfinityX).

MARKER: AuroraOS: QS_BT_SHOW_DIALOG
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: QS_BT_SHOW_DIALOG"


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <frameworks/base>")
    path = (
        Path(sys.argv[1])
        / "packages/SystemUI/src/com/android/systemui/qs/tiles/BluetoothTile.java"
    )
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[qs-style] already patched {path.name}")
        return

    old = (
        "    protected void handleClickEvent(@Nullable Expandable expandable) {\n"
        "        if (mFeatureFlags.isEnabled(Flags.BLUETOOTH_QS_TILE_DIALOG)) {\n"
        "            mDetailsContentViewModel.get().showDialog(expandable);\n"
        "        } else {\n"
        "            // Secondary clicks are header clicks, just toggle.\n"
        "            toggleBluetooth();\n"
        "        }\n"
        "    }\n"
    )
    new = (
        "    protected void handleClickEvent(@Nullable Expandable expandable) {\n"
        f"        // {MARKER}\n"
        "        boolean showDialog = Settings.System.getIntForUser(\n"
        "                mContext.getContentResolver(),\n"
        "                Settings.System.QS_BT_SHOW_DIALOG,\n"
        "                1,\n"
        "                UserHandle.USER_CURRENT) != 0;\n"
        "        if (showDialog && mFeatureFlags.isEnabled(Flags.BLUETOOTH_QS_TILE_DIALOG)) {\n"
        "            mDetailsContentViewModel.get().showDialog(expandable);\n"
        "        } else {\n"
        "            // Secondary clicks are header clicks, just toggle.\n"
        "            toggleBluetooth();\n"
        "        }\n"
        "    }\n"
    )
    if old not in text:
        raise SystemExit(f"{path.name}: handleClickEvent anchor not found")
    text = text.replace(old, new, 1)

    if "import android.os.UserHandle;" not in text:
        text = text.replace(
            "import android.os.Handler;\n",
            "import android.os.Handler;\nimport android.os.UserHandle;\n",
            1,
        )
    if "import android.provider.Settings;" not in text:
        text = text.replace(
            "import android.os.UserHandle;\n",
            "import android.os.UserHandle;\nimport android.provider.Settings;\n",
            1,
        )

    path.write_text(text, encoding="utf-8")
    print(f"[qs-style] patched {path.name}: QS_BT_SHOW_DIALOG")


if __name__ == "__main__":
    main()
