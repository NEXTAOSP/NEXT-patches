#!/usr/bin/env python3
"""Replay Aurora OLED Burn-In Care patches on the pinned uwuAOSP baseline."""
import fcntl
from pathlib import Path
import runpy
import sys

ROOT = Path(__file__).resolve().parent.parent

if __name__ == "__main__":
    implementation = runpy.run_path(str(ROOT / "scripts/apply-uwu-first-five.py"))
    entry = implementation["main"]
    entry.__globals__["SERIES"] = ROOT / "patches/uwu/oled-burnin-care"
    if sys.argv[1:2] in (["check"], ["--help"], ["-h"]) or "--source-dir" in sys.argv:
        entry()
    else:
        (ROOT / ".work").mkdir(exist_ok=True)
        with (ROOT / ".work/uwu-build.lock").open("a") as lock:
            try:
                fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
            except BlockingIOError:
                raise SystemExit("A managed build is using the source tree")
            entry()
