#!/usr/bin/env python3
"""Replay or check the ZeroTier retention integration on the pinned cerro baseline."""
from pathlib import Path
import runpy

ROOT = Path(__file__).resolve().parent.parent

if __name__ == "__main__":
    implementation = runpy.run_path(str(ROOT / "scripts/apply-uwu-first-five.py"))
    entry = implementation["main"]
    entry.__globals__["SERIES"] = ROOT / "patches/uwu/zerotier-retention"
    entry()
