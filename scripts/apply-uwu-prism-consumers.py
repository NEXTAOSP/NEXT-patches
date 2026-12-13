#!/usr/bin/env python3
"""Install the Prism system-channel consumers (QS header, UDFPS icon, slider haptics,
UI sound effects and drawable overrides) into frameworks/base."""

from pathlib import Path
import runpy

ROOT = Path(__file__).resolve().parent.parent


def main():
    implementation = runpy.run_path(str(ROOT / "scripts/apply-uwu-first-five.py"))
    entrypoint = implementation["main"]
    entrypoint.__globals__["SERIES"] = ROOT / "patches/uwu/prism-consumers"
    entrypoint()


if __name__ == "__main__":
    main()
