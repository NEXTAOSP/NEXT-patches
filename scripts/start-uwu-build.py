#!/usr/bin/env python3
"""Start an uwuAOSP build as a user systemd service, independent of the assistant session.

Official uwuAOSP 17.0 device OTA path:
  https://uwuaosp.uwuniverse.org/en/guide/platform-manifests/uwu-17.0.html
  https://uwuaosp.uwuniverse.org/en/docs/uni/

    source build/envsetup.sh
    lunch uwu_cerro-cp2a-userdebug
    uni -jN otapackage

This entry point defaults to the cerro device product, not a GSI, and uses
`uni` rather than `m`/`bacon`. If source/uwuCLI/uni is missing, the script
builds it from uwuCLI/cmd/uni with the tree's prebuilt Go.
"""
import argparse
import datetime
import fcntl
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "source"
DEFAULT_PRODUCT = "uwu_cerro-cp2a-userdebug"
OFFICIAL_GUIDE = "https://uwuaosp.uwuniverse.org/en/guide/platform-manifests/uwu-17.0.html"
OFFICIAL_UNI = "https://uwuaosp.uwuniverse.org/en/docs/uni/"
OFFICIAL_BRINGUP = "https://uwuaosp.uwuniverse.org/en/docs/bringup-17/"
OTA_TARGETS = {"otapackage", "uwu", "uwu-f", "updatepackage"}
WORKER_BASH = r"""
set -eo pipefail
source "$1/scripts/proxy-env.sh"
export PATH="$1/.work/tools:$1/source/uwuCLI:$PATH"
cd "$1/source"
unset -f grep 2>/dev/null || true
source build/envsetup.sh
if [[ "${2%%-*}" == uwu_cerro ]]; then
    bash "$1/scripts/apply-cerro-qdcm-shadow.sh" "$1/source"
fi
lunch "$2"
if [[ "$5" == skyward ]]; then
    device="$(get_build_var TARGET_DEVICE)"
    arch="$(get_build_var TARGET_ARCH)"
    export AURORA_SKYWARD_OVERLAY="out/aurora-skyward/$device"
    python3 "$1/scripts/build-skyward.py" --device "$device" --arch "$arch" \
        --out "$AURORA_SKYWARD_OVERLAY" --jobs "$(( $3 < 4 ? $3 : 4 ))"
fi
if [[ "$4" == host-tests ]]; then
    modules=()
    for selection in "${@:6}"; do modules+=("${selection%%:*}"); done
    m -j"$3" "${modules[@]}"
    atest --host --no-metrics --disable-upload-result -t "${@:6}"
else
    uni -j"$3" "${@:6}"
fi
"""


def save(path, state):
    temporary = path.with_suffix(".tmp")
    temporary.write_text(json.dumps(state, ensure_ascii=False, indent=2) + "\n")
    temporary.replace(path)


def product_stem(product):
    return product.split("-", 1)[0]


def is_ota_request(targets):
    return any(target in OTA_TARGETS for target in targets)


def skyward_enabled():
    toggles = Path(os.environ.get(
        "AURORA_PATCH_TOGGLES", ROOT / "docs/aurora-patch-toggles.md"))
    enabled = "0"
    for raw in toggles.read_text().splitlines():
        key, _, value = raw.split("#", 1)[0].partition("=")
        if key.strip() == "AURORA_SKYWARD":
            enabled = value.strip()
    if enabled not in {"0", "1"}:
        raise SystemExit(f"{toggles}: AURORA_SKYWARD must be 0 or 1")
    return enabled == "1"


def go_bin():
    candidate = SOURCE / "prebuilts/go/linux-x86/bin/go"
    if candidate.is_file() and os.access(candidate, os.X_OK):
        return candidate
    found = shutil.which("go")
    if found:
        return Path(found)
    raise SystemExit("无法编译 uni：找不到源码树里的 prebuilts/go/linux-x86/bin/go")


def ensure_uni():
    cli = SOURCE / "uwuCLI"
    tools = ROOT / ".work/tools"
    binary = tools / "uni"
    main = cli / "cmd/uni/main.go"
    if binary.is_file() and os.access(binary, os.X_OK):
        return binary
    if not main.is_file():
        raise SystemExit(f"缺少官方 uni 源码: {main}")
    tools.mkdir(parents=True, exist_ok=True)
    env = os.environ.copy()
    env["GO111MODULE"] = "on"
    env.setdefault("GOPROXY", "off")
    print(f"正在用预置 Go 编译官方 uni 到 {binary}", file=sys.stderr)
    subprocess.run(
        [str(go_bin()), "build", "-o", str(binary), "./cmd/uni"],
        cwd=cli,
        env=env,
        check=True,
    )
    return binary


