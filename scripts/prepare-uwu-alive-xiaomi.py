#!/usr/bin/env python3
"""Verify or restore the six original Xiaomi scene APKs, pre-stage native libraries,
and build the system-level AuroraOpenAlive (org.aliveclean) package."""
import argparse
import hashlib
import json
import lzma
import os
from pathlib import Path
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parent.parent
OPENALIVE = ROOT / "reference/upstreams/openalive"
PACKS = OPENALIVE / "app/assets/xiaomi"
OVERRIDES = ROOT / "vendor/auroraos/openalive-overrides"
FAMILIES = ("moon", "snowmountain", "geometry", "saturn", "earth", "mars")
XPOSED_FILES = {
    "CleanHooks.java",
    "ColorOsAodClock.java",
    "ColorOsBridge.java",
    "ColorOsClockTracker.java",
    "ColorOsContinuousAod.java",
    "ColorOsFingerprintAod.java",
    "ColorOsImmersiveBackdrop.java",
    "ColorOsNativeClockFonts.java",
    "ColorOsNativeClockStyles.java",
    "ColorOsNotificationEffects.java",
    "ColorOsOccludedTransition.java",
    "ColorOsUnlockHandoff.java",
    "FingerprintClockMask.java",
    "ModuleActivationHook.java",
    "NativeClockApplyPolicy.java",
}
RESOURCE_ALIGNMENT = 4096


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def restore(family, source, spec, destination):
    digest = hashlib.sha256()
    total = 0
    with destination.open("wb") as apk:
        for chunk_id, size in spec["chunks"]:
            if not re.fullmatch(r"[0-9a-f]{64}", chunk_id) or not 0 < size <= 4 * 1024 * 1024:
                raise ValueError(f"{family}: invalid chunk {chunk_id}")
            with lzma.open(source / "packs" / f"{chunk_id}.xz", "rb") as chunk:
                data = chunk.read(size + 1)
            if len(data) != size or hashlib.sha256(data).hexdigest() != chunk_id:
                raise ValueError(f"{family}: corrupt chunk {chunk_id}")
            apk.write(data)
            digest.update(data)
            total += size
    if total != spec["bytes"] or digest.hexdigest() != spec["sha256"]:
        raise ValueError(f"{family}: scene APK digest or length mismatch")
    with zipfile.ZipFile(destination) as archive:
        entries = archive.namelist()
        if "AndroidManifest.xml" not in entries or "classes.dex" not in entries:
            raise ValueError(f"{family}: incomplete scene APK")
        libraries = sum(entry.startswith("lib/arm64-v8a/") and entry.endswith(".so")
                        for entry in entries)
        if not libraries:
            raise ValueError(f"{family}: missing original arm64 renderer")
        print(f"{family}: {total:,} bytes, {libraries} arm64 libraries, SHA-256 verified", flush=True)


def write_zip_entry(archive: zipfile.ZipFile, name: str, data: bytes):
    compressed_pack = name.startswith("assets/xiaomi/packs/") and name.endswith(".xz")
    direct_media = name.startswith("assets/flyme-video/") and name.endswith(".mp4")
    native_lib = name.startswith("lib/") and name.endswith(".so")
    dex_file = name.endswith(".dex")
    stored = name == "resources.arsc" or compressed_pack or direct_media or native_lib or dex_file
    entry = zipfile.ZipInfo(name, date_time=(2009, 1, 1, 0, 0, 0))
    entry.create_system = 3
    entry.external_attr = 0o100644 << 16
    archive.writestr(
        entry,
        data,
        compress_type=zipfile.ZIP_STORED if stored else zipfile.ZIP_DEFLATED,
        compresslevel=None if stored else 9,
    )


