#!/usr/bin/env python3
"""Include aurora_gapps_reserved.mk from cerro BoardConfig.mk."""
from __future__ import annotations

import shutil
import sys
from pathlib import Path

MARKER = "AuroraOS: extra reserved space for recovery GApps"


def patch(boardconfig: Path, snippet: Path) -> None:
    dst = boardconfig.parent / "aurora_gapps_reserved.mk"
    shutil.copy2(snippet, dst)
    print(f"[gapps-reserved] -> {dst}")
    text = boardconfig.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[gapps-reserved] already patched {boardconfig}")
        return
    include = (
        f"\n# {MARKER}\n"
        "include device/nubia/cerro/aurora_gapps_reserved.mk\n"
    )
    boardconfig.write_text(text.rstrip() + include, encoding="utf-8")
    print(f"[gapps-reserved] -> {boardconfig}")


def main() -> None:
    if len(sys.argv) != 3:
        raise SystemExit(f"usage: {sys.argv[0]} <BoardConfig.mk> <aurora_gapps_reserved.mk>")
    patch(Path(sys.argv[1]), Path(sys.argv[2]))


if __name__ == "__main__":
    main()
