#!/usr/bin/env python3
"""
AuroraAOSP Environment Hardening, CatShare Removal & EnvHide v2 Patcher.

Covers:
  1. Remove CatShare from vendor/uwu/config/common.mk and manifest snippets/uwu.xml.
  2. Strip adb_root and SELinux adbroot/adbdroot from user/userdebug builds
     (VoltageOS ab2d382c pattern: isolate into eng-only adbroot_debug/ & extra_tools.mk).
  3. Tighten ro.aurora.*, ro.uwu.*, ro.modversion in property_contexts from
     world-readable build_prop to restricted system_internal_prop(aurora_version_prop).
  4. Remove stale org.evolution.updater from vendor/uwu/sepolicy/private/seapp_contexts.
  5. Normalize BUILD_USERNAME=android-build and 12-char hex BUILD_HOSTNAME in
     vendor/uwu/build/envsetup.sh (VoltageOS bea49260 pattern).
  6. Apply frameworks/base Zygote EnvHide v2 wiring patch and system/sepolicy
     aurora_ksu_grant user-permissive removal patch when present.
  7. Stage bionic/libc/private/aurora_env_hide.h and bionic/libc/bionic/aurora_env_hide.cpp.
  8. Static audit of aurora_ksu_grant permissive domain and built out/ artifacts.

Usage:
  python3 scripts/apply-aurora-env-hardening.py check  [--source /data/AuroraAOSP/source]
  python3 scripts/apply-aurora-env-hardening.py apply  [--source /data/AuroraAOSP/source]
  python3 scripts/apply-aurora-env-hardening.py verify-out [--source /data/AuroraAOSP/source] [--device cerro]
"""

from __future__ import annotations

import argparse
import re
import shutil
import subprocess
import sys
from pathlib import Path

PATCHES_ROOT = Path(__file__).resolve().parent.parent / "patches/uwu/env-hide-v2"

AURORA_VERSION_PROP_TE = """\
# SPDX-License-Identifier: Apache-2.0
# Restrict ROM brand/version props away from untrusted_app (VoltageOS custom_version_prop pattern).
system_internal_prop(aurora_version_prop)

get_prop(system_server, aurora_version_prop)
get_prop(system_app, aurora_version_prop)
get_prop(platform_app, aurora_version_prop)
get_prop(platform_app_36, aurora_version_prop)
get_prop(updater_app, aurora_version_prop)
get_prop(shell, aurora_version_prop)
get_prop(init, aurora_version_prop)
get_prop(vendor_init, aurora_version_prop)
"""

ADBROOT_DEBUG_FILE_CONTEXTS = """\
# ADB root paths, included only in eng builds (VoltageOS ab2d382c pattern).
/(system_ext|system/system_ext)/bin/adb_root      u:object_r:adbroot_exec:s0
/data/adbroot(/.*)?                                u:object_r:adbroot_data_file:s0
"""

ADBROOT_DEBUG_SYSTEM_SERVER_TE = """\
allow system_server adbroot_service:service_manager find;
"""

ENVSETUP_HOST_BLOCK = """\
# AuroraAOSP: align build host identity with Google containerized build farm (12-char hex)
if [ -z "${BUILD_USERNAME:-}" ]; then
    export BUILD_USERNAME=android-build
fi
if [ -z "${BUILD_HOSTNAME:-}" ]; then
    export BUILD_HOSTNAME=$(openssl rand -hex 6 2>/dev/null || echo "a1b2c3d4e5f6")
fi
"""


def log(msg: str) -> None:
    print(f"[env-hardening] {msg}")


def remove_catshare(source: Path, dry_run: bool) -> list[str]:
    notes: list[str] = []
    common_mk = source / "vendor/uwu/config/common.mk"
    if not common_mk.is_file():
        notes.append(f"WARN: missing {common_mk}")
    else:
        text = common_mk.read_text(encoding="utf-8")
        new_text, count = re.subn(r"^[ \t]*CatShare[ \t]*\\?[ \t]*\n", "", text, flags=re.MULTILINE)
        if count > 0:
            notes.append(f"CatShare: removed {count} PRODUCT_PACKAGES entry from vendor/uwu/config/common.mk")
            if not dry_run:
                common_mk.write_text(new_text, encoding="utf-8")
        else:
            notes.append("CatShare: already absent from vendor/uwu/config/common.mk")

    for manifest_rel in (".repo/manifests/snippets/uwu.xml", "manifests/snippets/uwu.xml"):
        mf = source / manifest_rel
        if not mf.is_file():
            continue
        mtxt = mf.read_text(encoding="utf-8")
        mnew, mcount = re.subn(
            r'^[ \t]*<project[^>]*packages/apps/CatShare[^>]*/>\n?', "", mtxt, flags=re.MULTILINE
        )
        if mcount > 0:
            notes.append(f"CatShare: removed {mcount} manifest project entry from {manifest_rel}")
            if not dry_run:
                mf.write_text(mnew, encoding="utf-8")
        else:
            notes.append(f"CatShare: already absent from {manifest_rel}")
    return notes


