#!/usr/bin/env python3
"""Start the NectarLink APK build as a user systemd service."""
import datetime
import json
import os
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parent.parent


def main():
    unit = "aurora-nectarlink-build-" + datetime.datetime.now(
        datetime.timezone.utc).strftime("%Y%m%d-%H%M%S")
    logdir = ROOT / "logs/builds" / unit
    logdir.mkdir(parents=True)
    logfile = logdir / "build.log"
    command = [
        "systemd-run", "--user", "--unit=" + unit,
        "--property=Type=exec", "--property=RemainAfterExit=yes",
        "--property=Nice=10", "--property=CPUWeight=50",
        "--property=WorkingDirectory=" + str(ROOT),
        "--property=StandardOutput=append:" + str(logfile),
        "--property=StandardError=inherit",
        sys.executable, str(ROOT / "scripts/build-uwu-nectarlink.py"),
        *sys.argv[1:],
    ]
    result = subprocess.run(command)
    if result.returncode:
        return result.returncode
    print(json.dumps({"unit": unit + ".service", "log": str(logfile)}, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
