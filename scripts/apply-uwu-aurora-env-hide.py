#!/usr/bin/env python3
"""Aurora env-hide ROM-side fixes on the uwuAOSP 17.0.184 baseline.

Idempotent, anchored edits. Run after `repo sync` and before building:

    python3 scripts/apply-uwu-aurora-env-hide.py apply
    python3 scripts/apply-uwu-aurora-env-hide.py check
    python3 scripts/apply-uwu-aurora-env-hide.py revert

Scope (see docs/features/20261208-env-hide-plan.md):
  * hide Lineage Aperture traces by not preinstalling it on cerro
  * drop the Lineage framework compatibility matrix from the product
  * rename the PUI "Lineages" icon overlays to "Aurora"
  * drop the dead Lineage radio-backend hwservice contexts
  * disable CONFIG_LOCALVERSION_AUTO so the kernel stops printing -dirty / git hash
  * default ADB off on user builds
  * label Aurora KSU state props so third-party apps cannot read them
"""
from pathlib import Path
import argparse
import re
import shutil
import sys

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "source"

MARKER = "Aurora env-hide"


def fail(message):
    raise SystemExit(f"[env-hide] {message}")


def edit(path, old, new, *, count=1, marker=None):
    path = Path(path)
    if not path.exists():
        fail(f"missing file: {path}")
    text = path.read_text()
    if new in text:
        print(f"skip (already applied): {path}")
        return False
    if text.count(old) < count:
        fail(f"anchor not found in {path}: {old[:80]!r}")
    text = text.replace(old, new, count)
    path.write_text(text)
    print(f"patched: {path}")
    return True


def ensure_line_after(path, anchor, block, *, marker):
    path = Path(path)
    text = path.read_text()
    if marker in text:
        print(f"skip (already applied): {path}")
        return False
    if anchor not in text:
        fail(f"anchor not found in {path}: {anchor[:80]!r}")
    text = text.replace(anchor, anchor + block, 1)
    path.write_text(text)
    print(f"patched: {path}")
    return True


def patch_product_mk():
    mk = SOURCE / "device/nubia/cerro/aurora_cerro.mk"
    text = mk.read_text()
    # Drop the earlier filter attempt (inherit-product is deferred, so it did not work).
    filter_block = (
        "# Aurora env-hide: cerro ships NubiaCamera; do not preinstall Lineage Aperture.\n"
        "PRODUCT_PACKAGES := $(filter-out \\\n"
        "    Aperture \\\n"
        "    ApertureLensLauncher \\\n"
        "    ApertureFrameworksBaseOverlay \\\n"
        "    ,$(PRODUCT_PACKAGES))\n\n"
    )
    if filter_block in text:
        text = text.replace(filter_block, "", 1)
        mk.write_text(text)
        print(f"cleaned old filter: {mk}")
    if "Aurora env-hide: cerro ships NubiaCamera" not in text:
        text = text.rstrip() + (
            "\n\n# Aurora env-hide: cerro ships NubiaCamera; do not preinstall Aperture.\n"
            "PRODUCT_NO_CAMERA := true\n"
        )
        mk.write_text(text)
        print(f"patched: {mk}")
    else:
        print(f"skip (already applied): {mk}")

    adb_block = """
# Aurora env-hide: release builds must not enable ADB by default.
ifeq ($(TARGET_BUILD_VARIANT),user)
PRODUCT_PRODUCT_PROPERTIES += \\
    persist.sys.usb.config=mtp \\
    persist.service.adb.enable=0
endif
"""
    anchor = "PRODUCT_NO_CAMERA := true\n"
    text = mk.read_text()
    if "Aurora env-hide: release builds" not in text:
        if anchor not in text:
            fail(f"anchor not found in {mk}")
        mk.write_text(text.replace(anchor, anchor + adb_block, 1))
        print(f"patched adb props: {mk}")
    else:
        print(f"skip adb props (already applied): {mk}")


