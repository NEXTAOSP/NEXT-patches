#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Stage AuroraZTAccount into the ROM build tree and wire the product include."""

import argparse
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
VENDOR = ROOT / "vendor/auroraos/zt-account"
STAGE = ROOT / "source/vendor/aurora-zt-account"
COMMON_MK = ROOT / "source/vendor/uwu/config/common.mk"
INCLUDE = "$(call inherit-product-if-exists, vendor/aurora-zt-account/product.mk)"
MARKER = "# Aurora ZeroTier Account (system app)"
STAGED_SEAPP = (
    ROOT
    / "source/vendor/aurora-interconnect/zerotier/retention-hal"
    / "sepolicy/system_ext_private/seapp_contexts"
)
SEAPP_LINE = (
    "user=_app seinfo=platform name=org.auroraaosp.ztaccount isPrivApp=true "
    "domain=aurora_interconnect_app type=app_data_file levelFrom=user"
)


def stage() -> None:
    if STAGE.exists():
        import shutil

        shutil.rmtree(STAGE)
    STAGE.mkdir(parents=True)
    import shutil

    shutil.copytree(VENDOR / "app", STAGE / "app")
    shutil.copyfile(VENDOR / "product.mk", STAGE / "product.mk")
    print(f"staged {VENDOR / 'app'} -> {STAGE / 'app'}")


def wire_product() -> None:
    if not COMMON_MK.exists():
        raise SystemExit(f"missing product file: {COMMON_MK}")
    text = COMMON_MK.read_text()
    if INCLUDE not in text:
        if not text.endswith("\n"):
            text += "\n"
        text += f"\n{MARKER}\n{INCLUDE}\n"
        COMMON_MK.write_text(text)
        print(f"added the AuroraZTAccount product include to {COMMON_MK}")
    else:
        print(f"product include already present in {COMMON_MK}")


def wire_sepolicy() -> None:
    if not STAGED_SEAPP.exists():
        print(f"warning: {STAGED_SEAPP} is missing; run prepare-uwu-interconnect.sh", file=sys.stderr)
        return
    text = STAGED_SEAPP.read_text()
    if SEAPP_LINE in text:
        print(f"seapp mapping already present in {STAGED_SEAPP}")
        return
    if not text.endswith("\n"):
        text += "\n"
    text += SEAPP_LINE + "\n"
    STAGED_SEAPP.write_text(text)
    print(f"added the AuroraZTAccount seapp mapping to {STAGED_SEAPP}")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--no-wire", action="store_true", help="stage only")
    args = parser.parse_args()
    stage()
    if not args.no_wire:
        wire_product()
        wire_sepolicy()
    print("done; build with: source build/envsetup.sh && lunch aurora_cerro-cp2a-userdebug && m AuroraZTAccount")
    return 0


if __name__ == "__main__":
    sys.exit(main())
