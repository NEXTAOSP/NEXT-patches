#!/usr/bin/env python3
"""Prepare pinned Mihomo plus Aurora source tools without compiling or overwriting edits."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tarfile
import tempfile

ROOT = Path(__file__).resolve().parent.parent
REFERENCE = ROOT / "reference/upstreams/mihomo"
OVERLAY = ROOT / "vendor/auroraos/interconnect/proxy"


def tree_digest(directory):
    result = {}
    for path in sorted(directory.rglob("*")):
        relative = path.relative_to(directory).as_posix()
        if path.is_symlink():
            result[relative] = "link:" + os.readlink(path)
        elif path.is_file():
            result[relative] = hashlib.sha256(path.read_bytes()).hexdigest()
    return result


def prepare(output, check):
    pin = json.loads((ROOT / "config/reference-sources.lock.json").read_text())["mihomo"]
    revision = pin["revision"]
    if len(revision) != 40 or any(c not in "0123456789abcdef" for c in revision):
        raise RuntimeError("Invalid Mihomo source revision")
    actual = subprocess.check_output(["git", "-C", str(REFERENCE), "rev-parse", "HEAD"], text=True).strip()
    if actual != revision:
        raise RuntimeError("Reference checkout does not match the locked Mihomo revision")
    if not output.parent.is_dir():
        raise RuntimeError("Output parent must already exist")
    if output.is_symlink():
        raise RuntimeError("Output must not be a symlink")
    stage = Path(tempfile.mkdtemp(prefix=".aurora-proxy-", dir=output.parent))
    try:
        # Archive only the pinned commit; never copy an upstream build or uncommitted edits.
        with tempfile.TemporaryFile() as archive:
            subprocess.run(["git", "-C", str(REFERENCE), "archive", "--format=tar", revision],
                           stdout=archive, check=True)
            archive.seek(0)
            with tarfile.open(fileobj=archive) as source:
                source.extractall(stage, filter="data")
        for component, target in (("config-import", "aurora-config-import"),
                                  ("policy", "aurora-proxy-policy")):
            destination = stage / "cmd" / target
            if destination.exists():
                raise RuntimeError("Pinned source already contains an Aurora tool path")
            destination.mkdir(parents=True)
            for path in sorted((OVERLAY / component).glob("*.go")):
                shutil.copyfile(path, destination / path.name)
        provenance = {
            "version": 1,
            "mihomo": pin,
            "overlay": {str(path.relative_to(OVERLAY)): hashlib.sha256(path.read_bytes()).hexdigest()
                        for path in sorted(OVERLAY.glob("*/*.go"))},
            "purpose": "source preparation only; no compilation, tests or network changes",
        }
        (stage / "AURORA-PROVENANCE.json").write_text(
            json.dumps(provenance, ensure_ascii=False, sort_keys=True, indent=2) + "\n")
        if output.exists():
            if not output.is_dir() or tree_digest(output) != tree_digest(stage):
                raise RuntimeError("Prepared sources differ; preserved existing directory. Review or select a new output")
            print(f"PASS: prepared proxy sources match pinned baseline and current overlay at {output}")
        elif check:
            raise RuntimeError("Prepared proxy source directory does not exist")
        else:
            stage.rename(output)
            print(f"Prepared proxy sources at {output}")
            print("No compilation or Go tests were run")
    finally:
        if stage.exists():
            shutil.rmtree(stage)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    prepare(args.output.absolute(), args.check)


if __name__ == "__main__":
    try:
        main()
    except (OSError, RuntimeError, subprocess.SubprocessError, tarfile.TarError) as error:
        print(f"FAIL: {error}", file=sys.stderr)
        raise SystemExit(1)