def build_openalive_apk(source_tree: Path, destination_apk: Path):
    jdk = source_tree / "prebuilts/jdk/jdk25/linux-x86/bin"
    aapt2 = source_tree / "out/host/linux-x86/bin/aapt2"
    zipalign = source_tree / "out/host/linux-x86/bin/zipalign"
    android_jar = source_tree / "prebuilts/sdk/35/public/android.jar"
    lambda_stubs = source_tree / "prebuilts/sdk/tools/core-lambda-stubs.jar"
    d8_jar = source_tree / "prebuilts/sdk/tools/linux/lib/d8.jar"
    apksigner_jar = source_tree / "prebuilts/sdk/tools/linux/lib/apksigner.jar"

    ort = OPENALIVE / "vendor/onnxruntime"
    ort_jar = ort / "classes.jar"
    ort_native = [ort / "jni/arm64-v8a" / name for name in ("libonnxruntime.so", "libonnxruntime4j_jni.so")]
    vivo_native = [OPENALIVE / "app/assets/vivo/runtime" / name for name in ("libpag.so", "libffavc.so")]

    # Build or reuse libalive_clean.so
    cargo_target = ROOT / ".work/openalive-target"
    native_so = cargo_target / "aarch64-linux-android/release/libalive_clean.so"
    ndk_clang = ROOT / ".work/android-ndk-r29/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android28-clang"
    cargo_bin = Path.home() / ".cargo/bin/cargo"
    if not native_so.is_file() or cargo_bin.is_file() and ndk_clang.is_file():
        if cargo_bin.is_file() and ndk_clang.is_file():
            env = {
                **os.environ,
                "CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER": str(ndk_clang),
            }
            subprocess.run(
                [
                    str(cargo_bin),
                    "build",
                    "--locked",
                    "--release",
                    "--target",
                    "aarch64-linux-android",
                    "--target-dir",
                    str(cargo_target),
                ],
                cwd=OPENALIVE,
                env=env,
                check=True,
            )
    if not native_so.is_file():
        raise FileNotFoundError(f"Missing {native_so}")

    with tempfile.TemporaryDirectory(prefix="aurora-openalive-") as tmp_dir:
        out = Path(tmp_dir)
        for folder in ("classes", "dex", "generated", "ui-api", "xz-source", "assets"):
            (out / folder).mkdir(parents=True)

        # Copy assets excluding xiaomi/packs/*.xz (since all 6 Xiaomi APKs are pre-staged on /system_ext)
        # and xposed_init
        src_assets = OPENALIVE / "app/assets"
        dst_assets = out / "assets"
        for item in src_assets.rglob("*"):
            rel = item.relative_to(src_assets)
            if rel.parts[0] == "xposed_init":
                continue
            if len(rel.parts) >= 2 and rel.parts[0] == "xiaomi" and rel.parts[1] == "packs":
                continue
            if len(rel.parts) >= 1 and rel.parts[0] == "video":
                continue
            target = dst_assets / rel
            if item.is_dir():
                target.mkdir(parents=True, exist_ok=True)
            else:
                target.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(item, target)

        manifest = OVERRIDES / "AndroidManifest.xml"
        vendor_flyme = OPENALIVE / "vendor/flyme"
        subprocess.run([str(aapt2), "compile", "--dir", str(vendor_flyme / "res"), "-o", str(out / "vendor-res.zip")], check=True)
        subprocess.run([str(aapt2), "compile", "--dir", str(OPENALIVE / "app/res"), "-o", str(out / "app-res.zip")], check=True)
        subprocess.run(
            [
                str(aapt2),
                "link",
                "-o",
                str(out / "base.apk"),
                "--manifest",
                str(manifest),
                "-I",
                str(android_jar),
                "--auto-add-overlay",
                "--java",
                str(out / "generated"),
                "-A",
                str(dst_assets),
                str(out / "vendor-res.zip"),
                "-R",
                str(out / "app-res.zip"),
            ],
            check=True,
        )

        def javac_run(name: str, args: list):
            argfile = out / f"{name}.args"
            argfile.write_text("\n".join(json.dumps(str(a)) for a in args), encoding="utf-8")
            subprocess.run([str(jdk / "javac"), f"@{argfile}"], check=True)

        javac_run(
            "api",
            [
                "-encoding",
                "UTF-8",
                "-source",
                "8",
                "-target",
                "8",
                "-bootclasspath",
                str(android_jar),
                "-d",
                str(out / "ui-api"),
                *sorted((OPENALIVE / "tools/ui-api").rglob("*.java")),
            ],
        )

        xz_source = OPENALIVE / "vendor/xz/xz-1.12-sources.jar"
        with zipfile.ZipFile(xz_source) as upstream:
            for entry in upstream.infolist():
                if not entry.filename.startswith("org/tukaani/xz/") or not entry.filename.endswith(".java"):
                    continue
                target = out / "xz-source" / entry.filename
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(upstream.read(entry))

        override_files = {p.name: p for p in (OVERRIDES / "org/aliveclean").glob("*.java")}
        java_sources = []
        for src in sorted((OPENALIVE / "app/java").rglob("*.java")):
            if src.name in override_files:
                java_sources.append(override_files[src.name])
            elif src.name == "XiaomiWallpaper.java":
                staged = out / src.name
                shutil.copyfile(src, staged)
                subprocess.run(
                    ["patch", "--batch", "--forward", "--fuzz=0", str(staged)],
                    input=(OVERRIDES / "xiaomi-wallpaper-lifecycle.patch").read_bytes(),
                    check=True,
                )
                java_sources.append(staged)
            elif src.name in XPOSED_FILES:
                continue
            else:
                java_sources.append(src)
        for name, path in sorted(override_files.items()):
            if path not in java_sources:
                java_sources.append(path)
        java_sources.extend(sorted((out / "generated").rglob("*.java")))
        java_sources.extend(sorted((out / "xz-source").rglob("*.java")))

        javac_run(
            "app",
            [
                "-encoding",
                "UTF-8",
                "-source",
                "8",
                "-target",
                "8",
                "-bootclasspath",
                f"{android_jar}:{lambda_stubs}",
                "-classpath",
                f"{out / 'ui-api'}:{ort_jar}",
                "-d",
                str(out / "classes"),
                *java_sources,
            ],
        )

        d8_argfile = out / "d8.args"
        d8_argfile.write_text(
            "\n".join(
                json.dumps(str(a))
                for a in [
                    "-cp",
                    str(d8_jar),
                    "com.android.tools.r8.D8",
                    "--min-api",
                    "28",
                    "--lib",
                    str(android_jar),
                    "--classpath",
                    str(out / "ui-api"),
                    "--output",
                    str(out / "dex"),
                    str(ort_jar),
                    *sorted((out / "classes").rglob("*.class")),
                ]
            ),
            encoding="utf-8",
        )
        subprocess.run([str(jdk / "java"), f"@{d8_argfile}"], check=True)

        unsigned_apk = out / "unsigned.apk"
        with zipfile.ZipFile(out / "base.apk") as base, zipfile.ZipFile(unsigned_apk, "w") as z:
            for entry in sorted(base.infolist(), key=lambda e: e.filename):
                write_zip_entry(z, entry.filename, base.read(entry))
            write_zip_entry(z, "classes.dex", (out / "dex/classes.dex").read_bytes())
            write_zip_entry(z, "classes2.dex", (vendor_flyme / "editor-ui.dex").read_bytes())
            write_zip_entry(z, "lib/arm64-v8a/libalive_clean.so", native_so.read_bytes())
            for lib in ort_native + vivo_native:
                write_zip_entry(z, f"lib/arm64-v8a/{lib.name}", lib.read_bytes())
            for name in ("LICENSE.txt", "ThirdPartyNotices.txt"):
                write_zip_entry(z, f"assets/licenses/onnxruntime/{name}", (ort / name).read_bytes())

        aligned_apk = out / "aligned.apk"
        subprocess.run([str(zipalign), "-f", "-p", "4", str(unsigned_apk), str(aligned_apk)], check=True)

        key_dir = ROOT / ".work/openalive-key"
        key_dir.mkdir(parents=True, exist_ok=True)
        keystore = key_dir / "openalive-system.jks"
        env = {**os.environ, "OPENALIVE_STORE_PASSWORD": "android"}
        if not keystore.is_file():
            subprocess.run(
                [
                    str(jdk / "keytool"),
                    "-genkeypair",
                    "-keystore",
                    str(keystore),
                    "-storepass:env",
                    "OPENALIVE_STORE_PASSWORD",
                    "-keypass:env",
                    "OPENALIVE_STORE_PASSWORD",
                    "-alias",
                    "openalive",
                    "-keyalg",
                    "RSA",
                    "-keysize",
                    "3072",
                    "-validity",
                    "10000",
                    "-dname",
                    "CN=AuroraAOSP OpenAlive",
                ],
                env=env,
                check=True,
            )

        destination_apk.parent.mkdir(parents=True, exist_ok=True)
        subprocess.run(
            [
                str(jdk / "java"),
                "-jar",
                str(apksigner_jar),
                "sign",
                "--alignment-preserved",
                "true",
                "--ks",
                str(keystore),
                "--ks-pass",
                "env:OPENALIVE_STORE_PASSWORD",
                "--ks-key-alias",
                "openalive",
                "--out",
                str(destination_apk),
                str(aligned_apk),
            ],
            env=env,
            check=True,
        )
        print(f"AuroraOpenAlive.apk: {destination_apk.stat().st_size:,} bytes built and signed", flush=True)


