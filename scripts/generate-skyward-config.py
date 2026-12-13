#!/usr/bin/env python3
"""Generate Skyward defaults from the Android-built recovery properties."""
import argparse
import json
import shutil
import tomllib
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("root", type=Path, help="staged recovery ramdisk root")
    parser.add_argument("device", help="Android TARGET_DEVICE")
    parser.add_argument("--product-out", type=Path, required=True)
    parser.add_argument("--module-list", action="append", type=Path, default=[])
    parser.add_argument("--module-root", action="append", type=Path, default=[])
    parser.add_argument("--supplicant", default="")
    parser.add_argument("--wifi-state-path", default="")
    parser.add_argument("--wifi-state-on", default="")
    parser.add_argument("--wifi-module", default="")
    parser.add_argument("--wifi-init", action="append", type=Path, default=[])
    parser.add_argument("--radio-helper", action="append", default=[])
    parser.add_argument("--platform-file", action="append", type=Path, default=[])
    parser.add_argument("--ueventd-file", action="append", type=Path, default=[])
    args = parser.parse_args()
    for source in args.platform_file:
        relative = source.relative_to(args.product_out)
        if relative.parent.name == "bootstrap":
            relative = relative.parent.parent / relative.name
        target = args.root / relative
        if not target.exists():
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(source, target)

    module_lists = set(args.module_list)
    for partition in args.module_root:
        for base in (partition / "lib/modules", partition / "flatten/lib/modules"):
            module_lists.update(base.glob("**/modules.load"))
    for source in sorted(module_lists):
        relative = source.relative_to(args.product_out)
        target = args.root / "skyward/modules" / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source, target)

    if args.ueventd_file:
        stage_ueventd(args.root, args.product_out, args.ueventd_file)

    config = args.root / "skyward/device.toml"
    if config.is_file():
        defaults = config.read_text()
    else:
        defaults = device_config(args.root, args.device)
    if args.supplicant and "wlan" not in tomllib.loads(defaults):
        supplicant = "/" + args.supplicant
        module = Path(args.wifi_module.replace('"', "")).name.removesuffix(".ko")
        driver_state = ""
        if args.wifi_state_path and args.wifi_state_on:
            path = json.dumps(args.wifi_state_path.strip('"'))
            value = json.dumps(args.wifi_state_on.strip('"'))
            driver_state = f"driver_state = {{ path = {path}, value = {value} }}\n"
        calibration = wlan_calibration(args.wifi_init)
        defaults += (
            "\n[wlan]\n"
            f"modules = {json.dumps([module] if module else [])}\n"
            'interface = "wlan0"\n'
            f"supplicant = {json.dumps(supplicant)}\n"
            + WLAN_LIBRARIES
            + 'service = "android.hardware.wifi.supplicant.ISupplicant/default"\n'
            + 'probe = "http://connectivitycheck.gstatic.com/generate_204"\n'
            + driver_state
            + calibration
        )
    if "mobile" not in tomllib.loads(defaults):
        defaults += mobile_config(args.root, args.radio_helper)
    config.write_text(defaults)
    prepare_recovery_properties(args.root)
    normalize_vintf_manifests(args.root)


def normalize_vintf_manifests(root: Path):
    """Rewrite type="device" to type="framework" in recovery VINTF manifests so
    servicemanager recognizes built-in recovery HALs (such as IBootControl) from
    boot even when super partitions cannot be mounted."""
    vintf_dir = root / "system/etc/vintf/manifest"
    targets = [root / "system/etc/vintf/manifest.xml"]
    if vintf_dir.is_dir():
        targets.extend(sorted(vintf_dir.glob("*.xml")))
    for path in targets:
        if not path.is_file() or path.is_symlink():
            continue
        text = path.read_text()
        updated = text.replace('type="device"', 'type="framework"').replace("type='device'", "type='framework'")
        if updated != text:
            path.write_text(updated)


# Properties Skyward adopts at runtime from the installed system's build.prop
# so KeyMint/TEE sees the installed OS version and patch levels across ROMs.
ADOPTED_VERSION_PROPS = frozenset({
    "ro.build.version.release",
    "ro.build.version.security_patch",
    "ro.vendor.build.security_patch",
})
RECOVERY_PROP_FILES = (
    "prop.default",
    "default.prop",
    "system/build.prop",
    "vendor/build.prop",
    "odm/build.prop",
    "system_ext/etc/build.prop",
    "product/etc/build.prop",
)


def prepare_recovery_properties(root: Path):
    """Strip build-time OS/patch props so runtime adoption works on other ROMs,
    and enable update_engine_sideload downgrade override when the user confirms."""
    for rel in RECOVERY_PROP_FILES:
        path = root / rel
        if not path.is_file() or path.is_symlink():
            continue
        lines = path.read_text().splitlines()
        kept = []
        for line in lines:
            key, sep, _ = line.partition("=")
            if sep and key.strip() in ADOPTED_VERSION_PROPS:
                continue
            if rel == "prop.default" and sep and key.strip() == "ro.ota.allow_downgrade":
                continue
            kept.append(line)
        if rel == "prop.default":
            kept.append("ro.ota.allow_downgrade=true")
        path.write_text("\n".join(kept) + "\n")


