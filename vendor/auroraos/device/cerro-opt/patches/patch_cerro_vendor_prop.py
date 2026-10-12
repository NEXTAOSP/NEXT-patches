#!/usr/bin/env python3
"""Add OP12-style SF idle/power timers to device/nubia/cerro/vendor.prop."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "# AuroraOS: CERRO_OP12_SF (cerro device)"

BLOCK = """\
# Graphics (AuroraOS / OP12 waffle-aligned)
ro.surface_flinger.set_idle_timer_ms=80
ro.surface_flinger.set_display_power_timer_ms=1000
ro.surface_flinger.set_touch_timer_ms=200
"""


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8") if path.exists() else ""
    if MARKER in text:
        print(f"[cerro-opt] already patched: {path}")
        return
    # Avoid duplicating if common already set idle; device-level override still OK for waffle pattern
    if "ro.surface_flinger.set_idle_timer_ms=" in text and MARKER not in text:
        text = text.rstrip() + "\n\n" + MARKER + "\n"
        path.write_text(text, encoding="utf-8")
        print(f"[cerro-opt] marked existing idle timers: {path}")
        return
    text = text.rstrip() + "\n\n" + BLOCK + MARKER + "\n"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")
    print(f"[cerro-opt] patched cerro vendor.prop: {path}")


def main() -> None:
    patch(Path(sys.argv[1]))


if __name__ == "__main__":
    main()
