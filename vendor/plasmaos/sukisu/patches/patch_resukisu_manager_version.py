#!/usr/bin/env python3
"""PlasmaOS: KSU_VERSION must match official release Manager versionCode (shallow git rev-list is wrong)."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: align KSU_VERSION with official release Manager"


def patch_kbuild(kbuild: Path) -> None:
    text = kbuild.read_text(encoding="utf-8")
    if MARKER in text:
        return
    anchor = "KSU_VERSION := $(shell expr 30000 + $(KSU_LOCAL_VERSION) + 700)"
    if anchor not in text:
        raise SystemExit(f"anchor missing in {kbuild}")
    block = f"""{anchor}
# {MARKER}
PLASMA_MANAGER_VER := $(shell cat $(KSU_SRC)/plasma_manager_version 2>/dev/null)
ifneq ($(strip $(PLASMA_MANAGER_VER)),)
KSU_VERSION := $(PLASMA_MANAGER_VER)
endif"""
    kbuild.write_text(text.replace(anchor, block, 1), encoding="utf-8")
    print(f"[plasma-sukisu-version] patched {kbuild}")


def main() -> None:
    if len(sys.argv) < 3:
        raise SystemExit(f"usage: {sys.argv[0]} <kernel/Kbuild> <manager_version_code>")
    kbuild = Path(sys.argv[1])
    ver = int(sys.argv[2].strip())
    ver_file = kbuild.parent / "plasma_manager_version"
    ver_file.write_text(f"{ver}\n", encoding="utf-8")
    patch_kbuild(kbuild)
    init_c = kbuild.parent / "core" / "init.c"
    if init_c.is_file():
        init_c.touch()
    print(f"[plasma-sukisu-version] plasma_manager_version={ver}")


if __name__ == "__main__":
    main()
