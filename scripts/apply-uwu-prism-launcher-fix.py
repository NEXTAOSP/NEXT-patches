#!/usr/bin/env python3
"""Add aurora_prism_runtime to Launcher3QuickStepLib's compile-time static libs."""

from pathlib import Path
import runpy

ROOT = Path(__file__).resolve().parent.parent


def main():
    implementation = runpy.run_path(str(ROOT / "scripts/apply-uwu-first-five.py"))
    entrypoint = implementation["main"]
    entrypoint.__globals__["SERIES"] = ROOT / "patches/uwu/prism-launcher-fix"
    entrypoint()


if __name__ == "__main__":
    main()