# Kernel module names (or substrings) that belong to a cellular datapath.
# Taken from AOSP product modules.load, not from a per-codename list.
RADIO_MODULE_MARKERS = (
    "rmnet",
    "ipam",
    "ipa_usb",
    "ipa_offload",
    "gsim",
    "qrtr",
    "mhi_net",
    "mhi_wwan",
    "qmi_wwan",
    "cdc_mbim",
    "cdc_ncm",
    "wwan",
    "ccmni",
    "ccci",
    "ccinet",
    "mbim",
    "xmm",
    "mtk_ccci",
    "qti_glink",
)
RADIO_MODULE_NAMES = ("mhi", "ipa", "gsi")
# Vendor/ODM helpers the running system already ships. Started only if the
# product installed them; a phone without one is not a compile error.
RADIO_HELPER_NAMES = (
    "rmt_storage",
    "tftp_server",
    "pd-mapper",
    "qrtr-ns",
    "netmgrd",
    "ipacm",
    "qti",
    "port-bridge",
    "qcrild",
    "rild",
    "ccci_mdinit",
    "ccci_fsd",
)
WLAN_LIBRARIES = (
    'libraries = ["/system/lib64", "/system/lib", "/vendor/lib64", "/vendor/lib", '
    '"/odm/lib64", "/odm/lib", "/mnt/system/system/lib64", "/mnt/system/system/lib"]\n'
)


def radio_module(name):
    stem = Path(name).name.removesuffix(".ko").lower()
    if stem in RADIO_MODULE_NAMES:
        return True
    return any(marker in stem for marker in RADIO_MODULE_MARKERS)


def load_radio_modules(root):
    modules = []
    seen = set()
    lists = root / "skyward/modules"
    if not lists.is_dir():
        return modules
    for path in sorted(lists.rglob("modules.load")):
        for line in path.read_text().splitlines():
            name = line.split("#", 1)[0].strip()
            if not name or not radio_module(name) or name in seen:
                continue
            seen.add(name)
            modules.append(name)
    return modules


def ordered_helpers(paths):
    rank = {name: i for i, name in enumerate(RADIO_HELPER_NAMES)}
    helpers = []
    seen = set()
    for raw in paths:
        path = raw.strip()
        if not path:
            continue
        name = Path(path).name
        if name not in rank or path in seen:
            continue
        seen.add(path)
        helpers.append(path if path.startswith("/") else "/" + path)
    helpers.sort(key=lambda path: rank[Path(path).name])
    return helpers


def mobile_config(root, helper_paths):
    modules = load_radio_modules(root)
    helpers = ordered_helpers(helper_paths)
    if not modules and not helpers:
        return ""
    return (
        "\n[mobile]\n"
        f"modules = {json.dumps(modules)}\n"
        f"helpers = {json.dumps(helpers)}\n"
        + WLAN_LIBRARIES
        + 'prefixes = ["rmnet_data", "rmnet_ipa", "rmnet", "ccmni", "wwan", "mbim"]\n'
        'probe = "http://connectivitycheck.gstatic.com/generate_204"\n'
    )


def wlan_calibration(files):
    """Import only the WLAN filesystem-ready write from Android's post-fs-data."""
    writes = {}
    for file in files:
        post_fs_data = False
        for line in file.read_text().splitlines():
            words = line.split("#", 1)[0].split()
            if not words:
                continue
            if not line[0].isspace():
                post_fs_data = words == ["on", "post-fs-data"]
            elif post_fs_data and len(words) == 3 and words[:2] == ["write", "/sys/kernel/cnss/fs_ready"]:
                value = words[2].strip('"')
                if value.isascii() and value.isdecimal():
                    writes[words[1]] = value
    if not writes:
        return ""
    entries = ", ".join(
        f"{{ path = {json.dumps(path)}, value = {json.dumps(value)} }}"
        for path, value in writes.items()
    )
    return f"calibration = [{entries}]\n"


def stage_ueventd(root, product_out, sources):
    prefix = Path("/system/etc/skyward-ueventd")
    paths = {
        "/" + source.relative_to(product_out).as_posix(): prefix / source.relative_to(product_out)
        for source in sources
    }

    def rewrite_imports(text):
        result = []
        for line in text.splitlines(keepends=True):
            words = line.split()
            if len(words) >= 2 and words[0] == "import" and words[1] in paths:
                line = line.replace(words[1], str(paths[words[1]]), 1)
            result.append(line)
        return "".join(result)

    for source in sources:
        key = "/" + source.relative_to(product_out).as_posix()
        dest = root / paths[key].relative_to("/")
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_text(rewrite_imports(source.read_text()))

    base = root / "system/etc/ueventd.rc"
    text = rewrite_imports(base.read_text())
    for source, dest in paths.items():
        if not source.endswith("/etc/ueventd.rc"):
            continue
        if not any(line.split()[:2] == ["import", str(dest)] for line in text.splitlines()):
            text += f"\nimport {dest}\n"
    base.write_text(text)


def device_config(root, device):
    props = {}
    for line in (root / "prop.default").read_text().splitlines():
        key, sep, value = line.partition("=")
        if sep and not key.startswith("#"):
            props[key] = value.strip()

    def product_prop(name):
        for prefix in ("ro.product.", "ro.product.product.", "ro.product.system.",
                       "ro.product.vendor.", "ro.product.odm.", "ro.product.system_ext."):
            if value := props.get(prefix + name):
                return value
        return device

    density = props.get("ro.sf.lcd_density", "")
    density = int(density) if density.isascii() and density.isdecimal() else 0
    return "\n".join([
        "[device]",
        f"codename = {json.dumps(device, ensure_ascii=False)}",
        f"brand = {json.dumps(product_prop('brand'), ensure_ascii=False)}",
        f"model = {json.dumps(product_prop('model'), ensure_ascii=False)}",
        f"ab = {str(props.get('ro.build.ab_update') == 'true').lower()}",
        'os_version_prop = "ro.build.display.id"',
        "",
        "[display]",
        f"density = {density}",
        "",
    ])


if __name__ == "__main__":
    main()
