#!/usr/bin/env python3
"""Replace Evo-only MetricsEvent.EVOLVER with 0 for Lunaris builds."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: EVOLVER -> 0"


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if "MetricsEvent.EVOLVER" not in text:
        return
    text = text.replace("MetricsEvent.EVOLVER", "0 /* " + MARKER + " */")
    path.write_text(text, encoding="utf-8")
    print(f"[artistos-evo-metrics] patched {path}")


def main() -> None:
    root = Path(sys.argv[1]) if len(sys.argv) > 1 else None
    if root is None:
        raise SystemExit("usage: evo_metrics_event.py <SystemUI/src>")
    tiles = root / "com/android/systemui/qs/tiles"
    if not tiles.is_dir():
        raise SystemExit(f"missing tiles dir: {tiles}")
    for path in sorted(tiles.rglob("*")):
        if path.suffix in {".java", ".kt"}:
            patch(path)
    evolution = root / "com/android/systemui/evolution"
    if evolution.is_dir():
        for path in sorted(evolution.rglob("*")):
            if path.suffix in {".java", ".kt"}:
                patch(path)


if __name__ == "__main__":
    main()
