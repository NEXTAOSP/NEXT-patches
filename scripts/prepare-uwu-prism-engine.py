#!/usr/bin/env python3
"""Stage the Aurora PrismEngine Soong modules and checksum-pinned Maven dependencies."""

import argparse
import hashlib
from pathlib import Path
import shutil
import tempfile
from urllib.request import urlopen
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

ROOT = Path(__file__).resolve().parent.parent
ENGINE = ROOT / "vendor/auroraos/prism-engine"
STUDIO = ROOT / "vendor/auroraos/prism-studio"
ARTIFACTS = {}


def matches(expected, actual):
    expected_paths = {path.relative_to(expected) for path in expected.rglob("*") if path.is_file()}
    actual_paths = {path.relative_to(actual) for path in actual.rglob("*") if path.is_file()}
    return expected_paths == actual_paths and all(
        not (actual / path).is_symlink()
        and (expected / path).read_bytes() == (actual / path).read_bytes()
        for path in expected_paths
    )


def stage_studio(external):
    destination = external / "aurora-prism-studio"
    if destination.is_symlink() or (destination.exists() and not destination.is_dir()):
        raise SystemExit(f"Expected a regular directory at {destination}")
    with tempfile.TemporaryDirectory(prefix=".aurora-prism-studio-", dir=external) as tmp:
        staged = Path(tmp) / "studio"
        shutil.copytree(STUDIO, staged)
        bundles = staged / "bundled-themes"
        bundles.mkdir()
        for theme in sorted((staged / "prism-studio/themes").iterdir()):
            with ZipFile(bundles / f"{theme.name}.prism", "w") as archive:
                for member in sorted(path for path in theme.rglob("*") if path.is_file()):
                    entry = ZipInfo(member.relative_to(theme).as_posix())
                    archive.writestr(entry, member.read_bytes(), ZIP_DEFLATED)
        if destination.exists():
            if not matches(staged, destination):
                raise SystemExit(f"Existing source differs from the pinned Prism Studio: {destination}")
        else:
            staged.rename(destination)
    print(destination)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source-dir", type=Path, default=ROOT / "source")
    args = parser.parse_args()
    external = args.source_dir.resolve() / "external"
    if not external.is_dir():
        parser.error(f"Missing AOSP external directory: {external}")
    destination = external / "aurora-prism-engine"
    if destination.is_symlink() or (destination.exists() and not destination.is_dir()):
        raise SystemExit(f"Expected a regular directory at {destination}")
    with tempfile.TemporaryDirectory(prefix=".aurora-prism-engine-", dir=external) as tmp:
        staged = Path(tmp) / "engine"
        shutil.copytree(ENGINE, staged)
        prebuilts = staged / "prebuilts"
        prebuilts.mkdir()
        for artifact, digest in ARTIFACTS.items():
            existing = destination / "prebuilts" / f"{artifact}.aar"
            if existing.is_file():
                content = existing.read_bytes()
            else:
                url = f"https://repo.maven.apache.org/maven2/com/materialkolor/{artifact}/5.0.1/{artifact}-5.0.1.aar"
                with urlopen(url, timeout=30) as response:
                    content = response.read()
            if hashlib.sha256(content).hexdigest() != digest:
                raise SystemExit(f"SHA-256 mismatch: {artifact}")
            (prebuilts / f"{artifact}.aar").write_bytes(content)
        if destination.exists():
            if not matches(staged, destination):
                raise SystemExit(f"Existing source differs from the pinned PrismEngine: {destination}")
        else:
            staged.rename(destination)
    print(destination)
    stage_studio(external)


if __name__ == "__main__":
    main()