def generate_staged_android_bp(module_dir: Path, prebuilt_entries: list[tuple[str, str, str]]):
    lines = [
        'cc_library_shared {',
        '    name: "libaurora_xiaomi_surface",',
        '    srcs: ["jni/surface_lease.cpp"],',
        '    shared_libs: ["libandroid", "libdl"],',
        '    sdk_version: "29",',
        '    stl: "libc++_static",',
        '    compile_multilib: "64",',
        '}',
        '',
        'prebuilt_etc {',
        '    name: "privapp_whitelist_org.aliveclean",',
        '    src: "privapp-permissions-org.aliveclean.xml",',
        '    sub_dir: "permissions",',
        '    filename_from_src: true,',
        '    system_ext_specific: true,',
        '}',
        '',
    ]
    required_modules = []
    for mod_name, src_rel, sub_dir in prebuilt_entries:
        required_modules.append(mod_name)
        lines.extend([
            'prebuilt_etc {',
            f'    name: "{mod_name}",',
            f'    src: "{src_rel}",',
            f'    sub_dir: "{sub_dir}",',
            '    filename_from_src: true,',
            '    system_ext_specific: true,',
            '}',
            '',
        ])

    req_list = ",\n        ".join(f'"{m}"' for m in required_modules)
    lines.extend([
        'android_app {',
        '    name: "AuroraAliveXiaomi",',
        '    srcs: ["src/**/*.java"],',
        '    asset_dirs: ["assets"],',
        '    certificate: "platform",',
        '    sdk_version: "current",',
        '    min_sdk_version: "35",',
        '    compile_multilib: "64",',
        '    jni_libs: ["libaurora_xiaomi_surface"],',
        '    use_embedded_native_libs: true,',
        '    optimize: { enabled: false },',
        '    system_ext_specific: true,',
        '    required: [',
        '        "AuroraOpenAlive",',
        f'        {req_list},',
        '    ],',
        '}',
        '',
        'android_app_import {',
        '    name: "AuroraOpenAlive",',
        '    apk: "prebuilt/AuroraOpenAlive.apk",',
        '    presigned: true,',
        '    preprocessed: true,',
        '    privileged: true,',
        '    system_ext_specific: true,',
        '    dex_preopt: {',
        '        enabled: false,',
        '    },',
        '    required: [',
        '        "privapp_whitelist_org.aliveclean",',
        '    ],',
        '}',
        '',
    ])
    (module_dir / "Android.bp").write_text("\n".join(lines), encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=PACKS)
    parser.add_argument("--output", type=Path, help="Save verified APKs in this local directory")
    parser.add_argument("--stage-source", type=Path,
                        help="Stage the renderer module in this uwuAOSP checkout")
    args = parser.parse_args()
    module = None
    if args.stage_source:
        if args.output or not (args.stage_source / "build/soong/root.bp").is_file():
            parser.error("--stage-source needs an uwuAOSP checkout and excludes --output")
        module = args.stage_source / "vendor/aurora-alive-xiaomi"
        shutil.copytree(ROOT / "vendor/auroraos/alive-xiaomi", module, dirs_exist_ok=True,
                        ignore=shutil.ignore_patterns("xiaomi"))
        args.output = module / "assets/xiaomi"
        args.output.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ROOT / "vendor/auroraos/alive-xiaomi/xiaomi/catalog.json",
                        args.output / "catalog.json")
    specs = json.loads((args.source / "packs.json").read_text())
    catalog = {entry["id"]: entry for entry in
               json.loads((args.source / "catalog.json").read_text())}
    if specs["format"] != 1 or set(specs["packs"]) != set(FAMILIES):
        raise ValueError("Unexpected OpenAlive scene pack catalog")
    if args.output:
        args.output.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=args.output) as tmp:
        for family in FAMILIES:
            spec = specs["packs"][family]
            if any(spec[key] != catalog[family][key] for key in ("sha256", "bytes")):
                raise ValueError(f"{family}: catalog disagrees with pack manifest")
            staged = Path(tmp) / f"{family}.apk"
            restore(family, args.source, spec, staged)
            if args.output:
                staged.replace(args.output / staged.name)
            else:
                staged.unlink()

    if module is not None:
        prebuilt_entries: list[tuple[str, str, str]] = []
        libs_root = module / "prebuilt/xiaomi-lib"
        if libs_root.exists():
            shutil.rmtree(libs_root)
        for family in FAMILIES:
            apk_path = args.output / f"{family}.apk"
            prebuilt_entries.append((
                f"aurora_alive_xiaomi_apk_{family}",
                f"assets/xiaomi/{family}.apk",
                "aurora-alive/xiaomi",
            ))
            family_lib_dir = libs_root / family
            family_lib_dir.mkdir(parents=True, exist_ok=True)
            with zipfile.ZipFile(apk_path) as zf:
                for info in sorted(zf.infolist(), key=lambda i: i.filename):
                    if not info.filename.startswith("lib/arm64-v8a/") or not info.filename.endswith(".so"):
                        continue
                    so_name = Path(info.filename).name
                    so_target = family_lib_dir / so_name
                    so_target.write_bytes(zf.read(info))
                    safe_so = re.sub(r"[^a-zA-Z0-9_]", "_", so_name)
                    prebuilt_entries.append((
                        f"aurora_alive_xiaomi_lib_{family}_{safe_so}",
                        f"prebuilt/xiaomi-lib/{family}/{so_name}",
                        f"aurora-alive/xiaomi-lib/{family}",
                    ))

        build_openalive_apk(args.stage_source, module / "prebuilt/AuroraOpenAlive.apk")
        generate_staged_android_bp(module, prebuilt_entries)


if __name__ == "__main__":
    main()