def check_product(product):
    stem = product_stem(product)
    if stem.startswith("uwu_gsi") or stem.startswith("uwu_sdk"):
        print(
            f"警告: 正在使用 GSI/SDK 产品 {product}。"
            f"正式设备包请用 {DEFAULT_PRODUCT}。",
            file=sys.stderr,
        )
        return
    if stem != "uwu_cerro":
        return
    device = SOURCE / "device/nubia/cerro"
    if not device.is_dir():
        raise SystemExit(
            "缺少 device/nubia/cerro，当前 uwu 源码树还没有 cerro 设备树。\n"
            "请先运行: bash scripts/prepare-uwu-cerro-manifest.sh\n"
            "然后在 source/ 里 repo sync，把 cerro 的 device/kernel/vendor 拉下来，\n"
            "再用官方 uwuCLI 迁移产品定义:\n"
            "  uwu product migrate lineage apply --device cerro --type phone --telephony\n"
            f"官方 lunch/编译说明: {OFFICIAL_GUIDE}\n"
            f"bringup: {OFFICIAL_BRINGUP}"
        )
    android_products = device / "AndroidProducts.mk"
    text = android_products.read_text(errors="replace") if android_products.is_file() else ""
    makefiles = list(device.glob("uwu_cerro.mk")) + list(device.glob("*uwu_cerro*.mk"))
    if "uwu_cerro" not in text and not makefiles:
        raise SystemExit(
            "已有 device/nubia/cerro，但还没有 uwu_cerro 产品定义"
            "（可能仍是 lineage_ 或 custom_ 前缀）。\n"
            "请在 source/ 中按官方 bringup 执行:\n"
            "  source build/envsetup.sh\n"
            "  uwu product migrate lineage apply --device cerro --type phone --telephony\n"
            f"然后再 lunch {DEFAULT_PRODUCT} && uni otapackage\n"
            f"参见 {OFFICIAL_BRINGUP}"
        )


def stop_oomd():
    result = subprocess.run(
        ["sudo", "-n", "systemctl", "stop",
         "systemd-oomd.socket", "systemd-oomd.service"],
        capture_output=True,
        text=True,
    )
    if result.returncode:
        raise SystemExit(
            "无法关闭 systemd-oomd（sudo -n 失败）。请先手动执行:\n"
            "  sudo systemctl stop systemd-oomd.socket systemd-oomd.service\n"
            + (result.stderr or result.stdout)
        )


def worker(statepath):
    state = json.loads(statepath.read_text())
    with (ROOT / ".work/uwu-build.lock").open("w") as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            state.update(status="failed", exit_code=78,
                         error="Another managed build is running")
            save(statepath, state)
            return 78
        state.update(status="running", pid=os.getpid())
        save(statepath, state)
        save(ROOT / ".work/uwu-build-latest.json",
             {"unit": state["unit"], "state": str(statepath), "log": state["log"]})
        env = os.environ.copy()
        env.pop("AURORA_SKYWARD_OVERLAY", None)
        skyward = state.get("skyward", False)
        if skyward:
            preparation = subprocess.run(
                ["bash", ROOT / "scripts/apply-aurora-skyward.sh", SOURCE])
            if preparation.returncode:
                state.update(
                    status="failed", exit_code=preparation.returncode,
                    error="Skyward build rule could not be replayed",
                    finished_at=datetime.datetime.now(datetime.timezone.utc).isoformat(),
                )
                save(statepath, state)
                return preparation.returncode
        result = subprocess.run(
            ["bash", "-c", WORKER_BASH, "aurora-build", str(ROOT),
             state["product"], str(state["jobs"]),
             state.get("operation", "build"), "skyward" if skyward else "aosp", *state["targets"]],
            env=env,
        )
        exit_code = result.returncode
        state = json.loads(statepath.read_text())
        state.update(status="succeeded" if exit_code == 0 else "failed",
                     exit_code=exit_code if exit_code >= 0 else 128 - exit_code,
                     finished_at=datetime.datetime.now(datetime.timezone.utc).isoformat())
        save(statepath, state)
        return exit_code if exit_code >= 0 else 128 - exit_code


