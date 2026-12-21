#!/usr/bin/env python3
"""Scan device trees, product outputs, or detector reports for Lineage/custom ROM
trace leaks and automatically update NEXTAOSP's bionic env-hide extra list.

Typical usage:
  # 1. Import detector report .txt files and update config + header
  python3 scripts/scan-lineage-trace-leaks.py \
      --report vintf_leaks.txt --report perm_leaks.txt --apply

  # 2. Scan a built out/target/product/<device> tree before packaging
  python3 scripts/scan-lineage-trace-leaks.py \
      --product-out "$OUT" --bionic-dir source-voltageos/bionic --apply

  # 3. Scan builder's device/vendor/hardware source tree
  python3 scripts/scan-lineage-trace-leaks.py \
      --source-dir source-voltageos --apply

  # 4. CI / pre-build check (exit 1 if unrecorded leaks exist)
  python3 scripts/scan-lineage-trace-leaks.py --product-out "$OUT" --check
"""

from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import sys
import xml.etree.ElementTree as ET
from pathlib import Path
from typing import Dict, Iterable, List, Optional, Set, Tuple

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_CONFIG = ROOT / "configs" / "nextaosp-env-hide-extra.json"
DEFAULT_HEADER = ROOT / "patches" / "nextaosp" / "env-hide" / "custom_rom_hide_extra.h"

# Case-insensitive ROM/Lineage markers searched in filenames, XML content, and props.
ROM_MARKERS = (
    "lineage",
    "voltage",
    "nextaosp",
    "auroraaosp",
    "auroraos",
    "crdroid",
    "aospa",
    "omnirom",
    "axion",
    "lunaris",
    "libremobileos",
    "protonaosp",
)

ROM_MARKER_RE = re.compile(
    r"(" + "|".join(re.escape(m) for m in ROM_MARKERS) + r")",
    re.IGNORECASE,
)

# Extract structured prefixes like "vendor.lineage.", "org.lineageos.", "com.voltageos."
# Note: use aurora(?:aosp|os) so Qualcomm's stock "org.codeaurora." is never matched.
PREFIX_TOKEN_RE = re.compile(
    r"\b((?:vendor|org|com|co|io|android)\.(?:[a-z0-9_]*?(?:lineage|voltage|nextaosp|aurora(?:aosp|os)|crdroid|aospa|omnirom|axion|lunaris|libremobileos)[a-z0-9_]*)\.)",
    re.IGNORECASE,
)

# Property names need a stricter matcher for "voltage" so hardware properties like
# bluetooth.hardware.power.operating_voltage_mv are not mistaken for VoltageOS.
PROP_ROM_MARKER_RE = re.compile(
    r"(?:lineage|nextaosp|auroraaosp|auroraos|crdroid|aospa|omnirom|axion|lunaris|libremobileos|protonaosp|(?:^|\.)voltage(?:os|version)?(?:\.|$))",
    re.IGNORECASE,
)

EXCLUDED_PREFIXES = {
    "org.codeaurora.",
}

# Detector report lines, e.g.:
#   /vendor/etc/vintf/manifest/vendor.lineage.health-service.default.xml -> vendor.lineage.health
#   /system_ext/etc/permissions/VoltageSetupWizard.xml -> org.lineageos.setupwizard -> android.permission.BACKUP
REPORT_LINE_RE = re.compile(r"^\s*(/[A-Za-z0-9_./+-]+)(?:\s*->\s*(.+))?$")

# Partitions and config subdirectories scanned inside --product-out.
PARTITIONS = ("system", "system_ext", "product", "vendor", "odm")
CONFIG_SUBDIRS = (
    "etc/vintf",
    "etc/vintf/manifest",
    "etc/permissions",
    "etc/sysconfig",
    "etc/init",
    "etc/selinux",
)

