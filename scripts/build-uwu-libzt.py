#!/usr/bin/env python3
"""Build libzt.so for Android ABIs (arm64-v8a, x86_64) using AOSP prebuilt clang."""

import argparse
import glob
import multiprocessing
import os
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "source"
UPSTREAM = ROOT / "reference/upstreams/zerotier-libzt"
CLANG_DIR = SOURCE / "prebuilts/clang/host/linux-x86/clang-r547379"
CLANG = CLANG_DIR / "bin/clang"
CLANGXX = CLANG_DIR / "bin/clang++"

ABIS = {
    "arm64-v8a": {
        "target": "aarch64-linux-android29",
        "arch": "aarch64",
        "asm_dir": "asm-arm64",
        "vndk_arch": "arm64/arch-arm64-armv8-a",
        "extra_cflags": ["-march=armv8-a+crypto"],
    },
    "x86_64": {
        "target": "x86_64-linux-android29",
        "arch": "x86_64",
        "asm_dir": "asm-x86",
        "vndk_arch": "x86_64/arch-x86_64",
        "extra_cflags": [],
    },
}


def collect_sources():
    zto = UPSTREAM / "ext/ZeroTierOne"
    lwip = UPSTREAM / "ext/lwip/src"
    lwip_port = UPSTREAM / "ext/lwip-contrib/ports/unix/port"
    libzt = UPSTREAM / "src"

    sources = []

    # ZTO Node C++
    for p in (zto / "node").glob("*.cpp"):
        sources.append((p, True, []))
    sources.append((zto / "osdep/OSUtils.cpp", True, []))
    sources.append((zto / "osdep/PortMapper.cpp", True, []))

    # libnatpmp C
    sources.append((zto / "ext/libnatpmp/natpmp.c", False, ["-DNATPMP_EXPORTS"]))
    sources.append((zto / "ext/libnatpmp/getgateway.c", False, ["-DNATPMP_EXPORTS"]))

    # miniupnpc C
    mini_files = [
        "connecthostport.c",
        "igd_desc_parse.c",
        "minisoap.c",
        "minissdpc.c",
        "miniupnpc.c",
        "miniwget.c",
        "minixml.c",
        "portlistingparse.c",
        "receivedata.c",
        "upnpcommands.c",
        "upnpdev.c",
        "upnperrors.c",
        "upnpreplyparse.c",
    ]
    mini_flags = [
        "-DZT_USE_MINIUPNPC",
        "-DMINIUPNP_STATICLIB",
        "-D_BSD_SOURCE",
        "-D_DEFAULT_SOURCE",
        '-DMINIUPNPC_VERSION_STRING="2.0"',
        '-DUPNP_VERSION_STRING="UPnP/1.1"',
        "-DENABLE_STRNATPMPERR",
    ]
    for name in mini_files:
        sources.append((zto / "ext/miniupnpc" / name, False, mini_flags))

    # libzt C++
    for p in libzt.glob("*.cpp"):
        sources.append((p, True, []))
    sources.append((libzt / "bindings/java/JavaSockets.cxx", True, []))

    # lwIP C
    lwip_flags = [
        "-Wno-tautological-constant-out-of-range-compare",
        "-Wno-parentheses-equality",
    ]
    for sub in ["netif", "api", "core", "core/ipv4", "core/ipv6"]:
        for p in (lwip / sub).glob("*.c"):
            if p.name != "slipif.c":
                sources.append((p, False, lwip_flags))
    sources.append((lwip_port / "sys_arch.c", False, lwip_flags))

    return sources


def run_compile_task(item):
    cmd, name = item
    res = subprocess.run(cmd, capture_output=True, text=True)
    if res.returncode != 0:
        return (False, name, res.stderr)
    return (True, name, "")