def main():
    parser = argparse.ArgumentParser(
        description=__doc__,
        formatter_class=argparse.RawDescriptionHelpFormatter,
    )
    parser.add_argument(
        "targets",
        nargs="*",
        help="uni/m targets; official device package is otapackage (default)",
    )
    parser.add_argument("--product", default=DEFAULT_PRODUCT,
                        help=f"lunch target (default: {DEFAULT_PRODUCT})")
    parser.add_argument("--jobs", type=int, default=12)
    parser.add_argument("--skyward", action="store_true",
                        help="Build the product recovery with Skyward")
    parser.add_argument("--host-tests", action="store_true",
                        help="Build selected test modules, then run their host tests with atest")
    parser.add_argument(
        "--bounded",
        action="store_true",
        help="Restore the old 20G MemoryMax / 4-CPU cap (not for a full device OTA)",
    )
    parser.add_argument(
        "--unbounded",
        action="store_true",
        help="Do not cap MemoryMax/SwapMax; pin up to --jobs CPUs",
    )
    parser.add_argument(
        "--stop-oomd",
        action="store_true",
        help="Stop systemd-oomd before starting the build",
    )
    parser.add_argument(
        "--keep-oomd",
        action="store_true",
        help="Leave systemd-oomd alone",
    )
    parser.add_argument(
        "--no-swap",
        action="store_true",
        help="Set MemorySwapMax=0 so the build cannot use swap",
    )
    parser.add_argument("--worker", type=Path, help=argparse.SUPPRESS)
    args = parser.parse_args()
    if args.worker:
        return worker(args.worker)
    if args.jobs < 1:
        parser.error("Specify a positive --jobs value")
    if not args.targets:
        args.targets = ["otapackage"]
    ota = is_ota_request(args.targets) and not args.host_tests
    unbounded = args.unbounded or (ota and not args.bounded)
    stop_oom = args.stop_oomd or (ota and not args.keep_oomd)
    skyward = not args.host_tests and (args.skyward or skyward_enabled())
    ensure_uni()
    check_product(args.product)
    if stop_oom:
        stop_oomd()
    (ROOT / ".work").mkdir(exist_ok=True)
    unit = "aurora-uwu-build-" + datetime.datetime.now(
        datetime.timezone.utc).strftime("%Y%m%d-%H%M%S-%f")
    logdir = ROOT / "logs/builds" / unit
    logdir.mkdir(parents=True)
    statepath = logdir / "result.json"
    logfile = logdir / "build.log"
    available = sorted(os.sched_getaffinity(0))
    if unbounded:
        cpus = available[: args.jobs]
        memory_high = memory_max = "infinity"
        swap_max = "0" if args.no_swap else "infinity"
        oom_policy = "continue"
    else:
        cpus = available[:4]
        memory_high = memory_max = "20G"
        swap_max = "4G"
        oom_policy = "stop"
    notes = (
        f"Official uwuAOSP 17.0 path: lunch {args.product} && uni -j{args.jobs} "
        f"{' '.join(args.targets)}; docs: {OFFICIAL_UNI}"
    )
    if stop_oom:
        notes += "; systemd-oomd stopped"
    if args.no_swap:
        notes += "; MemorySwapMax=0"
    state = dict(
        status="queued",
        unit=unit + ".service",
        product=args.product,
        jobs=args.jobs,
        targets=args.targets,
        skyward=skyward,
        operation="host-tests" if args.host_tests else "build",
        log=str(logfile),
        memory_high=memory_high,
        memory_max=memory_max,
        swap_max=swap_max,
        gc_percent=20,
        go_memory_limit="14GiB",
        cpus=cpus,
        notes=notes,
    )
    save(statepath, state)
    command = [
        "systemd-run", "--user", "--unit=" + unit,
        "--property=Type=exec", "--property=RemainAfterExit=yes",
        f"--property=MemoryHigh={memory_high}",
        f"--property=MemoryMax={memory_max}",
        f"--property=MemorySwapMax={swap_max}",
        f"--property=OOMPolicy={oom_policy}",
        "--property=Nice=10", "--property=CPUWeight=50", "--property=IOWeight=50",
        "--property=CPUAffinity=" + " ".join(map(str, cpus)),
        "--property=WorkingDirectory=" + str(ROOT),
        "--property=StandardOutput=append:" + str(logfile),
        "--property=StandardError=inherit",
        "--setenv=GOGC=20", "--setenv=GOMEMLIMIT=14GiB",
        sys.executable, str(Path(__file__).resolve()), "--worker", str(statepath),
    ]
    if os.environ.get("AURORA_SKYWARD_DEVICE_OVERRIDE") == "1":
        command.insert(1, "--setenv=AURORA_SKYWARD_DEVICE_OVERRIDE=1")
    result = subprocess.run(command)
    if result.returncode:
        state.update(status="failed", exit_code=result.returncode,
                     error="Service startup failed")
        save(statepath, state)
        return result.returncode
    print(json.dumps(
        {"unit": state["unit"], "state": str(statepath), "log": str(logfile)},
        indent=2,
    ))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
