#!/usr/bin/env python3
"""Align Rising Launcher3 ProtoLog genrules with Voltage protologtool CLI."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: Axion ProtoLog genrule (Voltage protologtool)"

RISING_BLOCK = '''java_genrule {
    name: "launcher-quickstep-processed-protolog-src",
    srcs: [
        ":protolog-impl",
        ":launcher-quickstep-unprocessed-protolog-src",
        ":launcher-quickstep_protolog-groups",
    ],
    tools: ["protologtool"],
    cmd: "$(location protologtool) transform-protolog-calls " +
        "--protolog-class com.android.internal.protolog.common.ProtoLog " +
        "--loggroups-class com.android.quickstep.util.QuickstepProtoLogGroup " +
        "--loggroups-jar $(location :launcher-quickstep_protolog-groups) " +
        "--viewer-config-file-path /system_ext/etc/launcher.quickstep.protolog.pb " +
        "--output-srcjar $(out) " +
        "$(locations :launcher-quickstep-unprocessed-protolog-src)",
    out: ["launcher.quickstep.protolog.srcjar"],
}

java_genrule {
    name: "gen-launcher.quickstep.protolog.pb",
    srcs: [
        ":launcher-quickstep-unprocessed-protolog-src",
        ":launcher-quickstep_protolog-groups",
    ],
    tools: ["protologtool"],
    cmd: "$(location protologtool) generate-viewer-config " +
        "--protolog-class com.android.internal.protolog.common.ProtoLog " +
        "--loggroups-class com.android.quickstep.util.QuickstepProtoLogGroup " +
        "--loggroups-jar $(location :launcher-quickstep_protolog-groups) " +
        "--viewer-config-type proto " +
        "--viewer-config $(out) " +
        "$(locations :launcher-quickstep-unprocessed-protolog-src)",
    out: ["launcher.quickstep.protolog.pb"],
}
'''

VOLTAGE_BLOCK = f'''// {MARKER}
java_genrule {{
    name: "launcher-quickstep-processed-protolog-src",
    srcs: [
        ":protolog-impl",
        ":launcher-quickstep-unprocessed-protolog-src",
        ":launcher-quickstep_protolog-groups",
    ],
    tools: [
        "protologtool",
        "soong_javac_wrapper",
    ],
    cmd: "$(location protologtool) transform-protolog-calls " +
        "--protolog-class com.android.internal.protolog.common.ProtoLog " +
        "--loggroups-class com.android.quickstep.util.QuickstepProtoLogGroup " +
        "--loggroups-jar $(location :launcher-quickstep_protolog-groups) " +
        "--viewer-config-file-path /system_ext/etc/launcher.quickstep.protolog.pb " +
        "--output-srcjar $(out) " +
        "--javac-wrapper-path $(location soong_javac_wrapper) " +
        "$(locations :launcher-quickstep-unprocessed-protolog-src)",
    out: ["launcher.quickstep.protolog.srcjar"],
}}

java_genrule {{
    name: "gen-launcher.quickstep.protolog.pb",
    srcs: [
        ":launcher-quickstep-unprocessed-protolog-src",
        ":launcher-quickstep_protolog-groups",
    ],
    tools: [
        "protologtool",
        "soong_javac_wrapper",
    ],
    cmd: "$(location protologtool) generate-viewer-config " +
        "--protolog-class com.android.internal.protolog.common.ProtoLog " +
        "--loggroups-class com.android.quickstep.util.QuickstepProtoLogGroup " +
        "--loggroups-jar $(location :launcher-quickstep_protolog-groups) " +
        "--viewer-config $(out) " +
        "--javac-wrapper-path $(location soong_javac_wrapper) " +
        "$(locations :launcher-quickstep-unprocessed-protolog-src)",
    out: ["launcher.quickstep.protolog.pb"],
}}
'''


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <Launcher3 root>")
    path = Path(sys.argv[1]) / "Android.bp"
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[axion-protolog-bp] skip {path}")
        return
    if RISING_BLOCK not in text:
        # Already Voltage-like or drifted
        if "--viewer-config-type proto" not in text and "soong_javac_wrapper" in text:
            print(f"[axion-protolog-bp] already Voltage-shaped {path}")
            return
        raise SystemExit(f"{path}: Rising ProtoLog genrule block not found")
    path.write_text(text.replace(RISING_BLOCK, VOLTAGE_BLOCK, 1), encoding="utf-8")
    print(f"[axion-protolog-bp] patched {path}")


if __name__ == "__main__":
    main()
