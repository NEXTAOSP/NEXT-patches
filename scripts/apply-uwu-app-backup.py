#!/usr/bin/env python3
"""Apply/check/revert Aurora's Shinkai application-backup port on pinned uwu sources."""
from pathlib import Path
import runpy

ROOT = Path(__file__).resolve().parent.parent


def main():
    # Share baseline checks, all-project preflight, rollback, and the source-tree lock.
    implementation = runpy.run_path(str(ROOT / "scripts/apply-uwu-first-five.py"))
    entrypoint = implementation["main"]
    entrypoint.__globals__["SERIES"] = ROOT / "patches/uwu/app-backup"
    entrypoint()


if __name__ == "__main__":
    main()
