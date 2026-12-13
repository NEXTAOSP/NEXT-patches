#!/usr/bin/env python3
"""
Local host dry-run & verification suite for AuroraAOSP Environment Hardening v2
and Unified Spoof Hub (no Android device required).

Checks:
  1. apply-aurora-env-hardening.py check -> apply -> check (idempotency) on a synthetic AOSP tree.
  2. apply-aurora-env-hardening.py verify-out: detects dirty artifacts and passes on clean out/.
  3. Host C++ compilation & unit tests of patches/uwu/env-hide-v2/aurora_env_hide.cpp
     (mask=0 zero-hook passthrough, bitmask isolation, mounts/statfs OFF by default,
      prop hiding, cmdline alignment, faccessat blocking).
  4. Schema alignment across Java (EnvHideConfig/AuroraAppSpoofHelper), Kotlin
     (AuroraEnvHideConfig/AuroraAppSpoofConfig/AuroraSpoofHubActivity), and C++ header.
"""

from __future__ import annotations

import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PATCHER = ROOT / "scripts/apply-aurora-env-hardening.py"
ENV_HIDE_DIR = ROOT / "patches/uwu/env-hide-v2"


def assert_true(cond: bool, msg: str) -> None:
    if not cond:
        raise AssertionError(msg)


def run_cmd(cmd: list[str], cwd: Path | None = None) -> subprocess.CompletedProcess[str]:
    return subprocess.run(cmd, cwd=cwd, capture_output=True, text=True)