def gate_adb_root_packages(source: Path, dry_run: bool) -> list[str]:
    notes: list[str] = []
    candidates = [
        source / "vendor/uwu/config/common.mk",
        source / "vendor/uwu/config/extra_tools.mk",
        source / "vendor/uwu/config/common_full.mk",
        source / "vendor/lineage/config/common.mk",
    ]
    for mk in candidates:
        if not mk.is_file():
            continue
        text = mk.read_text(encoding="utf-8")
        if "adb_root" not in text:
            continue
        if "ifneq ($(filter eng,$(TARGET_BUILD_VARIANT)),)" in text and "adb_root" in text:
            notes.append(f"adb_root pkg: already eng-gated in {mk.relative_to(source)}")
            continue
        # Handle `ifneq ($(TARGET_BUILD_VARIANT),user)` wrapping `adb_root`
        updated = re.sub(
            r"ifneq \(\$\(TARGET_BUILD_VARIANT\),user\)\s*\n([ \t]*PRODUCT_PACKAGES[ \t]*\+=[ \t]*adb_root[ \t]*\n)endif",
            r"ifneq ($(filter eng,$(TARGET_BUILD_VARIANT)),)\n\1endif",
            text,
        )
        if updated == text:
            updated = re.sub(
                r"^[ \t]*PRODUCT_PACKAGES[ \t]*\+=[ \t]*adb_root[ \t]*$",
                "ifneq ($(filter eng,$(TARGET_BUILD_VARIANT)),)\nPRODUCT_PACKAGES += adb_root\nendif",
                text,
                flags=re.MULTILINE,
            )
        if updated == text:
            updated = re.sub(r"^[ \t]*adb_root[ \t]*\\?[ \t]*\n", "", text, flags=re.MULTILINE)
            if updated != text:
                updated += (
                    "\n# AuroraAOSP: adb_root strictly limited to eng builds\n"
                    "ifneq ($(filter eng,$(TARGET_BUILD_VARIANT)),)\n"
                    "PRODUCT_PACKAGES += adb_root\n"
                    "endif\n"
                )
        if updated != text:
            notes.append(f"adb_root pkg: gated to eng-only in {mk.relative_to(source)}")
            if not dry_run:
                mk.write_text(updated, encoding="utf-8")
    return notes