def build_abi(abi, cfg, sources, out_dir):
    abi_out = out_dir / abi
    obj_dir = abi_out / "obj"
    obj_dir.mkdir(parents=True, exist_ok=True)

    includes = [
        "-nostdlibinc",
        f"-isystem{CLANG_DIR}/include/c++/v1",
        f"-isystem{SOURCE}/bionic/libc/include",
        f"-isystem{SOURCE}/bionic/libc/kernel/uapi",
        f"-isystem{SOURCE}/bionic/libc/kernel/uapi/{cfg['asm_dir']}",
        f"-isystem{SOURCE}/bionic/libc/kernel/android/uapi",
        f"-isystem{SOURCE}/bionic/libm/include",
        f"-isystem{SOURCE}/system/logging/liblog/include",
        f"-isystem{CLANG_DIR}/lib/clang/20/include",
        f"-I{UPSTREAM}/include",
        f"-I{UPSTREAM}/src",
        f"-I{UPSTREAM}/ext/ZeroTierOne",
        f"-I{UPSTREAM}/ext/ZeroTierOne/include",
        f"-I{UPSTREAM}/ext/ZeroTierOne/node",
        f"-I{UPSTREAM}/ext/ZeroTierOne/osdep",
        f"-I{UPSTREAM}/ext/ZeroTierOne/ext/prometheus-cpp-lite-1.0/core/include",
        f"-I{UPSTREAM}/ext/ZeroTierOne/ext/prometheus-cpp-lite-1.0/simpleapi/include",
        f"-I{UPSTREAM}/ext/ZeroTierOne/ext/libnatpmp",
        f"-I{UPSTREAM}/ext/ZeroTierOne/ext/miniupnpc",
        f"-I{UPSTREAM}/ext/lwip/src/include",
        f"-I{UPSTREAM}/ext/lwip-contrib/ports/unix/port/include",
        f"-I{UPSTREAM}/ext/concurrentqueue",
        f"-I{SOURCE}/libnativehelper/include_jni",
    ]

    common_defines = [
        "-DZT_SDK=1",
        "-DZT_USE_MINIUPNPC=1",
        "-D_USING_LWIP_DEFINITIONS_=0",
        "-DOMIT_JSON_SUPPORT=1",
        "-DZTS_ENABLE_JAVA=1",
    ]

    objects = []
    tasks = []

    for src, is_cpp, custom_flags in sources:
        stem = f"{src.parent.name}_{src.stem}"
        obj_path = obj_dir / f"{stem}.o"
        objects.append(obj_path)

        compiler = CLANGXX if is_cpp else CLANG
        cmd = [
            str(compiler),
            f"--target={cfg['target']}",
            "-fPIC",
            "-O2",
            "-DNDEBUG",
        ]
        if is_cpp:
            cmd.extend(["-std=c++17", "-fexceptions", "-frtti"])
        else:
            cmd.extend(["-std=c11"])
        cmd.extend(cfg["extra_cflags"])
        cmd.extend(common_defines)
        cmd.extend(custom_flags)
        cmd.extend(includes)
        cmd.extend(["-c", str(src), "-o", str(obj_path)])
        tasks.append((cmd, src.name))

    print(f"[{abi}] Compiling {len(tasks)} source files with {multiprocessing.cpu_count()} jobs...")

    with multiprocessing.Pool() as pool:
        for ok, name, err in pool.imap_unordered(run_compile_task, tasks):
            if not ok:
                print(f"Error compiling {name}:\n{err}", file=sys.stderr)
                sys.exit(1)

    print(f"[{abi}] Linking libzt.so...")
    so_path = abi_out / "libzt.so"
    vndk_stub_dir = SOURCE / f"prebuilts/vndk/v34/{cfg['vndk_arch']}/shared/llndk-stub"
    cxx_dir = CLANG_DIR / f"android_libc++/platform/{cfg['arch']}/lib"
    builtins = CLANG_DIR / f"lib/clang/20/lib/linux/libclang_rt.builtins-{cfg['arch']}-android.a"

    link_cmd = [
        str(CLANGXX),
        f"--target={cfg['target']}",
        "-shared",
        "-Wl,-soname,libzt.so",
        "-nostdlib",
        "-Wl,--no-undefined",
    ]
    link_cmd.extend([str(o) for o in objects])
    link_cmd.extend([
        "-Wl,--start-group",
        str(cxx_dir / "libc++_static.a"),
        str(cxx_dir / "libc++abi.a"),
        str(cxx_dir / "libc++demangle.a"),
        str(builtins),
        str(vndk_stub_dir / "libc.so"),
        str(vndk_stub_dir / "libm.so"),
        str(vndk_stub_dir / "liblog.so"),
        "-Wl,--end-group",
        "-o",
        str(so_path),
    ])

    res = subprocess.run(link_cmd, capture_output=True, text=True)
    if res.returncode != 0:
        print(f"Linking failed:\n{res.stderr}", file=sys.stderr)
        sys.exit(1)

    print(f"[{abi}] Successfully created {so_path}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output-dir", type=Path, default=ROOT / ".work/libzt-abis")
    args = parser.parse_args()

    sources = collect_sources()
    print(f"Collected {len(sources)} sources from {UPSTREAM}")

    for abi, cfg in ABIS.items():
        build_abi(abi, cfg, sources, args.output_dir)

    print(f"\nAll ABIs successfully built in {args.output_dir}")


if __name__ == "__main__":
    main()
