#!/usr/bin/env python3
"""Cerro camera bootstrap: init scripts + platform_app_36 rules in vendor platform_app.te."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "# AuroraOS: platform_app_36 camera (NubiaCamera API 36)"
PROP_MARKER = "# AuroraOS: cerro camera aux lenses"
PLATFORM_BLOCK = f"""
{MARKER}
binder_call(platform_app_36, hal_camera_default)
allow platform_app_36 hal_camera_transfer_service:service_manager find;
get_prop(platform_app_36, vendor_zte_prop)
"""


def patch_device_mk(mk: Path) -> None:
    mk_marker = "# AuroraOS: CERRO_CAMERA_BOOTSTRAP"
    text = mk.read_text(encoding="utf-8") if mk.exists() else ""
    if mk_marker in text:
        print(f"[cerro-camera-bootstrap] device.mk already patched: {mk}")
        return
    block = f"""
{mk_marker}
PRODUCT_COPY_FILES += \\
    $(DEVICE_PATH)/rootdir/bin/init.cerro.camera.sh:$(TARGET_COPY_OUT_VENDOR)/bin/init.cerro.camera.sh \\
    $(DEVICE_PATH)/rootdir/etc/init.cerro.camera.rc:$(TARGET_COPY_OUT_VENDOR)/etc/init/init.cerro.camera.rc
"""
    mk.parent.mkdir(parents=True, exist_ok=True)
    mk.write_text(text.rstrip() + block + "\n", encoding="utf-8")
    print(f"[cerro-camera-bootstrap] patched {mk}")


def patch_vendor_prop(prop: Path) -> None:
    text = prop.read_text(encoding="utf-8") if prop.exists() else ""
    if PROP_MARKER in text:
        print(f"[cerro-camera-bootstrap] vendor.prop already patched: {prop}")
        return
    block = f"""
{PROP_MARKER}
persist.vendor.camera.use_aux=1
"""
    if "ro.vendor.feature.nubia.exif.module" not in text:
        block = "ro.vendor.feature.nubia.exif.module=NUBIA_Z60_ULTRA\n" + block
    prop.parent.mkdir(parents=True, exist_ok=True)
    prop.write_text(text.rstrip() + block, encoding="utf-8")
    print(f"[cerro-camera-bootstrap] patched {prop}")


def sync_init_scripts(opt: Path, cerro: Path) -> None:
    src = opt / "configs" / "camera-init"
    dst_bin = cerro / "rootdir" / "bin"
    dst_etc = cerro / "rootdir" / "etc"
    dst_bin.mkdir(parents=True, exist_ok=True)
    dst_etc.mkdir(parents=True, exist_ok=True)
    for name in ("init.cerro.camera.sh", "init.cerro.camera.rc"):
        data = (src / name).read_bytes()
        out = dst_bin / name if name.endswith(".sh") else dst_etc / name
        out.write_bytes(data)
        if name.endswith(".sh"):
            out.chmod(0o755)
        print(f"[cerro-camera-bootstrap] -> {out}")


def patch_platform_app_te(common: Path) -> None:
    te = common / "sepolicy" / "vendor" / "platform_app.te"
    text = te.read_text(encoding="utf-8") if te.is_file() else ""
    if MARKER in text:
        print(f"[cerro-camera-bootstrap] platform_app.te already has platform_app_36 rules")
        return
    te.write_text(text.rstrip() + PLATFORM_BLOCK + "\n", encoding="utf-8")
    print(f"[cerro-camera-bootstrap] patched {te}")


def remove_stale_sepolicy(common: Path) -> None:
    for rel in (
        "sepolicy/private/platform_app_36.te",
        "sepolicy/vendor/platform_app_36.te",
    ):
        p = common / rel
        if p.is_file():
            p.unlink()
            print(f"[cerro-camera-bootstrap] removed stale {p}")


def main() -> None:
    if len(sys.argv) != 4:
        raise SystemExit(f"usage: {sys.argv[0]} <cerro-opt> <device/nubia/cerro> <device/nubia/sm8650-common>")
    opt, cerro, common = Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3])
    sync_init_scripts(opt, cerro)
    remove_stale_sepolicy(common)
    patch_platform_app_te(common)
    patch_device_mk(cerro / "device.mk")
    patch_vendor_prop(cerro / "vendor.prop")


if __name__ == "__main__":
    main()
