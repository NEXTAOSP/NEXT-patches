#!/usr/bin/env python3
"""Apply/check/revert the Region Glass v2 (HyperLight + Kyant0) patches:
frameworks/native Region Glass, SystemUI dual-style optics, uwuSettingsExt glass panel."""

from pathlib import Path
import runpy

ROOT = Path(__file__).resolve().parent.parent


def main():
    implementation = runpy.run_path(str(ROOT / "scripts/apply-uwu-first-five.py"))
    entrypoint = implementation["main"]
    entrypoint.__globals__["SERIES"] = ROOT / "patches/uwu/liquid-glass-v2"
    entrypoint()


if __name__ == "__main__":
    main()