def isolate_adbroot_sepolicy(source: Path, dry_run: bool) -> list[str]:
    notes: list[str] = []
    sepolicy_roots = [
        source / "device/lineage/sepolicy/common",
        source / "device/uwu/sepolicy/common",
    ]
    for root in sepolicy_roots:
        priv = root / "private"
        mk = root / "sepolicy.mk"
        if not priv.is_dir() or not mk.is_file():
            continue
        debug_dir = priv / "adbroot_debug"
        changed = False

        if not dry_run:
            debug_dir.mkdir(parents=True, exist_ok=True)

        # 1. Move adbroot.te and adbd.te into adbroot_debug/
        for fname in ("adbroot.te", "adbd.te"):
            src = priv / fname
            dst = debug_dir / fname
            if src.is_file():
                content = src.read_text(encoding="utf-8")
                if fname == "adbroot.te" or "adbroot" in content:
                    notes.append(f"sepolicy: move {src.relative_to(source)} -> {dst.relative_to(source)}")
                    changed = True
                    if not dry_run:
                        shutil.move(str(src), str(dst))

        # 2. Strip adbroot entries from private/file_contexts
        fc = priv / "file_contexts"
        if fc.is_file():
            fc_text = fc.read_text(encoding="utf-8")
            fc_new = re.sub(
                r"^(?:#[ \t]*ADB[ \t]*Root\n)?.*(?:adb_root|adbroot).*\n",
                "",
                fc_text,
                flags=re.MULTILINE | re.IGNORECASE,
            )
            if fc_new != fc_text:
                notes.append(f"sepolicy: stripped adbroot paths from {fc.relative_to(source)}")
                changed = True
                if not dry_run:
                    fc.write_text(fc_new, encoding="utf-8")
                    (debug_dir / "file_contexts").write_text(ADBROOT_DEBUG_FILE_CONTEXTS, encoding="utf-8")

        # 3. Strip adbroot_service from private/system_server.te
        ss = priv / "system_server.te"
        if ss.is_file():
            ss_text = ss.read_text(encoding="utf-8")
            ss_new = re.sub(
                r"^allow[ \t]+system_server[ \t]+adbroot_service:service_manager[ \t]+find;[ \t]*\n?",
                "",
                ss_text,
                flags=re.MULTILINE,
            )
            if ss_new != ss_text:
                notes.append(f"sepolicy: stripped adbroot_service from {ss.relative_to(source)}")
                changed = True
                if not dry_run:
                    ss.write_text(ss_new, encoding="utf-8")
                    (debug_dir / "system_server.te").write_text(
                        ADBROOT_DEBUG_SYSTEM_SERVER_TE, encoding="utf-8"
                    )

        # 4. Gate adbroot_debug in sepolicy.mk to eng-only
        mk_text = mk.read_text(encoding="utf-8")
        rel_debug = str(debug_dir.relative_to(source))
        if rel_debug not in mk_text:
            snippet = (
                "\n# AuroraAOSP: adb_root sepolicy included only in eng builds (VoltageOS ab2d382c)\n"
                "ifneq ($(filter eng,$(TARGET_BUILD_VARIANT)),)\n"
                f"  SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += {rel_debug}\n"
                "endif\n"
            )
            notes.append(f"sepolicy: gated {rel_debug} to eng-only in {mk.relative_to(source)}")
            changed = True
            if not dry_run:
                mk.write_text(mk_text + snippet, encoding="utf-8")
        if not changed:
            notes.append(f"sepolicy: {root.relative_to(source)} already clean")
    return notes


def tighten_property_and_seapp_contexts(source: Path, dry_run: bool) -> list[str]:
    notes: list[str] = []
    priv = source / "vendor/uwu/sepolicy/private"
    pc = priv / "property_contexts"
    if pc.is_file():
        pc_text = pc.read_text(encoding="utf-8")
        pattern = re.compile(
            r"^((?:ro\.aurora\.|ro\.uwu\.|ro\.modversion)\S*[ \t]+)u:object_r:build_prop:s0(.*)$",
            flags=re.MULTILINE,
        )
        pc_new, count = pattern.subn(r"\1u:object_r:aurora_version_prop:s0\2", pc_text)
        if count > 0:
            notes.append(
                f"property_contexts: tightened {count} ro.aurora/uwu/modversion props to aurora_version_prop"
            )
            if not dry_run:
                pc.write_text(pc_new, encoding="utf-8")
        else:
            notes.append("property_contexts: no world-readable build_prop entries left for ro.aurora/uwu/modversion")

        te = priv / "aurora_version_prop.te"
        if not te.is_file() or te.read_text(encoding="utf-8") != AURORA_VERSION_PROP_TE:
            notes.append(f"sepolicy: write {te.relative_to(source)}")
            if not dry_run:
                te.write_text(AURORA_VERSION_PROP_TE, encoding="utf-8")
    else:
        notes.append(f"WARN: missing {pc}")

    sc = priv / "seapp_contexts"
    if sc.is_file():
        sc_text = sc.read_text(encoding="utf-8")
        sc_new, count = re.subn(
            r"^.*org\.evolution\.updater.*\n?", "", sc_text, flags=re.MULTILINE
        )
        if count > 0:
            notes.append("seapp_contexts: removed stale org.evolution.updater entry")
            if not dry_run:
                sc.write_text(sc_new, encoding="utf-8")
        else:
            notes.append("seapp_contexts: already clean of org.evolution.updater")
    return notes


def normalize_build_hostname(source: Path, dry_run: bool) -> list[str]:
    notes: list[str] = []
    envsetup = source / "vendor/uwu/build/envsetup.sh"
    if not envsetup.is_file():
        notes.append(f"WARN: missing {envsetup}")
        return notes
    text = envsetup.read_text(encoding="utf-8")
    if "BUILD_USERNAME=android-build" in text:
        notes.append("envsetup.sh: BUILD_USERNAME/BUILD_HOSTNAME already normalized")
        return notes
    notes.append("envsetup.sh: append BUILD_USERNAME=android-build and 12-char hex BUILD_HOSTNAME")
    if not dry_run:
        envsetup.write_text(text.rstrip() + "\n\n" + ENVSETUP_HOST_BLOCK, encoding="utf-8")
    return notes