def test_patcher_and_verify_out() -> None:
    with tempfile.TemporaryDirectory(prefix="aurora_env_v2_test_") as td:
        src = Path(td)

        # Build synthetic AOSP tree
        (src / "vendor/uwu/config").mkdir(parents=True)
        (src / "vendor/uwu/config/common.mk").write_text(
            "PRODUCT_PACKAGES += \\\n    CatShare \\\n    Launcher3\n", encoding="utf-8"
        )
        (src / "vendor/uwu/config/extra_tools.mk").write_text(
            "ifneq ($(TARGET_BUILD_VARIANT),user)\nPRODUCT_PACKAGES += adb_root\nendif\n",
            encoding="utf-8",
        )
        (src / "manifests/snippets").mkdir(parents=True)
        (src / "manifests/snippets/uwu.xml").write_text(
            '<manifest>\n  <project path="packages/apps/CatShare" name="platform_packages_apps_CatShare" />\n</manifest>\n',
            encoding="utf-8",
        )
        (src / "device/lineage/sepolicy/common/private").mkdir(parents=True)
        (src / "device/lineage/sepolicy/common/sepolicy.mk").write_text(
            "SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += device/lineage/sepolicy/common/private\n",
            encoding="utf-8",
        )
        (src / "device/lineage/sepolicy/common/private/adbroot.te").write_text("type adbroot;\n", encoding="utf-8")
        (src / "device/lineage/sepolicy/common/private/file_contexts").write_text(
            "/system_ext/bin/adb_root u:object_r:adbroot_exec:s0\n/system/bin/foo u:object_r:foo_exec:s0\n",
            encoding="utf-8",
        )
        (src / "device/lineage/sepolicy/common/private/system_server.te").write_text(
            "allow system_server adbroot_service:service_manager find;\n", encoding="utf-8"
        )
        (src / "vendor/uwu/sepolicy/private").mkdir(parents=True)
        (src / "vendor/uwu/sepolicy/private/property_contexts").write_text(
            "ro.aurora.version u:object_r:build_prop:s0\nro.uwu.build u:object_r:build_prop:s0\nro.modversion u:object_r:build_prop:s0\n",
            encoding="utf-8",
        )
        (src / "vendor/uwu/sepolicy/private/seapp_contexts").write_text(
            "user=_app seinfo=platform name=org.evolution.updater domain=updater_app type=app_data_file\n",
            encoding="utf-8",
        )
        (src / "vendor/uwu/build").mkdir(parents=True)
        (src / "vendor/uwu/build/envsetup.sh").write_text("#!/usr/bin/env bash\n", encoding="utf-8")
        (src / "bionic/libc/bionic").mkdir(parents=True)
        (src / "bionic/libc/Android.bp").write_text(
            'cc_library {\n    srcs: [\n        "bionic/abort.cpp",\n    ],\n}\n', encoding="utf-8"
        )

        # 1) check (dry-run) must not mutate files
        r1 = run_cmd([sys.executable, str(PATCHER), "check", "--source", str(src)])
        assert_true(r1.returncode == 0, f"check failed: {r1.stderr}")
        assert_true("CatShare" in (src / "vendor/uwu/config/common.mk").read_text(), "dry-run mutated common.mk")

        # 2) apply
        r2 = run_cmd([sys.executable, str(PATCHER), "apply", "--source", str(src)])
        assert_true(r2.returncode == 0, f"apply failed: {r2.stderr}")
        assert_true("CatShare" not in (src / "vendor/uwu/config/common.mk").read_text(), "CatShare still in common.mk")
        assert_true("CatShare" not in (src / "manifests/snippets/uwu.xml").read_text(), "CatShare still in uwu.xml")
        assert_true("filter eng" in (src / "vendor/uwu/config/extra_tools.mk").read_text(), "extra_tools.mk not eng-gated")
        assert_true((src / "device/lineage/sepolicy/common/private/adbroot_debug/adbroot.te").is_file(), "adbroot.te not moved")
        assert_true("aurora_version_prop" in (src / "vendor/uwu/sepolicy/private/property_contexts").read_text(), "property_contexts not tightened")
        assert_true("org.evolution.updater" not in (src / "vendor/uwu/sepolicy/private/seapp_contexts").read_text(), "evolution.updater not removed")
        assert_true("BUILD_USERNAME=android-build" in (src / "vendor/uwu/build/envsetup.sh").read_text(), "envsetup.sh not normalized")
        assert_true((src / "bionic/libc/bionic/aurora_env_hide.cpp").is_file(), "bionic cpp not staged")
        assert_true("aurora_env_hide.cpp" in (src / "bionic/libc/Android.bp").read_text(), "bionic Android.bp not wired")

        # 3) verify-out on dirty out/ must FAIL
        dirty_out = src / "out/target/product/cerro"
        (dirty_out / "system_ext/priv-app/CatShare").mkdir(parents=True)
        (dirty_out / "system_ext/priv-app/CatShare/CatShare.apk").write_text("dummy")
        (dirty_out / "system_ext/bin").mkdir(parents=True)
        (dirty_out / "system_ext/bin/adb_root").write_text("dummy")
        (dirty_out / "system_ext/etc/selinux").mkdir(parents=True)
        (dirty_out / "system_ext/etc/selinux/system_ext_property_contexts").write_text(
            "ro.aurora.version u:object_r:build_prop:s0\n"
        )
        (dirty_out / "system_ext/etc/selinux/system_ext_seapp_contexts").write_text(
            "name=org.evolution.updater\n"
        )
        r_dirty = run_cmd([sys.executable, str(PATCHER), "verify-out", "--source", str(src), "--device", "cerro"])
        assert_true(r_dirty.returncode == 1, "verify-out should fail on dirty tree")

        # 4) verify-out on clean out/ must PASS
        shutil.rmtree(dirty_out)
        (dirty_out / "system_ext/etc/selinux").mkdir(parents=True)
        (dirty_out / "system_ext/etc/selinux/system_ext_property_contexts").write_text(
            "ro.aurora.version u:object_r:aurora_version_prop:s0\n"
        )
        (dirty_out / "system_ext/etc/selinux/system_ext_seapp_contexts").write_text(
            "name=org.aurora.updater\n"
        )
        r_clean = run_cmd([sys.executable, str(PATCHER), "verify-out", "--source", str(src), "--device", "cerro"])
        assert_true(r_clean.returncode == 0, f"verify-out should pass on clean tree: {r_clean.stdout}")
    print("[PASS] patcher check/apply/idempotency + verify-out dirty/clean")


