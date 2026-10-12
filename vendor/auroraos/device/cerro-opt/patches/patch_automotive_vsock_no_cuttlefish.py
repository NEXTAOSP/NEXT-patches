#!/usr/bin/env python3
"""Only when cuttlefish is absent: strip cuttlefish deps from automotive_vsock_proxy.

Prefer Voltage local_manifest `slim-voltage.xml` (keeps cuttlefish). Artist `slim.xml`
removes cuttlefish and then soong fails on cuttlefish_base / CfVkmsTestUtils.
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "// AuroraOS: slim.xml removed cuttlefish — drop cuttlefish_base deps"

BLOCK = """cc_binary {
    name: "automotive_vsock_proxy",
    enabled: false,
    srcs: ["proxy.cpp"],
    shared_libs: [
        "libProxyConfig",
    ],
    host_supported: false,
    vendor: true,
}
"""


def main() -> None:
    if len(sys.argv) < 2:
        raise SystemExit(f"usage: {sys.argv[0]} <SOURCE_DIR>")
    root = Path(sys.argv[1])
    if (root / "device/google/cuttlefish/Android.bp").is_file():
        print("[cerro-opt] cuttlefish present — skip automotive_vsock stub")
        return
    path = root / "platform_testing/tools/automotive/proxy/Android.bp"
    if not path.is_file():
        print(f"[cerro-opt] skip missing {path}")
        return
    text = path.read_text(encoding="utf-8")
    if MARKER in text and 'defaults: ["cuttlefish_base"]' not in text:
        print(f"[cerro-opt] already patched: {path}")
        return
    pat = re.compile(
        r'(?ms)^cc_binary \{\n    name: "automotive_vsock_proxy",.*?\n\}\n'
    )
    if not pat.search(text):
        raise SystemExit(f"automotive_vsock_proxy block missing in {path}")
    text = pat.sub(MARKER + "\n" + BLOCK, text, count=1)
    path.write_text(text, encoding="utf-8")
    print(f"[cerro-opt] stripped cuttlefish from automotive_vsock_proxy: {path}")


if __name__ == "__main__":
    main()
