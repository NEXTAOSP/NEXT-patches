#!/usr/bin/env python3
"""Host replay test for Aurora Thermal Runaway Guard patches."""
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
APPLY = ROOT / "scripts/apply-uwu-thermal-runaway-guard.py"


def run(action: str, *extra: str) -> str:
    proc = subprocess.run(
        [sys.executable, str(APPLY), action, *extra],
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
    if "ready" in out:
        run("apply")
    run("check", "--require-applied")
    run("revert")
    out = run("check")
    if "ready" not in out:
        raise SystemExit(f"expected ready after revert:\n{out}")
    run("apply")
    out = run("check", "--require-applied")
    if "applied" not in out:
        raise SystemExit(f"expected applied after apply:\n{out}")
    out = run("apply")
    if "0 repositories changed" not in out:
        raise SystemExit(f"expected idempotent apply:\n{out}")
    print("test-uwu-thermal-runaway-guard-replay: ok")


if __name__ == "__main__":
    main()
