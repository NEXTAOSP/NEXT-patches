#!/usr/bin/env python3
"""Do not block recovery UI forever waiting for USB adb/fastboot.

Unlocked user recovery sets sys.usb.config=adb then WaitForProperty(sys.usb.state)
with an infinite timeout. sys.usb.state becomes adb only after adbd sets
sys.usb.ffs.ready. A failing adbd.recovery froze the menu (black screen).

Plasma adbd patches are compiled out of adbd.recovery (__ANDROID_RECOVERY__).
Keep a 10s timeout so a broken gadget cannot hang the UI, and do not Print
ERROR to the recovery screen (UiLogger maps LOG(ERROR) onto the menu).

MARKER: AuroraOS: recovery usb wait timeout
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: recovery usb wait timeout"

OLD_WAIT = """static bool SetUsbConfig(const std::string& state) {
  android::base::SetProperty("sys.usb.config", state);
  return android::base::WaitForProperty("sys.usb.state", state);
}"""

NEW_WAIT = """static bool SetUsbConfig(const std::string& state) {
  // """ + MARKER + """
  android::base::SetProperty("sys.usb.config", state);
  return android::base::WaitForProperty("sys.usb.state", state, std::chrono::seconds(10));
}"""

OLD_LOG = """      if (!SetUsbConfig(usb_config)) {
        LOG(ERROR) << "Failed to set USB config to " << usb_config;
      }"""

NEW_LOG = """      if (!SetUsbConfig(usb_config)) {
        LOG(WARNING) << "USB config " << usb_config << " not ready";
      }"""


def patch_file(path: Path) -> None:
    if not path.is_file():
        print(f"[recovery-usb] skip missing {path}")
        return
    text = path.read_text(encoding="utf-8")
    changed = False
    if OLD_WAIT in text:
        if "#include <chrono>" not in text:
            text = text.replace("#include <atomic>\n", "#include <atomic>\n#include <chrono>\n", 1)
        text = text.replace(OLD_WAIT, NEW_WAIT, 1)
        changed = True
    elif MARKER not in text:
        raise SystemExit(f"[recovery-usb] SetUsbConfig anchor missing: {path}")
    if OLD_LOG in text:
        text = text.replace(OLD_LOG, NEW_LOG, 1)
        changed = True
    if not changed:
        print(f"[recovery-usb] already patched {path.name}")
        return
    path.write_text(text, encoding="utf-8")
    print(f"[recovery-usb] patched {path}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit("usage: patch_recovery_usb_wait.py <SOURCE_DIR>")
    root = Path(sys.argv[1])
    rec = root / "bootable/recovery"
    patch_file(rec / "recovery_main.cpp")
    patch_file(rec / "install/adb_install.cpp")


if __name__ == "__main__":
    main()
