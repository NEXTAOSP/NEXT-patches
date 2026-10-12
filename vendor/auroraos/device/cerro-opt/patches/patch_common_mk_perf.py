#!/usr/bin/env python3
"""Wire OP12-style perf XML copies into sm8650-common common.mk (no oplus HAL)."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "# AuroraOS: CERRO_OP12_PERF xml"
SNIPPET = """\
# AuroraOS: CERRO_OP12_PERF xml
PRODUCT_COPY_FILES += \\
    $(COMMON_PATH)/configs/perf/perfboostsconfig.xml:$(TARGET_COPY_OUT_VENDOR)/etc/perf/perfboostsconfig.xml \\
    $(COMMON_PATH)/configs/perf/perfconfigstore.xml:$(TARGET_COPY_OUT_VENDOR)/etc/perf/perfconfigstore.xml

"""


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text or "configs/perf/perfboostsconfig.xml" in text:
        print(f"[cerro-opt] common.mk perf already wired: {path}")
        return
    anchor = "vendor/qcom/opensource/power/config/pineapple/powerhint.xml:$(TARGET_COPY_OUT_VENDOR)/etc/powerhint.xml"
    idx = text.find(anchor)
    if idx < 0:
        raise SystemExit(f"{path}: missing powerhint.xml PRODUCT_COPY_FILES anchor")
    # insert after the PRODUCT_COPY_FILES block containing powerhint
    # find end of that line
    line_end = text.find("\n", idx)
    insert_at = line_end + 1
    text = text[:insert_at] + "\n" + SNIPPET + text[insert_at:]
    path.write_text(text, encoding="utf-8")
    print(f"[cerro-opt] wired perf XML into common.mk: {path}")


def main() -> None:
    patch(Path(sys.argv[1]))


if __name__ == "__main__":
    main()