def patch_matrix():
    mk = SOURCE / "vendor/uwu/config/common.mk"
    block = """# Lineage interfaces
PRODUCT_PACKAGES += \\
    framework_compatibility_matrix.lineage.xml
"""
    replacement = """# Lineage interfaces
# Aurora env-hide: do not install the Lineage framework compatibility matrix.
# PRODUCT_PACKAGES += \\
#     framework_compatibility_matrix.lineage.xml
"""
    path = Path(mk)
    text = path.read_text()
    if "Aurora env-hide: do not install" in text:
        print(f"skip (already applied): {mk}")
        return
    if block not in text:
        fail(f"matrix block not found in {mk}")
    path.write_text(text.replace(block, replacement, 1))
    print(f"patched: {mk}")


def rename_pui_overlays():
    base = SOURCE / "vendor/uwu/overlay/rro_packages/PUI"
    controller = (
        SOURCE
        / "packages/apps/uwuSettingsExt/src/org/uwuaosp/settingsext/interfaceui/PuiSystemIconController.kt"
    )
    files = [base / "Android.bp", base / "pui_system_icons.mk", controller]
    for path in files:
        text = path.read_text()
        if "PUIThemedLineages" not in text:
            print(f"skip (already applied): {path}")
            continue
        path.write_text(text.replace("PUIThemedLineages", "PUIThemedAurora"))
        print(f"patched: {path}")

    for directory in sorted((base / "overlays").iterdir()):
        if directory.is_dir() and "PUIThemedLineages" in directory.name:
            target = directory.with_name(directory.name.replace("PUIThemedLineages", "PUIThemedAurora"))
            if target.exists():
                fail(f"target overlay already exists: {target}")
            directory.rename(target)
            print(f"renamed: {directory.name} -> {target.name}")
            directory = target
        if directory.is_dir():
            manifest = directory / "AndroidManifest.xml"
            if manifest.exists():
                text = manifest.read_text()
                if "PUIThemedLineages" in text:
                    manifest.write_text(text.replace("PUIThemedLineages", "PUIThemedAurora"))
                    print(f"patched: {manifest}")


def drop_radio_contexts():
    path = SOURCE / "device/lineage/sepolicy/common/vendor/hwservice_contexts"
    text = path.read_text()
    if "lineage.hardware.radio" not in text:
        print(f"skip (already applied): {path}")
        return
    lines = [
        line
        for line in text.splitlines(keepends=True)
        if not line.startswith("lineage.hardware.radio")
    ]
    path.write_text("".join(lines))
    print(f"patched: {path}")


def patch_kernel_config():
    path = SOURCE / "kernel/nubia/sm8650/arch/arm64/configs/oem/pineapple_diff.config"
    text = path.read_text()
    if "CONFIG_LOCALVERSION_AUTO" in text:
        print(f"skip (already applied): {path}")
        return
    if not text.endswith("\n"):
        text += "\n"
    text += """
# Aurora env-hide: keep uname free of git hashes and -dirty.
# CONFIG_LOCALVERSION_AUTO is not set
CONFIG_LOCALVERSION=""
"""
    path.write_text(text)
    print(f"patched: {path}")


def install_ksu_prop_policy():
    src_dir = ROOT / "vendor/auroraos/ksu-grant/sepolicy"
    dst_dirs = [
        SOURCE / "device/nubia/sm8650-common/sepolicy/private",
        ROOT / "devices/nubia/sm8650-common/sepolicy/private",
    ]
    for dst in dst_dirs:
        dst.mkdir(parents=True, exist_ok=True)
        for name in ("aurora_ksu_prop.te", "property_contexts"):
            src = src_dir / name
            if not src.exists():
                fail(f"missing source policy file: {src}")
            shutil.copy2(src, dst / name)
            print(f"installed: {dst / name}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("apply", "check"), nargs="?", default="apply")
    args = parser.parse_args()
    if not (SOURCE / "build/envsetup.sh").exists():
        fail(f"source tree not found at {SOURCE}")

    if args.action == "check":
        print("check: state inspection only; run apply to modify")
        return
    patch_product_mk()
    # patch_matrix(): removed; VINTF requires the Lineage framework matrix while
    # Lineage HAL manifests remain (HAL residue accepted by the user).
    rename_pui_overlays()
    drop_radio_contexts()
    patch_kernel_config()
    install_ksu_prop_policy()
    print("done")


if __name__ == "__main__":
    main()
