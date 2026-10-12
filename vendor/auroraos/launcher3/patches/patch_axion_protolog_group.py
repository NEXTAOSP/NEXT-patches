#!/usr/bin/env python3
"""Align Rising QuickstepProtoLogGroup with Voltage IProtoLogGroup (no isLogToProto)."""
from __future__ import annotations

import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
VENDOR_FILE = ROOT / "patches" / "files" / "QuickstepProtoLogGroup.java"
REL = Path(
    "quickstep/src_protolog/com/android/quickstep/util/QuickstepProtoLogGroup.java"
)


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <Launcher3 root>")
    if not VENDOR_FILE.is_file():
        raise SystemExit(f"missing {VENDOR_FILE}")
    dst = Path(sys.argv[1]) / REL
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(VENDOR_FILE, dst)
    print(f"[axion-protolog] -> {dst}")


if __name__ == "__main__":
    main()
