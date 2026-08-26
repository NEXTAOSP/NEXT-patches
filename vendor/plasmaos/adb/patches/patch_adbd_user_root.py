#!/usr/bin/env python3
"""Allow adb root on user builds when persist.sys.adb.root_ok=1.

Does not touch ro.debuggable or ro.adb.secure.
MARKER: PlasmaOS: user adb root
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "PlasmaOS: user adb root"


def patch_restart(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[adb-root] already patched {path}")
        return
    old = """    if (!__android_log_is_debuggable()) {
        WriteFdExactly(fd.get(), "adbd cannot run as root in production builds\\n");
        return;
    }"""
    new = f"""    // {MARKER}
    bool plasma_root_ok = android::base::GetBoolProperty("persist.sys.adb.root_ok", false);
    if (!__android_log_is_debuggable() && !plasma_root_ok) {{
        WriteFdExactly(fd.get(), "adbd cannot run as root in production builds\\n");
        return;
    }}"""
    if old not in text:
        raise SystemExit(f"[adb-root] restart_service.cpp anchor missing: {path}")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[adb-root] patched {path}")


def patch_main(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[adb-root] already patched {path}")
        return
    old = """    if (ro_debuggable && adb_root) {
        drop = false;
    }"""
    new = f"""    // {MARKER}
    bool plasma_root_ok = android::base::GetBoolProperty("persist.sys.adb.root_ok", false);
    if ((ro_debuggable || plasma_root_ok) && adb_root) {{
        drop = false;
    }}"""
    if old not in text:
        raise SystemExit(f"[adb-root] main.cpp drop-privileges anchor missing: {path}")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[adb-root] patched {path}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit("usage: patch_adbd_user_root.py <adb_daemon_dir>")
    d = Path(sys.argv[1])
    patch_restart(d / "restart_service.cpp")
    patch_main(d / "main.cpp")


if __name__ == "__main__":
    main()
