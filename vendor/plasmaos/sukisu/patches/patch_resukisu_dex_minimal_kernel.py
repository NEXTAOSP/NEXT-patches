#!/usr/bin/env python3
"""PlasmaOS: lower MINIMAL_SUPPORTED_KERNEL in release Manager dex (R8 obfuscates Kotlin)."""
from __future__ import annotations

import hashlib
import struct
import sys
import zipfile
import zlib
from pathlib import Path

OLD_MIN = 35002
NEW_MIN = 30000


def fix_dex_header(data: bytearray) -> None:
    """Recompute checksum (Adler32 from offset 12) and SHA-1 (from offset 32)."""
    data[12:32] = hashlib.sha1(data[32:]).digest()
    checksum = zlib.adler32(data[12:]) & 0xffffffff
    struct.pack_into("<I", data, 8, checksum)


def patch_dex(data: bytearray) -> int:
    old = struct.pack("<I", OLD_MIN)
    new = struct.pack("<I", NEW_MIN)
    count = 0
    start = 0
    while True:
        idx = data.find(old, start)
        if idx < 0:
            break
        data[idx:idx + 4] = new
        count += 1
        start = idx + 4
    if count:
        fix_dex_header(data)
    return count


def patch_apk(apk: Path) -> int:
    tmp = apk.with_suffix(".patched.apk")
    total = 0
    with zipfile.ZipFile(apk, "r") as zin, zipfile.ZipFile(tmp, "w") as zout:
        for info in zin.infolist():
            blob = bytearray(zin.read(info.filename))
            if info.filename.endswith(".dex"):
                n = patch_dex(blob)
                if n:
                    print(f"[plasma-manager-dex] {info.filename}: {OLD_MIN} -> {NEW_MIN} x{n}")
                    total += n
            zout.writestr(info, bytes(blob))
    tmp.replace(apk)
    return total


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <apk>")
    apk = Path(sys.argv[1])
    if not apk.is_file():
        raise SystemExit(f"missing {apk}")
    n = patch_apk(apk)
    print(f"[plasma-manager-dex] patched {apk} ({n} replacements)")


if __name__ == "__main__":
    main()
