#!/usr/bin/env python3
"""Build the Skyward recovery ramdisk overlay for the Android build."""
from __future__ import annotations

import argparse
from hashlib import sha256
import os
import shutil
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEVICES = ROOT / "vendor/auroraos/skyward-devices"
ARCHES = {
    "arm": ("armeabi-v7a", "armv7-linux-androideabi"),
    "arm64": ("arm64-v8a", "aarch64-linux-android"),
    "x86": ("x86", "i686-linux-android"),
    "x86_64": ("x86_64", "x86_64-linux-android"),
}


def run(cmd, *, cwd=None, env=None):
    print("+", *cmd, flush=True)
    subprocess.run(cmd, cwd=cwd, env=env, check=True)


def _ndk_ok(path: Path) -> bool:
    return (path / "source.properties").is_file() or (path / "ndk-build").is_file()


def _unwrap_ndk(path: Path) -> Path | None:
    if _ndk_ok(path):
        return path
    nested = path / "android-ndk-r29"
    if _ndk_ok(nested):
        return nested
    return None


def resolve_ndk() -> Path:
    for key in ("ANDROID_NDK_HOME", "NDK_HOME"):
        raw = os.environ.get(key)
        if raw:
            found = _unwrap_ndk(Path(raw))
            if found:
                return found
    candidates = [
        ROOT / ".work/android-ndk-r29",
        Path.home() / "Android/Sdk/ndk/29.0.14206865",
        Path("/opt/android-ndk-r29"),
        Path("/opt/android-ndk"),
    ]
    for path in candidates:
        found = _unwrap_ndk(path)
        if found:
            return found
    fetch = ROOT / "scripts/fetch-android-ndk-r29.sh"
    if fetch.is_file():
        result = subprocess.run(
            ["bash", str(fetch)],
            check=True,
            capture_output=True,
            text=True,
        )
        lines = [line.strip() for line in result.stdout.splitlines() if line.strip()]
        if lines:
            found = _unwrap_ndk(Path(lines[-1]))
            if found:
                return found
    raise SystemExit(
        "找不到 Android NDK r29。请设置 ANDROID_NDK_HOME，或运行:\n"
        "  bash scripts/fetch-android-ndk-r29.sh"
    )


def ensure_cargo_ndk(env: dict) -> None:
    if shutil.which("cargo-ndk", path=env.get("PATH")):
        return
    run(["cargo", "install", "cargo-ndk"], env=env)


def cargo_env(ndk: Path) -> dict:
    env = os.environ.copy()
    env["ANDROID_NDK_HOME"] = str(ndk)
    env["ANDROID_NDK_ROOT"] = str(ndk)
    # Prefer rustup-managed toolchain from rust-toolchain.toml
    home_cargo = Path.home() / ".cargo/bin"
    path_parts = [str(home_cargo)] if home_cargo.is_dir() else []
    path_parts.append(env.get("PATH", ""))
    env["PATH"] = os.pathsep.join(p for p in path_parts if p)
    return env


def build_overlay(device, arch, out, jobs):
    abi, triple = ARCHES[arch]
    config = DEVICES / f"{device}.toml"

    skyward = Path(subprocess.check_output(
        ["bash", ROOT / "scripts/fetch-skyward.sh"], text=True,
    ).strip())
    env = cargo_env(resolve_ndk())
    ensure_cargo_ndk(env)
    env["RUSTFLAGS"] = (
        env.get("RUSTFLAGS", "") + " -C link-arg=-Wl,-z,max-page-size=16384"
    ).strip()
    target_libdir = Path(subprocess.check_output(
        ["rustc", "--print", "target-libdir", "--target", triple],
        cwd=skyward, env=env, text=True,
    ).strip())
    if not any(target_libdir.glob("libcore-*.rlib")):
        run(["rustup", "target", "add", triple], cwd=skyward, env=env)
    cargo = ["cargo", "ndk", "-t", abi, "--platform", "30",
             "build", "--locked", "--release", "--jobs", str(jobs)]
    run([*cargo, "-p", "skyward"], cwd=skyward, env=env)
    # NDK bionic's static x86 libc uses CPU dispatch helpers from compiler-rt.
    init_env = dict(env, RUSTFLAGS=env["RUSTFLAGS"] + " -C target-feature=+crt-static")
    if arch in {"x86", "x86_64"}:
        init_env["RUSTFLAGS"] += " -C default-linker-libraries=yes"
    run([*cargo, "-p", "skyward-system-init", "--target-dir", "target/system-init"],
        cwd=skyward, env=init_env)

    release = Path(triple) / "release"
    assets = {
        "system/bin/recovery": (skyward / "target" / release / "skyward", 0o755),
        "system/etc/init/skyward-aosp.rc": (DEVICES / "skyward-aosp.rc", 0o644),
        "system/etc/init/skyward-mtp.rc": (skyward / "crates/skyward-pack/src/mtp.rc", 0o644),
        "skyward/system-init": (
            skyward / "target/system-init" / release / "system-init", 0o644),
    }
    if os.environ.get("AURORA_SKYWARD_DEVICE_OVERRIDE") == "1":
        if config.is_file():
            assets["skyward/device.toml"] = (config, 0o644)
        device_init = DEVICES / f"{device}.rc"
        if device_init.is_file():
            assets["system/etc/init/skyward-device.rc"] = (device_init, 0o644)
    for font in ("MiSansVF.ttf", "KirkMono-Regular.ttf", "KirkMono-OFL.txt"):
        assets[f"skyward/{font}"] = (skyward / "resources/fonts" / font, 0o644)
    commands = ("7za", "avbctl", "resetprop", "skyward", "unzip", "zstd")

    out.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=out) as work:
        staging = Path(work) / "root"
        generator = ROOT / "scripts/generate-skyward-config.py"
        manifest = [f"{sha256(generator.read_bytes()).hexdigest()} generate-config.py"]
        shutil.copyfile(generator, out / "generate-config.py")
        for name, (source, mode) in assets.items():
            dest = staging / name
            dest.parent.mkdir(parents=True, exist_ok=True)
            content = source.read_bytes()
            dest.write_bytes(content)
            dest.chmod(mode)
            manifest.append(f"{sha256(content).hexdigest()} {mode:o} {name}")
        for command in commands:
            (staging / "system/bin" / command).symlink_to("recovery")
            manifest.append(f"system/bin/{command} -> recovery")
        (out / "root").mkdir(exist_ok=True)
        run(["rsync", "-rclp", "--delete", f"{staging}/", f"{out / 'root'}/"])

        stamp = out / "manifest"
        content = "\n".join(sorted(manifest)) + "\n"
        if not stamp.is_file() or stamp.read_text() != content:
            updated = Path(work) / stamp.name
            updated.write_text(content)
            updated.replace(stamp)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--device", required=True)
    parser.add_argument("--arch", choices=ARCHES, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--jobs", type=int, default=4)
    args = parser.parse_args()
    build_overlay(args.device, args.arch, args.out.resolve(), args.jobs)


if __name__ == "__main__":
    main()
