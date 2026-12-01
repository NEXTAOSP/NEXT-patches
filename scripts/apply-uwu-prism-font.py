#!/usr/bin/env python3
"""Replay Aurora's custom font settings on the pinned uwuPrism source."""
from pathlib import Path
import runpy

ROOT = Path(__file__).resolve().parent.parent


def main():
    implementation = runpy.run_path(str(ROOT / "scripts/apply-uwu-first-five.py"))
    entrypoint = implementation["main"]
    entrypoint.__globals__["SERIES"] = ROOT / "patches/uwu/prism-font"
    entrypoint()


if __name__ == "__main__":
    main()
