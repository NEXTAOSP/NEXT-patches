#!/usr/bin/env python3
"""Check interconnect source syntax and Android wiring without building modules."""
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
APP = ROOT / "vendor/auroraos/interconnect/zerotier"
ANDROID = "{http://schemas.android.com/apk/res/android}"


def main():
    java = ROOT / "source/prebuilts/jdk/jdk21/linux-x86/bin/java"
    formatter = ROOT / "source/prebuilts/tools/common/google-java-format/google-java-format-1.27.0-all-deps.jar"
    if not java.is_file() or not formatter.is_file():
        raise RuntimeError("Pinned source JDK21 and google-java-format are required")
    files = sorted(APP.glob("src/**/*.java")) + sorted(APP.glob("tests/src/**/*.java"))
    # Formatter's parser checks Java syntax. It does not resolve types, compile or run tests.
    result = subprocess.run([str(java), "-jar", str(formatter), *map(str, files)],
                            stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, text=True)
    if result.returncode:
        raise RuntimeError(result.stderr)
    locales = []
    for path in (APP / "res/values/strings.xml", APP / "res/values-zh-rCN/strings.xml"):
        strings = ET.parse(path).getroot().findall("string")
        names = [entry.attrib["name"] for entry in strings]
        if len(names) != len(set(names)):
            raise RuntimeError(f"Duplicate resource in {path}")
        locales.append(set(names))
    if locales[0] != locales[1]:
        raise RuntimeError(f"Locale resource mismatch: {locales[0] ^ locales[1]}")
    for path in files:
        missing = set(re.findall(r"(?<!android\.)\bR\.string\.(\w+)", path.read_text())) - locales[0]
        if missing:
            raise RuntimeError(f"Unknown string references in {path}: {missing}")
    manifest = ET.parse(APP / "AndroidManifest.xml").getroot()
    for node in manifest.findall("./application/*"):
        if node.tag not in {"activity", "service", "receiver", "provider"}:
            continue
        name = node.attrib.get(ANDROID + "name", "")
        qualified = "org.auroraaosp.interconnect" + name if name.startswith(".") else name
        if not (APP / "src" / (qualified.replace(".", "/") + ".java")).is_file():
            raise RuntimeError(f"Missing manifest component source: {qualified}")
        if name.endswith(("TransferJobService", "BackupScheduleService")):
            if node.attrib.get(ANDROID + "permission") != "android.permission.BIND_JOB_SERVICE":
                raise RuntimeError(f"Unprotected JobService: {name}")
    tests = ET.parse(APP / "tests/AndroidManifest.xml").getroot()
    instrumentation = tests.find("instrumentation")
    if instrumentation is None or instrumentation.attrib.get(ANDROID + "targetPackage") != manifest.attrib["package"]:
        raise RuntimeError("Test instrumentation target mismatch")
    print(f"PASS: Java syntax ({len(files)} app/test files), bilingual strings ({len(locales[0])}), manifest components and JobService permissions")
    print("Not verified: Android type checking, framework/native/SELinux compilation, instrumentation execution or device behavior")


if __name__ == "__main__":
    try:
        main()
    except (OSError, RuntimeError, ET.ParseError) as error:
        print(f"FAIL: {error}", file=sys.stderr)
        raise SystemExit(1)
