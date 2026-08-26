#!/usr/bin/env python3
"""Tighten camera-daemon cpuset (0-7 -> 0-5) to cut heat under camera/preview."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "# PlasmaOS: CERRO_CAMERA_CPUSET"
OLD = "write /dev/cpuset/camera-daemon/cpus 0-7"
NEW = "write /dev/cpuset/camera-daemon/cpus 0-5"


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text or NEW in text:
        print(f"[cerro-opt] camera cpuset already applied: {path}")
        return
    if OLD not in text:
        raise SystemExit(f"{path}: missing anchor {OLD!r}")
    text = text.replace(OLD, NEW + f"\n    {MARKER}", 1)
    path.write_text(text, encoding="utf-8")
    print(f"[cerro-opt] camera cpuset 0-5: {path}")


def main() -> None:
    patch(Path(sys.argv[1]))


if __name__ == "__main__":
    main()
