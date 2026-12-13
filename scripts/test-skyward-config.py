#!/usr/bin/env python3
"""Exercise Android product staging without a device-specific Skyward config."""
import subprocess
import sys
import tempfile
import tomllib
import unittest
from pathlib import Path


GENERATOR = Path(__file__).with_name("generate-skyward-config.py")


class SkywardStagingTest(unittest.TestCase):
    def setUp(self):
        work = tempfile.TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.root = Path(work.name) / "recovery"
        self.out = Path(work.name) / "out"
        (self.root / "skyward").mkdir(parents=True)
        (self.root / "prop.default").write_text(
            "ro.product.vendor.model=Generic Device\n"
            "ro.build.ab_update=true\n"
            "ro.sf.lcd_density=320\n"
        )
        self.config = self.root / "skyward/device.toml"

    def stage(self, *args):
        subprocess.run(
            [sys.executable, GENERATOR, self.root, "generic_probe", "--product-out", self.out, *args],
            check=True,
        )
        return tomllib.loads(self.config.read_text())

    def product_file(self, name, content):
        path = self.out / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(content)
        return path

    def test_imports_build_artifacts_and_board_wifi_config(self):
        modules = self.product_file("vendor_dlkm/lib/modules/kernel/modules.load", b"net_adapter\naudio_codec\n")
        library = self.product_file("system/lib64/bootstrap/libdl_android.so", b"product library")
        args = (
            "--module-list", modules,
            "--platform-file", library,
            "--supplicant", "vendor/bin/hw/wpa_supplicant",
            "--wifi-state-path", "/sys/example/state",
            "--wifi-state-on", '"ON"',
            "--wifi-module", '"/vendor/lib/modules/net_adapter.ko"',
        )
        config = self.stage(*args)
        self.assertEqual(config["device"]["codename"], "generic_probe")
        self.assertEqual(config["device"]["model"], "Generic Device")
        self.assertEqual(config["display"]["density"], 320)
        self.assertEqual(config["wlan"]["supplicant"], "/vendor/bin/hw/wpa_supplicant")
        self.assertEqual(config["wlan"]["modules"], ["net_adapter"])
        self.assertEqual(config["wlan"]["driver_state"], {"path": "/sys/example/state", "value": "ON"})
        staged_list = self.root / "skyward/modules" / modules.relative_to(self.out)
        self.assertEqual(staged_list.read_bytes(), modules.read_bytes())
        self.assertEqual((self.root / "system/lib64/libdl_android.so").read_bytes(), library.read_bytes())
        self.assertEqual(config, self.stage(*args))

    def test_imports_only_the_post_fs_data_wlan_calibration(self):
        init = self.product_file(
            "vendor/etc/init/hw/init.target.rc",
            b"on post-fs-data\n"
            b"    write /sys/kernel/cnss/fs_ready 1 # firmware starts here\n"
            b"on charger\n"
            b"    write /sys/kernel/cnss/fs_ready 0\n",
        )
        config = self.stage("--supplicant", "vendor/bin/hw/wpa_supplicant", "--wifi-init", init)
        self.assertEqual(config["wlan"]["calibration"], [{"path": "/sys/kernel/cnss/fs_ready", "value": "1"}])
        self.assertEqual(config, self.stage("--supplicant", "vendor/bin/hw/wpa_supplicant", "--wifi-init", init))

    def test_imports_load_lists_installed_by_kernel_task(self):
        module_list = self.product_file("system_dlkm/lib/modules/kernel/modules.load", b"built_driver\n")
        self.stage("--module-root", self.out / "system_dlkm")
        staged_list = self.root / "skyward/modules" / module_list.relative_to(self.out)
        self.assertEqual(staged_list.read_bytes(), module_list.read_bytes())

    def test_does_not_advertise_undeclared_supplicant(self):
        self.assertNotIn("wlan", self.stage())

    def test_does_not_advertise_mobile_without_radio_artifacts(self):
        self.assertNotIn("mobile", self.stage())

    def test_imports_radio_modules_and_helpers_without_a_device_toml(self):
        modules = self.product_file(
            "vendor_dlkm/lib/modules/kernel/modules.load",
            b"audio_codec\nrmnet_core\nqrtr\nmhi\nwlan\n",
        )
        config = self.stage(
            "--module-list", modules,
            "--radio-helper", "vendor/bin/rmt_storage",
            "--radio-helper", "vendor/bin/netmgrd",
            "--radio-helper", "vendor/bin/tinyplay",
        )
        self.assertEqual(config["mobile"]["modules"], ["rmnet_core", "qrtr", "mhi"])
        self.assertEqual(config["mobile"]["helpers"], ["/vendor/bin/rmt_storage", "/vendor/bin/netmgrd"])
        self.assertEqual(config["mobile"]["prefixes"][0], "rmnet_data")
        self.assertNotIn("wlan", config["mobile"]["modules"])
        self.assertEqual(config, self.stage(
            "--module-list", modules,
            "--radio-helper", "vendor/bin/rmt_storage",
            "--radio-helper", "vendor/bin/netmgrd",
            "--radio-helper", "vendor/bin/tinyplay",
        ))

    def test_keeps_a_hand_written_mobile_table(self):
        self.config.write_text(
            "[device]\ncodename = \"kept\"\n\n[mobile]\nmodules = [\"kept\"]\nhelpers = []\n"
        )
        config = self.stage("--radio-helper", "vendor/bin/rmt_storage")
        self.assertEqual(config["mobile"]["modules"], ["kept"])
        self.assertEqual(config["mobile"]["helpers"], [])

    def test_imports_vendor_ueventd_before_vendor_is_mounted(self):
        base = self.root / "system/etc/ueventd.rc"
        base.parent.mkdir(parents=True)
        base.write_text("import /vendor/etc/ueventd.rc\n")
        vendor = self.product_file("vendor/etc/ueventd.rc", b"import /vendor/etc/ueventd.test.rc\n")
        rules = self.product_file("vendor/etc/ueventd.test.rc", b"/dev/test 0660 root system\n")
        args = ("--ueventd-file", vendor, "--ueventd-file", rules)
        self.stage(*args)
        self.stage(*args)
        prefix = "/system/etc/skyward-ueventd/vendor/etc"
        self.assertEqual(base.read_text(), f"import {prefix}/ueventd.rc\n")
        self.assertEqual(
            (self.root / prefix[1:] / vendor.name).read_text(),
            f"import {prefix}/ueventd.test.rc\n",
        )
        self.assertEqual((self.root / prefix[1:] / rules.name).read_bytes(), rules.read_bytes())

    def test_preserves_native_recovery_libraries(self):
        library = self.product_file("system/lib64/libvndksupport.so", b"product library")
        native = self.root / library.relative_to(self.out)
        native.parent.mkdir(parents=True)
        native.write_bytes(b"native recovery library")
        self.stage("--platform-file", library)
        self.assertEqual(native.read_bytes(), b"native recovery library")

    def test_strips_adopted_version_props_and_enables_ota_downgrade(self):
        (self.root / "prop.default").write_text(
            "ro.product.vendor.model=Generic Device\n"
            "ro.build.ab_update=true\n"
            "ro.build.version.release=17\n"
            "ro.build.version.security_patch=2026-11-05\n"
            "ro.vendor.build.security_patch=2026-11-05\n"
            "ro.ota.allow_downgrade=false\n"
        )
        vendor_prop = self.root / "vendor/build.prop"
        vendor_prop.parent.mkdir(parents=True)
        vendor_prop.write_text(
            "ro.vendor.build.security_patch=2026-11-05\n"
            "ro.vendor.other=keep\n"
        )
        self.stage()
        self.stage()
        prop_default = (self.root / "prop.default").read_text().splitlines()
        self.assertNotIn("ro.build.version.release=17", prop_default)
        self.assertNotIn("ro.build.version.security_patch=2026-11-05", prop_default)
        self.assertNotIn("ro.vendor.build.security_patch=2026-11-05", prop_default)
        self.assertEqual(prop_default.count("ro.ota.allow_downgrade=true"), 1)
        self.assertEqual(vendor_prop.read_text(), "ro.vendor.other=keep\n")

    def test_rewrites_recovery_vintf_device_manifests_to_framework(self):
        manifest = self.root / "system/etc/vintf/manifest/boot-service.qti.xml"
        manifest.parent.mkdir(parents=True)
        manifest.write_text(
            '<manifest version="9.0" type="device">\n'
            '  <hal format="aidl"><name>android.hardware.boot</name></hal>\n'
            '</manifest>\n'
        )
        self.stage()
        self.stage()
        self.assertIn('type="framework"', manifest.read_text())
        self.assertNotIn('type="device"', manifest.read_text())


if __name__ == "__main__":
    unittest.main()
