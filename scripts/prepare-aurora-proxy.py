#!/usr/bin/env python3
"""Prepare, test, and build AuroraProxy Go daemon + pinned Mihomo core, and stage into source/vendor/aurora-proxy."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tarfile
import tempfile

ROOT = Path(__file__).resolve().parent.parent
GO_BIN = ROOT / "source/prebuilts/go/linux-x86/bin/go"
MIHOMO_REF = ROOT / "reference/upstreams/mihomo"
PROXY_SRC = ROOT / "vendor/auroraos/proxy"
STAGE_DST = ROOT / "source/vendor/aurora-proxy"
WORK_CORE = ROOT / ".work/aurora-proxy-core-src"


def run(cmd, cwd=None, env=None):
    print("+", " ".join(str(c) for c in cmd), flush=True)
    subprocess.run(cmd, cwd=cwd, env=env, check=True)


def prepare_core_source(output: Path):
    pin = json.loads((ROOT / "config/reference-sources.lock.json").read_text())["mihomo"]
    revision = pin["revision"]
    actual = subprocess.check_output(["git", "-C", str(MIHOMO_REF), "rev-parse", "HEAD"], text=True).strip()
    if actual != revision:
        raise RuntimeError(f"Mihomo checkout {actual} does not match pinned {revision}")

    if output.exists():
        shutil.rmtree(output)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.mkdir(parents=True)

    with tempfile.TemporaryFile() as archive:
        subprocess.run(["git", "-C", str(MIHOMO_REF), "archive", "--format=tar", revision], stdout=archive, check=True)
        archive.seek(0)
        with tarfile.open(fileobj=archive) as tf:
            tf.extractall(output, filter="data")

    core_cmd = output / "cmd/aurora-proxy-core"
    core_cmd.mkdir(parents=True, exist_ok=True)
    overlay_hashes = {}
    for go_file in sorted((PROXY_SRC / "core").glob("*.go")):
        shutil.copyfile(go_file, core_cmd / go_file.name)
        overlay_hashes[go_file.name] = hashlib.sha256(go_file.read_bytes()).hexdigest()

    provenance = {
        "version": 1,
        "mihomo": pin,
        "overlay": overlay_hashes,
    }
    (output / "AURORA-PROVENANCE.json").write_text(json.dumps(provenance, indent=2, sort_keys=True) + "\n")
    print(f"Prepared aurora_proxy_core source at {output}")


def test_go(core_dir: Path, env: dict):
    run([GO_BIN, "test", "-count=1", "./..."], cwd=PROXY_SRC / "daemon", env=env)
    run([GO_BIN, "test", "-count=1", "./cmd/aurora-proxy-core/..."], cwd=core_dir, env=env)


def build_arm64(core_dir: Path, out_dir: Path, env: dict):
    out_dir.mkdir(parents=True, exist_ok=True)
    arm_env = env.copy()
    arm_env.update({
        "CGO_ENABLED": "0",
        "GOOS": "linux",
        "GOARCH": "arm64",
    })
    run([GO_BIN, "build", "-trimpath", "-ldflags=-s -w", "-o", str(out_dir / "aurora_proxy_daemon"), "."],
        cwd=PROXY_SRC / "daemon", env=arm_env)
    run([GO_BIN, "build", "-trimpath", "-tags=with_gvisor", "-ldflags=-s -w", "-o", str(out_dir / "aurora_proxy_core"), "./cmd/aurora-proxy-core"],
        cwd=core_dir, env=arm_env)


def stage_into_source(prebuilt_dir: Path):
    if STAGE_DST.exists():
        shutil.rmtree(STAGE_DST)
    STAGE_DST.mkdir(parents=True)
    for rel in ("Android.bp", "product.mk", "init", "sepolicy", "geo", "app"):
        src = PROXY_SRC / rel
        if not src.exists():
            continue
        dst = STAGE_DST / rel
        if src.is_dir():
            shutil.copytree(src, dst)
        else:
            shutil.copyfile(src, dst)
    dst_prebuilts = STAGE_DST / "prebuilts/arm64"
    dst_prebuilts.mkdir(parents=True, exist_ok=True)
    for binary in ("aurora_proxy_daemon", "aurora_proxy_core"):
        src_bin = prebuilt_dir / binary
        if src_bin.exists():
            shutil.copy2(src_bin, dst_prebuilts / binary)
    print(f"Staged AuroraProxy module into {STAGE_DST}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--test-only", action="store_true", help="Only prepare core source and run Go unit tests")
    parser.add_argument("--stage-only", action="store_true", help="Only stage existing prebuilts + app + sepolicy into source/")
    args = parser.parse_args()

    env = os.environ.copy()
    env.setdefault("GOPROXY", "https://proxy.golang.org,direct")
    prebuilt_dir = ROOT / ".work/aurora-proxy-prebuilts/arm64"

    if args.stage_only:
        stage_into_source(prebuilt_dir)
        return

    prepare_core_source(WORK_CORE)
    test_go(WORK_CORE, env)
    if args.test_only:
        print("PASS: Go tests succeeded")
        return
    build_arm64(WORK_CORE, prebuilt_dir, env)
    stage_into_source(prebuilt_dir)
    print("PASS: built arm64 binaries and staged into source/vendor/aurora-proxy")


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        print(f"FAIL: {exc}", file=sys.stderr)
        sys.exit(1)
