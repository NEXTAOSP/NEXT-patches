#!/usr/bin/env python3
"""Host replay test for Neoteric HideDeveloperStatus patches."""
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
APPLY = ROOT / "scripts/apply-uwu-neoteric-hide-developer-status.py"


def run(action: str) -> str:
    proc = subprocess.run(
        [sys.executable, str(APPLY), action],
        cwd=ROOT,
        capture_output=True,
        text=True,
        check=True,
    )
    return proc.stdout + proc.stderr


def main() -> None:
    out = run("check")
    if "applied" not in out and "ready" not in out:
        raise SystemExit(f"unexpected check output:\n{out}")
    # Prefer starting from applied so revert is meaningful.
    if "ready" in out and "applied" not in out.splitlines()[0]:
        # mixed: ensure apply first
        run("apply")
    run("check")
    run("revert")
    out = run("check")
    if "ready" not in out:
        raise SystemExit(f"expected ready after revert:\n{out}")
    run("apply")
    out = run("check")
    if "applied" not in out:
        raise SystemExit(f"expected applied after apply:\n{out}")
    # idempotent apply
    out = run("apply")
    if "0 repositories changed" not in out:
        raise SystemExit(f"expected idempotent apply:\n{out}")
    print("test-uwu-neoteric-hide-developer-replay: ok")


if __name__ == "__main__":
    main()
