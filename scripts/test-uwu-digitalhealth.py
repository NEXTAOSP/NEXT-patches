#!/usr/bin/env python3
"""Host checks for Digital Health. Does not touch the compile tree."""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
APP = ROOT / "vendor/auroraos/digitalhealth"
PACKAGE_RE = re.compile(r"^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$")


def fail(message: str) -> None:
    raise SystemExit(message)


def test_package_names() -> None:
    assert PACKAGE_RE.match("com.example.social")
    assert PACKAGE_RE.match("org.auroraaosp.digitalhealth")
    assert not PACKAGE_RE.match("android")
    assert not PACKAGE_RE.match("")
    assert not PACKAGE_RE.match("com.example.")
    assert not PACKAGE_RE.match("../evil")
    java = (APP / "src/org/auroraaosp/digitalhealth/WatchlistStore.java").read_text()
    if "A-Za-z][A-Za-z0-9_]*" not in java:
        fail("WatchlistStore package pattern drifted from the host test")


def test_layout_and_sources() -> None:
    required = [
        APP / "Android.bp",
        APP / "AndroidManifest.xml",
        APP / "src/org/auroraaosp/digitalhealth/IntentWatchService.java",
        APP / "src/org/auroraaosp/digitalhealth/OverlayController.java",
        APP / "src/org/auroraaosp/digitalhealth/SettingsActivity.java",
        APP / "res/layout/overlay_prompt.xml",
        APP / "res/layout/overlay_chip.xml",
        APP / "res/xml/accessibility_service_config.xml",
    ]
    missing = [str(path) for path in required if not path.is_file()]
    if missing:
        fail("Missing Digital Health files:\n" + "\n".join(missing))
    overlay = (APP / "src/org/auroraaosp/digitalhealth/OverlayController.java").read_text()
    if "TYPE_ACCESSIBILITY_OVERLAY" not in overlay:
        fail("OverlayController must use an accessibility overlay")
    if "ACTION_MOVE" not in overlay:
        fail("OverlayController must handle drag")
    service = (APP / "src/org/auroraaosp/digitalhealth/IntentWatchService.java").read_text()
    if "GLOBAL_ACTION_HOME" not in service:
        fail("Cancel must leave the watched app")
    bp = (APP / "Android.bp").read_text()
    if "AuroraDigitalHealth" not in bp:
        fail("Android.bp must define AuroraDigitalHealth")


def test_not_in_product() -> None:
    mk = (ROOT / "vendor/auroraos/product/auroraos.mk").read_text()
    if "AuroraDigitalHealth" in mk or "aurora-digitalhealth" in mk:
        fail("Digital Health was added to auroraos.mk; that would affect the product build")
    staged = ROOT / "source/vendor/aurora-digitalhealth"
    if staged.exists():
        fail(f"{staged} exists; Digital Health was copied into the compile tree")


def main() -> None:
    test_package_names()
    test_layout_and_sources()
    test_not_in_product()
    print("digitalhealth host checks passed")


if __name__ == "__main__":
    sys.exit(main())
