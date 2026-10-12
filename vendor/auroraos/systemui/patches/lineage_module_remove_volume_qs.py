#!/usr/bin/env python3
"""Remove VolumeQSTile bindings from Evo LineageModule (Lunaris uses VolumeModule)."""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "AuroraOS: VolumeQSTile removed"


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text or "VolumeQSTile" not in text:
        if "VolumeQSTile" not in text:
            print(f"[artistos-lineage] no VolumeQSTile in {path}")
        else:
            print(f"[artistos-lineage] already patched {path}")
        return

    text = re.sub(
        r"import com\.android\.systemui\.qs\.tiles\.VolumeQSTile\n",
        "",
        text,
        count=1,
    )
    text = re.sub(
        r"\n    /\*\* Inject VolumeQSTile into tileMap in QSModule \*/\n"
        r"    @Binds\n"
        r"    @IntoMap\n"
        r"    @StringKey\(VolumeQSTile\.TILE_SPEC\)\n"
        r"    fun bindVolumeQSTile\(volumeQSTile: VolumeQSTile\): QSTileImpl<\*>\n",
        f"\n    // {MARKER}\n",
        text,
        count=1,
    )
    text = re.sub(
        r"\n        @Provides\n"
        r"        @IntoMap\n"
        r"        @StringKey\(VOLUME_TILE_SPEC\)\n"
        r"        fun provideVolumeQSTile\(uiEventLogger: QsEventLogger\): QSTileConfig =\n"
        r"            QSTileConfig\(\n"
        r"                tileSpec = TileSpec\.create\(VOLUME_TILE_SPEC\),\n"
        r"                uiConfig =\n"
        r"                    QSTileUIConfig\.Resource\(\n"
        r"                        iconRes = R\.drawable\.ic_volume_media,\n"
        r"                        labelRes = R\.string\.quick_settings_volume_label\n"
        r"                    \),\n"
        r"                instanceId = uiEventLogger\.getNewInstanceId\(\),\n"
        r"                category = TileCategory\.UTILITIES\n"
        r"            \)\n",
        f"\n        // {MARKER}: provideVolumeQSTile removed\n",
        text,
        count=1,
    )

    if "VolumeQSTile" in text:
        raise SystemExit(f"{path}: failed to remove all VolumeQSTile references")

    path.write_text(text, encoding="utf-8")
    print(f"[artistos-lineage] patched {path}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} LineageModule.kt")
    patch(Path(sys.argv[1]))
