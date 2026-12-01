#!/usr/bin/env python3
"""Compile and run host-side Custom ROM Hide policy tests without an Android build."""
import shutil
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
HOST = ROOT / "patches/uwu/custom-rom-hide/host-tests"


def main():
    javac = shutil.which("javac")
    java = shutil.which("java")
    if not javac or not java:
        raise SystemExit("SKIP: javac/java is not available on this host")
    (ROOT / ".work").mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="custom-rom-hide-policy-", dir=ROOT / ".work") as temporary:
        out = Path(temporary) / "classes"
        out.mkdir()
        sources = [
            HOST / "com/android/server/customromhide/CustomRomHidePackages.java",
            HOST / "com/android/server/customromhide/CustomRomHideDecision.java",
            HOST / "CustomRomHidePolicyHostTest.java",
        ]
        for source in sources:
            if not source.is_file():
                raise SystemExit(f"missing {source}")
        subprocess.run([javac, "-d", str(out), *map(str, sources)], check=True)
        result = subprocess.run([java, "-cp", str(out), "CustomRomHidePolicyHostTest"], check=True)
    return result.returncode


if __name__ == "__main__":
    main()
