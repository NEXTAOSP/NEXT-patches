#!/usr/bin/env python3
"""Remove Wifi/Cellular from LineageModule; ConnectivityModule already binds them."""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "AuroraOS: dedupe connectivity tiles"


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[artistos-lineage] already patched {path}")
        return
    text = re.sub(
        r"import com\.android\.systemui\.qs\.tiles\.CellularTile\n",
        "",
        text,
        count=1,
    )
    text = re.sub(
        r"import com\.android\.systemui\.qs\.tiles\.WifiTile\n",
        "",
        text,
        count=1,
    )
    text = re.sub(
        r"\n    /\*\* Inject CellularTile into tileMap in QSModule \*/\n"
        r"    @Binds\n"
        r"    @IntoMap\n"
        r"    @StringKey\(CellularTile\.TILE_SPEC\)\n"
        r"    fun bindCellularTile\(cellularTile: CellularTile\): QSTileImpl<\*>\n",
        f"\n    // {MARKER}: CellularTile via ConnectivityModule\n",
        text,
        count=1,
    )
    text = re.sub(
        r"\n    /\*\* Inject WifiTile into tileMap in QSModule \*/\n"
        r"    @Binds\n"
        r"    @IntoMap\n"
        r"    @StringKey\(WifiTile\.TILE_SPEC\)\n"
        r"    fun bindWifiTile\(wifiTile: WifiTile\): QSTileImpl<\*>\n",
        f"\n    // {MARKER}: WifiTile via ConnectivityModule\n",
        text,
        count=1,
    )
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-lineage] patched {path}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} LineageModule.kt")
    patch(Path(sys.argv[1]))
