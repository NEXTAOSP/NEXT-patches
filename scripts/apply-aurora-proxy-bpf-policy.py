#!/usr/bin/env python3
"""Apply/check/revert the AuroraProxy platform BPF policy changes (AuroraAOSP).

The AuroraProxy daemon reloads the mangle table, which contains netd's pinned xt_bpf
rule. Reloading it needs the same pinned-BPF access netutils_wrapper has, so the domain
is declared in platform policy and exempted from two neverallows. Reuses the shared
patch applier so baseline pins, preflight and rollback behave like the other series.
"""
from pathlib import Path
import runpy

ROOT = Path(__file__).resolve().parent.parent


def main():
    implementation = runpy.run_path(str(ROOT / "scripts/apply-uwu-first-five.py"))
    entrypoint = implementation["main"]
    entrypoint.__globals__["SERIES"] = ROOT / "patches/aurora/proxy-bpf-policy"
    entrypoint()


if __name__ == "__main__":
    main()
