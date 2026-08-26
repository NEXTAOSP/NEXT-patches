#!/usr/bin/env python3
"""Rewrite A16 CamX DT_NEEDED allocator-V1-ndk → V2-ndk (Lineage extract-files blob_fixup).

Voltage/AOSP Android.bp lists allocator-V2-ndk. Raw NebulaAIOS 2.0.13 blobs
need V1; adding both V1+V2 to shared_libs makes Soong reject the module.
patchelf keeps a single NEEDED and matches the existing BP.
"""
from __future__ import annotations

import shutil
import subprocess
import sys
from pathlib import Path

OLD = "android.hardware.graphics.allocator-V1-ndk.so"
NEW = "android.hardware.graphics.allocator-V2-ndk.so"
MARKER_NAME = ".plasma-a16-elf-v2"


def has_needed(path: Path, lib: str) -> bool:
    try:
        out = subprocess.check_output(
            ["readelf", "-d", str(path)],
            stderr=subprocess.DEVNULL,
            text=True,
        )
    except (subprocess.CalledProcessError, FileNotFoundError):
        return False
    return lib in out


def patch_tree(root: Path) -> int:
    n = 0
    if not root.is_dir():
        print(f"[camera-elf] skip: not a dir {root}", file=sys.stderr)
        return 0
    patchelf = shutil.which("patchelf")
    if not patchelf:
        sys.exit("[camera-elf] patchelf not found")
    for so in root.rglob("*.so"):
        if not has_needed(so, OLD):
            continue
        subprocess.check_call(
            [patchelf, "--replace-needed", OLD, NEW, str(so)]
        )
        if has_needed(so, OLD):
            sys.exit(f"[camera-elf] still NEEDED {OLD}: {so}")
        print(f"[camera-elf] {so.relative_to(root)}: V1→V2")
        n += 1
    stamp = root / MARKER_NAME
    stamp.write_text(f"patched {n} libs V1→V2\n", encoding="utf-8")
    print(f"[camera-elf] done, {n} libs under {root}")
    return n


def main() -> None:
    if len(sys.argv) < 2:
        sys.exit("usage: patch_cerro_camera_elf.py <staging-or-proprietary-dir>")
    patch_tree(Path(sys.argv[1]).resolve())


if __name__ == "__main__":
    main()
