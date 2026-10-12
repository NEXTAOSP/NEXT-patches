#!/usr/bin/env python3
"""Strip Lineage/Voltage adbroot SELinux types so compiled policy has no ADB_ROOT_CONTEXT.

Native Test flags type `adbroot` / `adbroot_exec` in /sys/fs/selinux/policy even when
adb_root is not running. Empty the domain and drop all references.

MARKER: AuroraOS: stripped adbroot
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: stripped adbroot"
STUB = f"# {MARKER} (Native Test ADB_ROOT_CONTEXT)\n"
NEEDLES = ("adbroot", "adb_root")
CONTEXT_NAMES = {
    "file_contexts",
    "service_contexts",
    "property_contexts",
    "seapp_contexts",
}
REL_DIRS = (
    "device/voltage/sepolicy/common/private",
    "device/lineage/sepolicy/common/private",
)


def should_drop(line: str) -> bool:
    return any(n in line for n in NEEDLES)


def strip_file(path: Path) -> bool:
    if path.name == "adbroot.te":
        if path.read_text(encoding="utf-8") == STUB:
            return False
        path.write_text(STUB, encoding="utf-8")
        print(f"[privexec] emptied {path}")
        return True

    text = path.read_text(encoding="utf-8")
    kept = [ln for ln in text.splitlines(keepends=True) if not should_drop(ln)]
    new = "".join(kept)
    if not new.strip():
        new = STUB
    if new == text:
        return False
    path.write_text(new, encoding="utf-8")
    print(f"[privexec] stripped adbroot from {path}")
    return True


def patch_tree(source: Path) -> None:
    changed = 0
    for rel in REL_DIRS:
        d = source / rel
        if not d.is_dir():
            print(f"[privexec] skip missing {d}")
            continue
        for path in sorted(d.iterdir()):
            if not path.is_file():
                continue
            if path.suffix != ".te" and path.name not in CONTEXT_NAMES:
                continue
            if strip_file(path):
                changed += 1
    if changed == 0:
        print("[privexec] adbroot sepolicy already stripped")
    else:
        print(f"[privexec] adbroot sepolicy stripped ({changed} files)")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit("usage: patch_strip_adbroot_sepolicy.py <SOURCE_DIR>")
    patch_tree(Path(sys.argv[1]))


if __name__ == "__main__":
    main()