def apply_git_patch_idempotent(repo_dir: Path, patch_file: Path, label: str, dry_run: bool) -> str:
    if not repo_dir.is_dir() or not patch_file.is_file():
        return f"SKIP [{label}]: missing repo or patch"
    # Check if already applied (reverse check passes)
    rev = subprocess.run(
        ["git", "-C", str(repo_dir), "apply", "--check", "-R", str(patch_file)],
        capture_output=True,
        text=True,
    )
    if rev.returncode == 0:
        return f"OK [{label}]: already applied"
    fwd = subprocess.run(
        ["git", "-C", str(repo_dir), "apply", "--check", str(patch_file)],
        capture_output=True,
        text=True,
    )
    if fwd.returncode != 0:
        return f"WARN [{label}]: patch does not apply cleanly ({fwd.stderr.strip().splitlines()[:1]})"
    if dry_run:
        return f"READY [{label}]: patch applies cleanly (dry-run)"
    res = subprocess.run(
        ["git", "-C", str(repo_dir), "apply", str(patch_file)],
        capture_output=True,
        text=True,
    )
    if res.returncode == 0:
        return f"APPLIED [{label}]: {patch_file.name}"
    return f"ERROR [{label}]: {res.stderr.strip()}"


def stage_bionic_env_hide(source: Path, dry_run: bool) -> list[str]:
    notes: list[str] = []
    bionic_dir = source / "bionic/libc/bionic"
    if not bionic_dir.is_dir():
        return notes
    private_dir = source / "bionic/libc/private"
    targets = [
        ("aurora_env_hide.h", private_dir / "aurora_env_hide.h"),
        ("aurora_env_hide.cpp", bionic_dir / "aurora_env_hide.cpp"),
    ]
    for fname, dst in targets:
        src = PATCHES_ROOT / fname
        if not dry_run:
            dst.parent.mkdir(parents=True, exist_ok=True)
        if not src.is_file():
            continue
        if dst.is_file() and dst.read_bytes() == src.read_bytes():
            notes.append(f"bionic: {fname} already up to date")
        else:
            notes.append(f"bionic: stage {dst.relative_to(source)}")
            if not dry_run:
                shutil.copy2(src, dst)
    bp = source / "bionic/libc/Android.bp"
    if bp.is_file():
        bp_txt = bp.read_text(encoding="utf-8")
        if "bionic/aurora_env_hide.cpp" in bp_txt:
            notes.append("bionic/libc/Android.bp: aurora_env_hide.cpp already wired")
        elif '"bionic/abort.cpp",' in bp_txt:
            notes.append("bionic/libc/Android.bp: wire bionic/aurora_env_hide.cpp")
            if not dry_run:
                bp.write_text(
                    bp_txt.replace(
                        '"bionic/abort.cpp",',
                        '"bionic/abort.cpp",\n        "bionic/aurora_env_hide.cpp",',
                        1,
                    ),
                    encoding="utf-8",
                )
    return notes


def apply_repo_patches(source: Path, dry_run: bool) -> list[str]:
    notes: list[str] = []
    notes.append(
        apply_git_patch_idempotent(
            source / "frameworks/base",
            PATCHES_ROOT / "0001-frameworks-base-zygote-env-hide-wiring.patch",
            "frameworks/base env-hide v2",
            dry_run,
        )
    )
    notes.append(
        apply_git_patch_idempotent(
            source / "system/sepolicy",
            PATCHES_ROOT / "0002-system-sepolicy-drop-user-permissive-ksu.patch",
            "system/sepolicy drop aurora_ksu_grant",
            dry_run,
        )
    )
    notes.extend(stage_bionic_env_hide(source, dry_run))
    return notes


def audit_ksu_permissive(source: Path) -> list[str]:
    notes: list[str] = []
    bp = source / "system/sepolicy/Android.bp"
    if bp.is_file() and "aurora_ksu_grant" in bp.read_text(encoding="utf-8"):
        notes.append(
            "AUDIT: system/sepolicy/Android.bp still lists permissive_domains_on_user_builds: "
            "[\"aurora_ksu_grant\"]. Apply 0002-system-sepolicy-drop-user-permissive-ksu.patch "
            "after capturing minimal AVC allow rules."
        )
    return notes