# PRODUCT_COPY_FILES pattern in device/vendor makefiles:
#   path/to/src.xml:$(TARGET_COPY_OUT_VENDOR)/etc/vintf/manifest/foo.xml
COPY_FILE_TARGET_RE = re.compile(
    r"\$\((?:TARGET_COPY_OUT_)?(SYSTEM_EXT|SYSTEM|VENDOR|PRODUCT|ODM)\)/(etc/(?:vintf(?:/manifest)?|permissions|sysconfig|init|selinux)/[^\s\\'\"]+)"
)

PROP_LINE_RE = re.compile(r"^\s*([a-zA-Z0-9_.-]+)\s*=")

# Built-in prefixes/keywords already present in custom_rom_hide.cpp (kept out of
# extra arrays to avoid redundant entries).
BUILTIN_PREFIXES = {
    "org.lineageos.",
    "org.libremobileos.",
    "com.crdroid.",
    "lineage-sdk",
    "lineagesettings",
    "co.aospa.",
    "com.android.axion.",
    "org.lunaris.",
    "org.omnirom.",
    "org.protonaosp.",
    "com.voltageos.",
    "org.voltageos.",
    "com.voltage.",
    "org.voltage.",
    "org.nextaosp.",
    "com.nextaosp.",
    "org.auroraaosp.",
    "org.auroraos.",
    "vendor.lineage.",
    "vendor.voltage.",
    "vendor.nextaosp.",
}

BUILTIN_KEYWORDS = {
    "lineage",
    "Lineage",
    "LINEAGE",
    "voltage",
    "Voltage",
    "VoltageOS",
    "VOLTAGE",
    "omnirom",
    "aospa",
    "nextaosp",
    "NEXTAOSP",
    "auroraaosp",
    "AuroraAOSP",
}

BUILTIN_PROP_PREFIXES = (
    "ro.voltage.",
    "ro.lineage.",
    "ro.nextaosp.",
    "ro.aurora",
)

BUILTIN_EMPTY_PROPS = {
    "ro.voltage.version",
    "ro.lineage.version",
    "ro.lineage.build.version",
    "org.voltage.version",
    "ro.voltageversion",
    "ro.modversion",
    "init.svc_debug_pid.adb_root",
    "init.svc.adb_root",
    "service.adb.root",
}


def c_escape(value: str) -> str:
    return value.replace("\\", "\\\\").replace('"', '\\"')


def load_config(path: Path) -> Dict[str, Set[str]]:
    data: Dict[str, Set[str]] = {
        "blocked_paths": set(),
        "filtered_xml_paths": set(),
        "artifact_prefixes": set(),
        "keywords": set(),
        "vintf_keywords": set(),
        "empty_props": set(),
    }
    if not path.exists():
        return data
    raw = json.loads(path.read_text(encoding="utf-8"))
    for key in data:
        vals = raw.get(key, [])
        if isinstance(vals, list):
            data[key].update(str(v).strip() for v in vals if str(v).strip())
    return data