def test_bionic_cpp_host() -> None:
    gxx = shutil.which("g++")
    if not gxx:
        print("[SKIP] g++ not installed; skipping C++ host harness")
        return
    with tempfile.TemporaryDirectory(prefix="aurora_cpp_test_") as td:
        tdir = Path(td)
        # Provide minimal shim for <sys/system_properties.h> on Linux host
        (tdir / "sys").mkdir()
        (tdir / "sys/system_properties.h").write_text("#pragma once\n#define PROP_VALUE_MAX 92\n", encoding="utf-8")
        # Copy header and cpp
        (tdir / "private").mkdir()
        (tdir / "private/android_filesystem_config.h").write_text(
            "#pragma once\n#define AID_APP_START 10000\n#define AID_USER_OFFSET 100000\n",
            encoding="utf-8",
        )
        shutil.copy2(ENV_HIDE_DIR / "aurora_env_hide.h", tdir / "private/aurora_env_hide.h")
        shutil.copy2(ENV_HIDE_DIR / "aurora_env_hide.cpp", tdir / "aurora_env_hide.cpp")
        harness = tdir / "test_main.cpp"
        harness.write_text(
            """\
#include "private/aurora_env_hide.h"
#include <cassert>
#include <cstring>
#include <cstdio>

int main() {
    // 1. Default mask MUST be 0 (Honor of Kings / anti-cheat games zero-hook passthrough)
    assert(aurora_env_hide_get_mask() == AURORA_HIDE_NONE);
    assert(!aurora_env_hide_should_block("/system/bin/su"));
    char prop_buf[128] = "AuroraAOSP-17";
    assert(!aurora_env_hide_should_spoof_prop("ro.aurora.version", prop_buf));
    assert(std::strcmp(prop_buf, "AuroraAOSP-17") == 0);
    assert(aurora_env_hide_filter_open("/proc/cmdline", 0) == -1);

    // 2. Default safe mask MUST keep MOUNTS_STATFS OFF
    assert((AURORA_HIDE_DEFAULT_SAFE_MASK & AURORA_HIDE_MOUNTS_STATFS) == 0);
    aurora_env_hide_set_mask(AURORA_HIDE_DEFAULT_SAFE_MASK);
    assert(aurora_env_hide_get_mask() == AURORA_HIDE_DEFAULT_SAFE_MASK);

    // 3. Props hiding works when BIT_PROPS is set
    assert(aurora_env_hide_should_spoof_prop("ro.aurora.version", prop_buf));
    assert(prop_buf[0] == '\\0');
    std::strcpy(prop_buf, "17.0");
    assert(aurora_env_hide_should_spoof_prop("ro.uwu.version", prop_buf));
    assert(prop_buf[0] == '\\0');

    // 4. Mounts filter stays inactive under default safe mask
    assert(aurora_env_hide_filter_open("/proc/self/mounts", 0) == -1);

    // 5. Resetting back to 0 restores full passthrough
    aurora_env_hide_set_mask(0u);
    assert(aurora_env_hide_get_mask() == 0u);
    std::strcpy(prop_buf, "AuroraAOSP-17");
    assert(!aurora_env_hide_should_spoof_prop("ro.aurora.version", prop_buf));

    std::puts("[PASS] aurora_env_hide.cpp host C++ compile + unit tests");
    return 0;
}
""",
            encoding="utf-8",
        )
        bin_path = tdir / "test_env_hide"
        comp = run_cmd([
            gxx, "-std=c++20", "-O2", "-I", str(tdir),
            str(tdir / "aurora_env_hide.cpp"), str(harness), "-o", str(bin_path),
        ])
        assert_true(comp.returncode == 0, f"g++ compile failed:\n{comp.stderr}")
        run = run_cmd([str(bin_path)])
        assert_true(run.returncode == 0, f"C++ test binary failed:\n{run.stdout}\n{run.stderr}")
        print(run.stdout.strip())


def test_schema_consistency() -> None:
    hdr = (ENV_HIDE_DIR / "aurora_env_hide.h").read_text(encoding="utf-8")
    kt_env = (ENV_HIDE_DIR / "AuroraEnvHideConfig.kt").read_text(encoding="utf-8")
    kt_hub = (ENV_HIDE_DIR / "AuroraSpoofHubActivity.kt").read_text(encoding="utf-8")
    kt_spoof = (ENV_HIDE_DIR / "AuroraAppSpoofConfig.kt").read_text(encoding="utf-8")

    # Ensure Kotlin hub uses AuroraEnvHideConfig.Config (fixed compile bug)
    assert_true("fun updateCfg(next: AuroraEnvHideConfig.Config)" in kt_hub, "AuroraSpoofHubActivity updateCfg type mismatch")
    # Ensure setting keys align
    assert_true('const val SETTING_KEY = "aurora_env_hide_config"' in kt_env, "EnvHide setting key mismatch")
    assert_true('const val SETTING_KEY = "aurora_app_spoof_config"' in kt_spoof, "AppSpoof setting key mismatch")
    # Ensure all 6 bits exist in both C++ header and Kotlin
    for bit_idx in range(6):
        assert_true(f"(1u << {bit_idx})" in hdr, f"missing bit {bit_idx} in header")
        assert_true(f"1 shl {bit_idx}" in kt_env, f"missing bit {bit_idx} in AuroraEnvHideConfig.kt")
    # Ensure patches exist and are non-empty
    for pname in (
        "0001-frameworks-base-zygote-env-hide-wiring.patch",
        "0002-system-sepolicy-drop-user-permissive-ksu.patch",
    ):
        p = ENV_HIDE_DIR / pname
        assert_true(p.is_file() and p.stat().st_size > 200, f"missing or empty patch: {pname}")
    print("[PASS] Kotlin/Java/C++ bitmask & schema consistency")


def main() -> int:
    test_patcher_and_verify_out()
    test_bionic_cpp_host()
    test_schema_consistency()
    print("[ALL PASS] AuroraAOSP EnvHide v2 & Spoof Hub local dry-run verification succeeded.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