def verify_out(source: Path, device: str) -> int:
    out_prod = source / "out/target/product" / device
    if not out_prod.is_dir():
        log(f"ERROR: build output directory not found: {out_prod}")
        return 1

    failures = 0
    partitions = ["system", "system_ext", "product", "vendor"]

    # 1. CatShare zero residue
    catshare_hits = []
    for part in partitions:
        p = out_prod / part
        if p.is_dir():
            for f in p.rglob("*"):
                if "catshare" in f.name.lower():
                    catshare_hits.append(str(f.relative_to(out_prod)))
    if catshare_hits:
        log(f"FAIL [CatShare]: found {len(catshare_hits)} artifacts: {catshare_hits[:5]}")
        failures += 1
    else:
        log("PASS [CatShare]: 0 artifacts")

    # 2. adb_root / adbroot zero residue
    adbroot_hits = []
    for part in partitions:
        p = out_prod / part
        if p.is_dir():
            for f in p.rglob("*"):
                if re.search(r"adb_?root|adbd_?root", f.name, re.IGNORECASE):
                    adbroot_hits.append(str(f.relative_to(out_prod)))
        se_dir = p / "etc/selinux"
        if se_dir.is_dir():
            for f in se_dir.iterdir():
                if f.is_file() and (f.suffix in ("", ".cil") or "contexts" in f.name):
                    try:
                        txt = f.read_text(encoding="utf-8", errors="ignore")
                    except OSError:
                        continue
                    for m in re.finditer(r"adb_?root|adbd_?root", txt, re.IGNORECASE):
                        adbroot_hits.append(f"{f.relative_to(out_prod)}:{m.group(0)}")
                        break
    if adbroot_hits:
        log(f"FAIL [adb_root]: found {len(adbroot_hits)} hits: {adbroot_hits[:5]}")
        failures += 1
    else:
        log("PASS [adb_root]: 0 binaries and 0 sepolicy entries")

    # 3. property_contexts must not expose ro.aurora/uwu/modversion as build_prop
    prop_leaks = []
    for part in partitions:
        se_dir = out_prod / part / "etc/selinux"
        if not se_dir.is_dir():
            continue
        for f in se_dir.glob("*property_contexts*"):
            txt = f.read_text(encoding="utf-8", errors="ignore")
            for line in txt.splitlines():
                if re.match(r"^(?:ro\.aurora\.|ro\.uwu\.|ro\.modversion)", line) and "build_prop" in line:
                    prop_leaks.append(f"{f.name}: {line}")
    if prop_leaks:
        log(f"FAIL [property_contexts]: {len(prop_leaks)} world-readable build_prop leaks: {prop_leaks[:3]}")
        failures += 1
    else:
        log("PASS [property_contexts]: ro.aurora/uwu/modversion restricted")

    # 4. evolution.updater zero residue
    evo_hits = []
    for part in partitions:
        se_dir = out_prod / part / "etc/selinux"
        if se_dir.is_dir():
            for f in se_dir.glob("*seapp_contexts*"):
                if "org.evolution.updater" in f.read_text(encoding="utf-8", errors="ignore"):
                    evo_hits.append(str(f.relative_to(out_prod)))
    if evo_hits:
        log(f"FAIL [seapp_contexts]: stale org.evolution.updater in {evo_hits}")
        failures += 1
    else:
        log("PASS [seapp_contexts]: no org.evolution.updater residue")

    return 1 if failures else 0


def main() -> int:
    parser = argparse.ArgumentParser(description="AuroraAOSP environment hardening patcher")
    parser.add_argument("action", choices=["check", "apply", "verify-out"])
    parser.add_argument("--source", default="/data/AuroraAOSP/source", type=Path)
    parser.add_argument("--device", default="cerro")
    args = parser.parse_args()

    if args.action == "verify-out":
        return verify_out(args.source, args.device)

    dry_run = args.action == "check"
    log(f"mode={args.action} source={args.source}")
    for fn in (
        remove_catshare,
        gate_adb_root_packages,
        isolate_adbroot_sepolicy,
        tighten_property_and_seapp_contexts,
        normalize_build_hostname,
        apply_repo_patches,
    ):
        for note in fn(args.source, dry_run=dry_run):
            log(note)
    for note in audit_ksu_permissive(args.source):
        log(note)
    return 0


if __name__ == "__main__":
    sys.exit(main())