def save_config(path: Path, data: Dict[str, Set[str]]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    payload = {
        "_comment": "Auto-maintained by scripts/scan-lineage-trace-leaks.py; merged into libc/bionic/custom_rom_hide_extra.h",
        "blocked_paths": sorted(data["blocked_paths"]),
        "filtered_xml_paths": sorted(data["filtered_xml_paths"]),
        "artifact_prefixes": sorted(data["artifact_prefixes"]),
        "keywords": sorted(data["keywords"]),
        "vintf_keywords": sorted(data["vintf_keywords"]),
        "empty_props": sorted(data["empty_props"]),
    }
    path.write_text(json.dumps(payload, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def render_header(data: Dict[str, Set[str]]) -> str:
    def fmt_pe(items: Iterable[str]) -> str:
        sorted_items = sorted(items)
        if not sorted_items:
            return "    /* none */"
        lines = [f'    PE("{c_escape(x)}"),' for x in sorted_items]
        return " \\\n".join(lines)

    def fmt_str(items: Iterable[str]) -> str:
        sorted_items = sorted(items)
        if not sorted_items:
            return "    /* none */"
        lines = [f'    "{c_escape(x)}",' for x in sorted_items]
        return " \\\n".join(lines)

    return (
        "/*\n"
        " * Auto-generated by scripts/scan-lineage-trace-leaks.py.\n"
        " * Extra Lineage / custom-ROM trace hide entries discovered from device trees,\n"
        " * product outputs, or detector leak reports.\n"
        " */\n"
        "#pragma once\n\n"
        "#define CUSTOM_ROM_HIDE_EXTRA_ARTIFACT_PREFIXES \\\n"
        f"{fmt_pe(data['artifact_prefixes'])}\n\n"
        "#define CUSTOM_ROM_HIDE_EXTRA_KEYWORDS \\\n"
        f"{fmt_pe(data['keywords'])}\n\n"
        "#define CUSTOM_ROM_HIDE_EXTRA_VINTF_KEYWORDS \\\n"
        f"{fmt_str(data['vintf_keywords'])}\n\n"
        "#define CUSTOM_ROM_HIDE_EXTRA_BLOCKED_PATHS \\\n"
        f"{fmt_str(data['blocked_paths'])}\n\n"
        "#define CUSTOM_ROM_HIDE_EXTRA_FILTERED_XML_PATHS \\\n"
        f"{fmt_str(data['filtered_xml_paths'])}\n\n"
        "#define CUSTOM_ROM_HIDE_EXTRA_EMPTY_PROPS \\\n"
        f"{fmt_str(data['empty_props'])}\n"
    )


def classify_xml_file(file_path: Path, runtime_path: str, content: str) -> str:
    """Return 'block' if the entire XML is ROM-specific, else 'filter'."""
    name = file_path.name
    if ROM_MARKER_RE.search(name):
        return "block"

    try:
        root = ET.fromstring(content)
    except ET.ParseError:
        return "filter"

    # VINTF manifest fragment: if every <hal> entry references a ROM marker, block whole file.
    hals = root.findall(".//hal")
    if hals:
        rom_hals = 0
        for hal in hals:
            text_blob = ET.tostring(hal, encoding="unicode")
            if ROM_MARKER_RE.search(text_blob):
                rom_hals += 1
        if rom_hals == len(hals):
            return "block"
        return "filter"

    # Permissions XML: if every <privapp-permissions> / <permissions> package is ROM-specific, block.
    priv_blocks = root.findall(".//privapp-permissions")
    if priv_blocks:
        rom_blocks = sum(
            1 for b in priv_blocks if ROM_MARKER_RE.search(b.attrib.get("package", ""))
        )
        if rom_blocks == len(priv_blocks):
            return "block"
        return "filter"

    # Default to content filtering for shared/mixed XML files.
    return "filter"


def harvest_tokens(text: str, findings: Dict[str, Set[str]]) -> None:
    for match in PREFIX_TOKEN_RE.finditer(text):
        prefix = match.group(1)
        if prefix not in BUILTIN_PREFIXES and prefix.lower() not in EXCLUDED_PREFIXES:
            findings["artifact_prefixes"].add(prefix)


def scan_report_file(report_path: Path, findings: Dict[str, Set[str]]) -> List[str]:
    notes: List[str] = []
    for raw_line in report_path.read_text(encoding="utf-8", errors="ignore").splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#"):
            continue
        m = REPORT_LINE_RE.match(line)
        if not m:
            continue
        runtime_path = m.group(1)
        rest = m.group(2) or ""
        basename = os.path.basename(runtime_path)

        # Normalize /system/system_ext/... -> /system_ext/... if needed
        if runtime_path.startswith("/system/system_ext/"):
            runtime_path = runtime_path[len("/system"):]

        harvest_tokens(basename + " " + rest, findings)

        if ROM_MARKER_RE.search(basename):
            findings["blocked_paths"].add(runtime_path)
            notes.append(f"[report:block] {runtime_path}")
        elif runtime_path.endswith(".xml"):
            findings["filtered_xml_paths"].add(runtime_path)
            notes.append(f"[report:filter-xml] {runtime_path}")
        else:
            findings["blocked_paths"].add(runtime_path)
            notes.append(f"[report:block] {runtime_path}")
    return notes


def scan_product_out(product_out: Path, findings: Dict[str, Set[str]]) -> List[str]:
    notes: List[str] = []
    for part in PARTITIONS:
        part_root = product_out / part
        if not part_root.is_dir():
            continue

        # 1. Scan config directories
        for subdir in CONFIG_SUBDIRS:
            d = part_root / subdir
            if not d.is_dir():
                continue
            for entry in sorted(d.iterdir()):
                if not entry.is_file():
                    continue
                runtime_path = f"/{part}/{subdir}/{entry.name}"
                try:
                    content = entry.read_text(encoding="utf-8", errors="ignore")
                except OSError:
                    continue

                name_hit = bool(ROM_MARKER_RE.search(entry.name))
                content_hit = bool(ROM_MARKER_RE.search(content))
                if not name_hit and not content_hit:
                    continue

                harvest_tokens(entry.name + "\n" + content, findings)

                if entry.suffix == ".xml":
                    action = classify_xml_file(entry, runtime_path, content)
                    if action == "block":
                        findings["blocked_paths"].add(runtime_path)
                        notes.append(f"[out:block] {runtime_path}")
                    else:
                        findings["filtered_xml_paths"].add(runtime_path)
                        notes.append(f"[out:filter-xml] {runtime_path}")
                elif name_hit:
                    findings["blocked_paths"].add(runtime_path)
                    notes.append(f"[out:block] {runtime_path}")

        # 2. Scan build.prop for leaked ROM properties
        for prop_file in (part_root / "build.prop", part_root / "etc" / "build.prop"):
            if not prop_file.is_file():
                continue
            for raw_line in prop_file.read_text(encoding="utf-8", errors="ignore").splitlines():
                if raw_line.startswith("#"):
                    continue
                pm = PROP_LINE_RE.match(raw_line)
                if not pm:
                    continue
                prop_name = pm.group(1)
                if not PROP_ROM_MARKER_RE.search(prop_name):
                    continue
                if prop_name in BUILTIN_EMPTY_PROPS or prop_name.startswith(BUILTIN_PROP_PREFIXES):
                    continue
                findings["empty_props"].add(prop_name)
                notes.append(f"[out:prop] {prop_name}")
    return notes


def scan_source_tree(source_dir: Path, findings: Dict[str, Set[str]]) -> List[str]:
    notes: List[str] = []
    scan_roots = [source_dir / d for d in ("device", "vendor", "hardware") if (source_dir / d).is_dir()]
    for scan_root in scan_roots:
        for dirpath, dirnames, filenames in os.walk(scan_root):
            # Prune VCS and build directories
            dirnames[:] = [
                d for d in dirnames if d not in (".git", ".repo", "out", "__pycache__")
            ]
            for fname in filenames:
                fpath = Path(dirpath) / fname
                if fname.endswith((".mk", ".bp")):
                    try:
                        text = fpath.read_text(encoding="utf-8", errors="ignore")
                    except OSError:
                        continue
                    for cm in COPY_FILE_TARGET_RE.finditer(text):
                        part = cm.group(1).lower()
                        rel = cm.group(2)
                        runtime_path = f"/{part}/{rel}"
                        if ROM_MARKER_RE.search(os.path.basename(runtime_path)):
                            findings["blocked_paths"].add(runtime_path)
                            harvest_tokens(runtime_path, findings)
                            notes.append(f"[src:copy] {runtime_path} ({fpath.relative_to(source_dir)})")
                elif fname.endswith(".xml") and ROM_MARKER_RE.search(fname):
                    try:
                        text = fpath.read_text(encoding="utf-8", errors="ignore")
                    except OSError:
                        continue
                    harvest_tokens(fname + "\n" + text, findings)
                    # Infer runtime path for VINTF manifest fragments named vendor.lineage.*.xml
                    if fname.startswith("vendor.lineage.") and "<manifest" in text:
                        runtime_path = f"/vendor/etc/vintf/manifest/{fname}"
                        findings["blocked_paths"].add(runtime_path)
                        notes.append(f"[src:vintf] {runtime_path} ({fpath.relative_to(source_dir)})")
    return notes


def diff_findings(
    existing: Dict[str, Set[str]], discovered: Dict[str, Set[str]]
) -> Dict[str, Set[str]]:
    added: Dict[str, Set[str]] = {}
    for key in existing:
        delta = discovered[key] - existing[key]
        if delta:
            added[key] = delta
    return added


def main(argv: Optional[List[str]] = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--report", action="append", default=[], help="Detector leak report .txt file (repeatable)")
    parser.add_argument("--product-out", type=Path, help="Built out/target/product/<device> directory to scan")
    parser.add_argument("--source-dir", type=Path, help="AOSP/VoltageOS source tree root (scans device/vendor/hardware)")
    parser.add_argument("--config", type=Path, default=DEFAULT_CONFIG, help=f"Extra hide JSON config (default: {DEFAULT_CONFIG})")
    parser.add_argument("--header", type=Path, default=DEFAULT_HEADER, help=f"Generated C++ header (default: {DEFAULT_HEADER})")
    parser.add_argument("--bionic-dir", type=Path, help="Optional bionic repo path to also copy custom_rom_hide_extra.h into")
    parser.add_argument("--apply", action="store_true", help="Write merged config JSON and regenerate C++ header")
    parser.add_argument("--check", action="store_true", help="Exit with code 1 if unrecorded leaks are discovered")
    parser.add_argument("--verbose", "-v", action="store_true", help="Print every matched leak line")
    args = parser.parse_args(argv)

    if not args.report and not args.product_out and not args.source_dir:
        parser.error("Provide at least one of --report, --product-out, or --source-dir")

    existing = load_config(args.config)
    discovered: Dict[str, Set[str]] = {k: set() for k in existing}
    notes: List[str] = []

    for rep in args.report:
        rp = Path(rep)
        if not rp.is_file():
            print(f"[scan-lineage-leaks] ERROR: report not found: {rp}", file=sys.stderr)
            return 2
        notes.extend(scan_report_file(rp, discovered))

    if args.product_out:
        if not args.product_out.is_dir():
            print(f"[scan-lineage-leaks] ERROR: product-out not found: {args.product_out}", file=sys.stderr)
            return 2
        notes.extend(scan_product_out(args.product_out, discovered))

    if args.source_dir:
        if not args.source_dir.is_dir():
            print(f"[scan-lineage-leaks] ERROR: source-dir not found: {args.source_dir}", file=sys.stderr)
            return 2
        notes.extend(scan_source_tree(args.source_dir, discovered))

    if args.verbose:
        for n in notes:
            print(n)

    added = diff_findings(existing, discovered)
    total_added = sum(len(v) for v in added.values())
    print(f"[scan-lineage-leaks] Scanned {len(notes)} leak signal(s); {total_added} new entry/entries.")
    for key, vals in added.items():
        for v in sorted(vals):
            print(f"  + [{key}] {v}")

    if args.apply:
        merged = {k: existing[k] | discovered[k] for k in existing}
        save_config(args.config, merged)
        header_text = render_header(merged)
        args.header.parent.mkdir(parents=True, exist_ok=True)
        args.header.write_text(header_text, encoding="utf-8")
        print(f"[scan-lineage-leaks] Updated config: {args.config}")
        print(f"[scan-lineage-leaks] Generated header: {args.header}")
        if args.bionic_dir:
            dest = args.bionic_dir / "libc" / "bionic" / "custom_rom_hide_extra.h"
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(args.header, dest)
            print(f"[scan-lineage-leaks] Installed header to bionic: {dest}")

    if args.check and total_added > 0:
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
