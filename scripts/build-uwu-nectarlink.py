#!/usr/bin/env python3
"""Build the Aurora NectarLink APK and prepare it for the uwu product tree."""
import argparse
import datetime
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parent.parent
SOURCE = Path(os.environ.get("SOURCE_DIR", ROOT / "source"))
UPSTREAM = ROOT / "reference/upstreams/nectarlink"
WORK = ROOT / ".work/nectarlink"
STAGED = WORK / "src"
PRODUCT = SOURCE / "vendor/aurora-interconnect/nectarlink"
VENDOR = ROOT / "vendor/auroraos/interconnect/nectarlink"
ANDROID_HOME = Path(os.environ.get("ANDROID_HOME", Path.home() / "Android/Sdk"))
NDK = ANDROID_HOME / "ndk/30.0.16248370"
JAVA_HOME = ROOT / "source/prebuilts/jdk/jdk21/linux-x86"
LOCK = ROOT / ".work/nectarlink-build.lock"


def run(command, cwd=None, env=None):
    subprocess.run(command, cwd=cwd, env=env, check=True)


def proxy_env():
    env = os.environ.copy()
    script = ROOT / "scripts/proxy-env.sh"
    if script.is_file():
        exported = subprocess.check_output(
            ["bash", "-c", f"source {script} && env -0"],
        )
        for item in exported.split(b"\0"):
            if not item or b"=" not in item:
                continue
            key, value = item.split(b"=", 1)
            env[key.decode()] = value.decode()
    env["ANDROID_HOME"] = str(ANDROID_HOME)
    env["ANDROID_SDK_ROOT"] = str(ANDROID_HOME)
    env["ANDROID_NDK_HOME"] = str(NDK)
    env["JAVA_HOME"] = str(JAVA_HOME)
    env["PATH"] = str(JAVA_HOME / "bin") + os.pathsep + str(Path.home() / ".cargo/bin") + os.pathsep + env.get("PATH", "")
    env["CARGO_HOME"] = str(Path.home() / ".cargo")
    env["CARGO_TARGET_DIR"] = str(WORK / "target")
    env["GRADLE_USER_HOME"] = str(WORK / "gradle")
    return env


def stage():
    revision = json.loads((ROOT / "config/reference-sources.lock.json").read_text())["nectarlink"]["revision"]
    if not (UPSTREAM / ".git").exists():
        raise SystemExit("Fetch NectarLink first: python3 scripts/fetch-reference-sources.py --only nectarlink")
    if subprocess.check_output(["git", "-C", str(UPSTREAM), "rev-parse", "HEAD"], text=True).strip() != revision:
        raise SystemExit("NectarLink checkout does not match the locked revision")
    if STAGED.exists():
        shutil.rmtree(STAGED)
    STAGED.mkdir(parents=True)
    archive = subprocess.check_output(["git", "-C", str(UPSTREAM), "archive", revision])
    subprocess.run(["tar", "-x", "-C", str(STAGED)], input=archive, check=True)
    run([sys.executable, str(VENDOR / "apply.py"), str(STAGED)])
    (STAGED / "AURORA-UPSTREAM-REVISION").write_text(revision + "\n")


def build(abis):
    if not NDK.is_dir():
        raise SystemExit(f"Missing NDK at {NDK}. Install ndk;30.0.16248370")
    if not JAVA_HOME.is_dir():
        raise SystemExit(f"Missing JDK21 at {JAVA_HOME}")
    env = proxy_env()
    android = STAGED / "android"
    run(
        [str(android / "gradlew"), "--no-daemon", ":app:assembleRelease",
         f"-Pnectarlink.abis={abis}"],
        cwd=android,
        env=env,
    )
    apk = android / "app/build/outputs/apk/release/app-release.apk"
    if not apk.is_file():
        raise SystemExit(f"Release APK missing: {apk}")
    return apk


def install(apk):
    PRODUCT.mkdir(parents=True, exist_ok=True)
    shutil.copy2(apk, PRODUCT / "AuroraInterconnect.apk")
    for name in ("Android.bp", "LICENSE", "privapp-permissions-aurora-nectarlink.xml"):
        shutil.copy2(VENDOR / name, PRODUCT / name)
    print(f"Prepared Aurora Interconnect APK at {PRODUCT / 'AuroraInterconnect.apk'}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--abis", default="arm64-v8a,x86_64")
    parser.add_argument("--skip-install", action="store_true")
    args = parser.parse_args()
    WORK.mkdir(parents=True, exist_ok=True)
    import fcntl
    with LOCK.open("w") as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            raise SystemExit("Another NectarLink build is running")
        stage()
        apk = build(args.abis)
        if not args.skip_install:
            install(apk)


if __name__ == "__main__":
    raise SystemExit(main())
