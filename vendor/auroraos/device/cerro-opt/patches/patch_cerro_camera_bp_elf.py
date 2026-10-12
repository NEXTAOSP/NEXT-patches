#!/usr/bin/env python3
"""Add check_elf_files: false to cerro vendor cc_prebuilt_library_shared.

Do NOT add allocator-V1-ndk to shared_libs alongside V2 (Soong: multiple
versions of the same aidl_interface). Lineage patchelf rewrites NEEDED V1→V2;
this is a safety net if any blob still DT_NEEDED V1.
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "// AuroraOS: CERRO_CAMERA_CHECK_ELF"


def patch(bp: Path) -> None:
    text = bp.read_text(encoding="utf-8")
    pattern = re.compile(
        r'(cc_prebuilt_library_shared \{\n    name: "[^"]+",\n)'
        r'(?!    check_elf_files:)',
    )
    repl = r"\1    check_elf_files: false, " + MARKER + "\n"
    new, n = pattern.subn(repl, text)
    if n == 0:
        if MARKER in text or "check_elf_files: false" in text:
            print(f"[camera-bp] already patched: {bp}")
            return
        sys.exit(f"[camera-bp] no cc_prebuilt_library_shared matched: {bp}")
    bp.write_text(new, encoding="utf-8")
    print(f"[camera-bp] check_elf_files: false x{n}: {bp}")


def main() -> None:
    if len(sys.argv) < 2:
        sys.exit("usage: patch_cerro_camera_bp_elf.py <vendor/nubia/cerro/Android.bp>")
    path = Path(sys.argv[1])
    if not path.is_file():
        sys.exit(f"[camera-bp] missing {path}")
    patch(path)


if __name__ == "__main__":
    main()
