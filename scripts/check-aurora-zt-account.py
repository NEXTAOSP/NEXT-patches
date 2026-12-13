#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Static checks for the Aurora ZeroTier Account server and Android app.

This does not replace the Android build or a device test. It catches broken
resource references, manifest/policy mismatches and accidental plaintext logs
before a full build.
"""

from __future__ import annotations

import argparse
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
FEATURE = ROOT / "vendor/auroraos/zt-account"
APP = FEATURE / "app"
SERVER = FEATURE / "server"
PROXY = ROOT / "vendor/auroraos/proxy"
STAGED_SEAPP = (
    ROOT
    / "source/vendor/aurora-interconnect/zerotier/retention-hal"
    / "sepolicy/system_ext_private/seapp_contexts"
)
VENDOR_SEAPP = (
    ROOT
    / "vendor/auroraos/interconnect/zerotier-retention"
    / "sepolicy/system_ext_private/seapp_contexts"
)
PACKAGE = "org.auroraaosp.ztaccount"


def fail(message: str) -> None:
    raise SystemExit(f"FAIL: {message}")


def parse_xml(path: Path) -> ET.Element:
    try:
        return ET.parse(path).getroot()
    except ET.ParseError as error:
        fail(f"{path}: {error}")


def collect_resources() -> dict[str, set[str]]:
    resources: dict[str, set[str]] = {
        "string": set(),
        "id": set(),
        "style": set(),
        "drawable": set(),
        "mipmap": set(),
        "color": set(),
        "bool": set(),
        "layout": set(),
    }
    for values in (APP / "res/values", APP / "res/values-zh-rCN"):
        for file in values.glob("*.xml"):
            root = parse_xml(file)
            for child in root:
                tag = child.tag
                if tag == "string":
                    name = child.attrib.get("name")
                    if name:
                        resources["string"].add(name)
                elif tag == "style":
                    name = child.attrib.get("name")
                    if name:
                        resources["style"].add(name)
                elif tag == "color":
                    name = child.attrib.get("name")
                    if name:
                        resources["color"].add(name)
                elif tag == "bool":
                    name = child.attrib.get("name")
                    if name:
                        resources["bool"].add(name)
    for file in (APP / "res/layout").glob("*.xml"):
        resources["layout"].add(file.stem)
        root = parse_xml(file)
        for node in root.iter():
            for key, identifier in node.attrib.items():
                if (key == "id" or key.endswith("}id")) and identifier.startswith("@+id/"):
                    resources["id"].add(identifier.removeprefix("@+id/"))
    for directory, kind in (
        (APP / "res/drawable", "drawable"),
        (APP / "res/mipmap-anydpi-v26", "mipmap"),
    ):
        for file in directory.glob("*"):
            if file.suffix in {".xml", ".png", ".webp", ".jpg"}:
                resources[kind].add(file.stem)
    return resources


def check_resource_references(resources: dict[str, set[str]]) -> None:
    pattern = re.compile(r"@(string|id|style|drawable|mipmap|color|bool|layout)/(\w+)")
    for file in list((APP / "res").rglob("*.xml")):
        text = file.read_text()
        for kind, name in pattern.findall(text):
            if name not in resources[kind]:
                fail(f"{file}: missing @{kind}/{name}")
    kotlin = re.compile(r"R\.(string|id|layout|style|drawable|mipmap|color|bool)\.(\w+)")
    for file in (APP / "src/main/kotlin").rglob("*.kt"):
        text = file.read_text()
        for kind, name in kotlin.findall(text):
            if name not in resources[kind]:
                fail(f"{file}: missing R.{kind}.{name}")


def check_string_parity() -> None:
    def names(path: Path) -> set[str]:
        root = parse_xml(path)
        return {
            node.attrib["name"]
            for node in root
            if node.tag == "string" and "name" in node.attrib
        }

    english = names(APP / "res/values/strings.xml")
    chinese = names(APP / "res/values-zh-rCN/strings.xml")
    if english != chinese:
        missing = english - chinese
        extra = chinese - english
        fail(f"string parity mismatch; missing zh={sorted(missing)} extra zh={sorted(extra)}")


def android_attr(node: ET.Element, name: str) -> str | None:
    for key, value in node.attrib.items():
        if key == name or key.endswith("}" + name):
            return value
    return None


def check_manifest() -> None:
    root = parse_xml(APP / "AndroidManifest.xml")
    if root.attrib.get("package") != PACKAGE:
        fail("manifest package mismatch")
    permissions = {
        android_attr(node, "name")
        for node in root
        if node.tag == "uses-permission"
    }
    for permission in (
        "android.permission.INTERNET",
        "android.permission.READ_PHONE_STATE",
        "android.permission.READ_PRIVILEGED_PHONE_STATE",
        "android.permission.RECEIVE_BOOT_COMPLETED",
    ):
        if permission not in permissions:
            fail(f"manifest missing {permission}")
    application = root.find("application")
    if application is None:
        fail("manifest has no application")
    services = {
        android_attr(node, "name")
        for node in application
        if node.tag == "service"
    }
    receivers = {
        android_attr(node, "name")
        for node in application
        if node.tag == "receiver"
    }
    if ".AutoJoinJobService" not in services:
        fail("manifest missing AutoJoinJobService")
    if ".BootReceiver" not in receivers:
        fail("manifest missing BootReceiver")

    permissions_xml = APP / "privapp-permissions-aurora-ztaccount.xml"
    root = parse_xml(permissions_xml)
    if root.tag != "permissions":
        fail("invalid privapp permission file")
    for node in root.findall("privapp-permissions"):
        if node.attrib.get("package") != PACKAGE:
            fail("privapp permission package mismatch")


def check_proxy_integration() -> None:
    store = PROXY / "app/src/main/kotlin/org/auroraaosp/proxy/account/AccountStore.kt"
    if not store.exists():
        fail(f"missing {store}")
    text = store.read_text()
    for required in (
        "https://103.11.76.29/aurorazt",
        "343491e1639c781b9fcc047fd3c673f7c6ca359c44ffb59f63afd210bebbb432",
    ):
        if required not in text:
            fail(f"AccountStore.kt missing {required}")
    manifest = (PROXY / "app/AndroidManifest.xml").read_text()
    for permission in ("READ_PHONE_STATE", "READ_PRIVILEGED_PHONE_STATE"):
        if permission not in manifest:
            fail(f"proxy manifest missing {permission}")
    privapp = (PROXY / "init/privapp-permissions-aurora-proxy.xml").read_text()
    for permission in ("READ_PHONE_STATE", "READ_PRIVILEGED_PHONE_STATE"):
        if permission not in privapp:
            fail(f"proxy privapp allowlist missing {permission}")
    activity = (PROXY / "app/src/main/kotlin/org/auroraaosp/proxy/ui/ProxyActivity.kt").read_text()
    if "ZeroTierAccountPanel" not in activity or "accountSection" not in activity:
        fail("proxy activity does not expose the account section")
    service = (PROXY / "app/src/main/kotlin/org/auroraaosp/proxy/service/ProxyService.kt").read_text()
    if "ZeroTierAccountClient" not in service or "AccountStore" not in service:
        fail("proxy boot receiver does not restore the account config")


def check_android_bp() -> None:
    text = (APP / "Android.bp").read_text()
    for required in (
        "name: \"AuroraZTAccount\"",
        "privileged: true",
        "system_ext_specific: true",
        "certificate: \"platform\"",
        "aurora_zerotier_system_interface-java",
        "aurora-zt-account-privapp-permissions",
    ):
        if required not in text:
            fail(f"Android.bp missing {required}")


def check_sepolicy() -> None:
    line = (
        f"user=_app seinfo=platform name={PACKAGE} isPrivApp=true "
        "domain=aurora_interconnect_app type=app_data_file levelFrom=user"
    )
    for path in (VENDOR_SEAPP, STAGED_SEAPP):
        if not path.exists():
            fail(f"missing {path}")
        if line not in path.read_text():
            fail(f"{path}: missing {PACKAGE} seapp mapping")


def check_no_plaintext_logs() -> None:
    for file in (APP / "src/main/kotlin").rglob("*.kt"):
        for number, line in enumerate(file.read_text().splitlines(), 1):
            if re.search(r"Log\.[vdiew]\(", line) and re.search(r"imei|serial|identity|password|token", line, re.I):
                fail(f"{file}:{number}: possible plaintext secret log")


def check_aidl_usage() -> None:
    """The staged interface may lag the vendor interface; do not call extra methods."""
    interface = (
        ROOT
        / "source/vendor/aurora-interconnect/zerotier/system-network/aidl"
        / "org/auroraaosp/interconnect/system/IZeroTierSystem.aidl"
    )
    if not interface.exists():
        return
    for file in (APP / "src/main/kotlin").rglob("*.kt"):
        source = file.read_text()
        for method in ("getLastError",):
            if method in source:
                fail(f"{file}: uses {method} which is not in the staged AIDL")


def run_server_checks() -> None:
    go = ROOT / "source/prebuilts/go/linux-x86/bin/go"
    if not go.exists():
        go = Path("go")
    env = os.environ.copy()
    env["GOCACHE"] = str(ROOT / ".work/gocache-zt-account")
    env["GOTMPDIR"] = str(ROOT / ".work/tmp")
    env["PATH"] = str(Path(go).parent) + os.pathsep + env.get("PATH", "")
    for command in (
        [str(go), "test", "./..."],
        [str(go), "vet", "./..."],
        ["node", "--check", "web/envelope.mjs"],
        ["node", "--check", "web/app.mjs"],
        ["node", "web_test.mjs"],
    ):
        result = subprocess.run(command, cwd=SERVER, env=env)
        if result.returncode != 0:
            fail(f"command failed: {' '.join(command)}")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--skip-server", action="store_true", help="skip Go/Node tests")
    args = parser.parse_args()
    resources = collect_resources()
    check_resource_references(resources)
    check_string_parity()
    check_manifest()
    check_android_bp()
    check_proxy_integration()
    check_sepolicy()
    check_no_plaintext_logs()
    check_aidl_usage()
    if not args.skip_server:
        run_server_checks()
    print("Aurora ZeroTier Account static checks passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
