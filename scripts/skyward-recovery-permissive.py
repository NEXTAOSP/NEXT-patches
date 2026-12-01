#!/usr/bin/env python3
"""Make only the staged Skyward recovery domain permissive."""

import argparse
import subprocess
import tempfile
from pathlib import Path


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("root", type=Path)
    parser.add_argument("host_tools", type=Path)
    args = parser.parse_args()
    policy = args.root / "sepolicy"
    if not policy.is_file():
        parser.error(f"missing recovery policy: {policy}")

    with tempfile.TemporaryDirectory() as directory:
        cil = Path(directory) / "recovery.cil"
        updated = Path(directory) / "sepolicy"
        subprocess.run(
            [args.host_tools / "checkpolicy", "-b", "-M", "-C", "-o", cil, policy],
            check=True,
        )
        text = cil.read_text()
        if "(typepermissive recovery)" not in text:
            cil.write_text(text + "\n(typepermissive recovery)\n")
        subprocess.run(
            [args.host_tools / "secilc", "-M", "true", "-G", "-N", "-c", "30",
             "-o", updated, "-f", "/dev/null", cil],
            check=True,
        )
        updated.replace(policy)


if __name__ == "__main__":
    main()
