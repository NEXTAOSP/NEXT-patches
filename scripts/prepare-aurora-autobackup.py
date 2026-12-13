#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Stage the standalone Aurora Backup app into the ROM build tree.

The app is built by Soong from vendor/aurora-autobackup/app. The host receiver
is not part of the ROM; build it with scripts/build-aurora-autobackup-host.sh.
"""

import argparse
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
VENDOR = ROOT / "vendor/auroraos/autobackup"
STAGE = ROOT / "source/vendor/aurora-autobackup"
COMMON_MK = ROOT / "source/vendor/uwu/config/common.mk"
INCLUDE = "$(call inherit-product-if-exists, vendor/aurora-autobackup/product.mk)"
MARKER = "# Aurora Backup (standalone ZeroTier directory backup)"


def stage() -> None:
    if STAGE.exists():
        shutil.rmtree(STAGE)
    STAGE.mkdir(parents=True)
    shutil.copytree(VENDOR / "app", STAGE / "app")
    shutil.copyfile(VENDOR / "product.mk", STAGE / "product.mk")
    print(f"staged {VENDOR / 'app'} -> {STAGE / 'app'}")


def wire_product() -> None:
    if not COMMON_MK.exists():
        raise SystemExit(f"missing product file: {COMMON_MK}")
    text = COMMON_MK.read_text()
    if INCLUDE in text:
        print(f"product include already present in {COMMON_MK}")
        return
    if not text.endswith("\n"):
        text += "\n"
    text += f"\n{MARKER}\n{INCLUDE}\n"
    COMMON_MK.write_text(text)
    print(f"added the AuroraBackup product include to {COMMON_MK}")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--no-wire", action="store_true", help="stage only, do not touch common.mk")
    args = parser.parse_args()
    stage()
    if not args.no_wire:
        wire_product()
    print("done; build with: source build/envsetup.sh && lunch aurora_cerro-cp2a-userdebug && m AuroraBackup")
    return 0


if __name__ == "__main__":
    sys.exit(main())
