#!/usr/bin/env python3
"""Optionally append Magisk GPU-mod safe props (CERRO_GPU_MOD_PROPS=1)."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "# AuroraOS: CERRO_GPU_MOD_PROPS"

BLOCK = """\
# AuroraOS: CERRO_GPU_MOD_PROPS (from 魔改GPU驱动, curated; no skiavk force)
debug.renderengine.backend=skiaglutthreaded
debug.hwui.skip_empty_damage=true
ro.surface_flinger.clear_slots_with_set_layer_buffer=true
"""


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[cerro-opt] GPU mod props already present: {path}")
        return
    text = text.rstrip() + "\n\n" + BLOCK + MARKER + "\n"
    path.write_text(text, encoding="utf-8")
    print(f"[cerro-opt] appended GPU mod props: {path}")


def main() -> None:
    patch(Path(sys.argv[1]))


if __name__ == "__main__":
    main()
