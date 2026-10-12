#!/usr/bin/env python3
"""Whitelist aurora_ksu_grant as a permissive domain on user builds.

Mirrors Voltage backuptool: unconditional `permissive` in the .te file plus
an entry in system/sepolicy/Android.bp permissive_domains_on_user_builds.
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

DOMAIN = "aurora_ksu_grant"


def ensure_in_list(text: str) -> tuple[str, bool]:
    changed = False

    # One-liner: permissive_domains_on_user_builds: ["backuptool"],
    def repl_one(m: re.Match[str]) -> str:
        nonlocal changed
        body = m.group(1)
        if DOMAIN in body:
            return m.group(0)
        items = [x.strip().strip('"') for x in body.split(",") if x.strip()]
        if DOMAIN not in items:
            items.append(DOMAIN)
            changed = True
        joined = ", ".join(f'"{x}"' for x in items)
        return f"permissive_domains_on_user_builds: [{joined}],"

    text2 = re.sub(
        r"permissive_domains_on_user_builds:\s*\[([^\]]*)\],",
        repl_one,
        text,
    )

    # Multi-line list already containing backuptool / recovery
    def repl_multi(m: re.Match[str]) -> str:
        nonlocal changed
        block = m.group(0)
        if DOMAIN in block:
            return block
        # Insert before closing ]
        changed = True
        return block.replace("\n    ],", f',\n        "{DOMAIN}",\n    ],', 1)

    text2 = re.sub(
        r"permissive_domains_on_user_builds:\s*\[\s*\n(?:\s*\"[^\"]+\",?\s*\n)+?\s*\],",
        repl_multi,
        text2,
    )

    # base_product_sepolicy has no whitelist but includes system_ext private
    marker = 'name: "base_product_sepolicy",'
    if marker in text2 and f'name: "base_product_sepolicy"' in text2:
        # Find the se_policy_binary { ... name: "base_product_sepolicy" ... }
        pat = re.compile(
            r'(se_policy_binary \{\n    name: "base_product_sepolicy",\n'
            r'    srcs: \[":base_product_sepolicy\.cil"\],\n'
            r'    product_specific: true,\n'
            r'    installable: false,\n)'
            r'(\})',
            re.M,
        )

        def add_base(m: re.Match[str]) -> str:
            nonlocal changed
            head = m.group(1)
            if "permissive_domains_on_user_builds" in head:
                return m.group(0)
            changed = True
            return (
                head
                + f'    permissive_domains_on_user_builds: ["backuptool", "{DOMAIN}"],\n'
                + m.group(2)
            )

        text2, n = pat.subn(add_base, text2, count=1)
        if n:
            pass

    return text2, changed


def ensure_compat_cil(text: str) -> tuple[str, bool]:
    """se_compat_test modules hardcode whitelist in compat_cil.go (not Android.bp)."""
    pat = re.compile(
        r"Permissive_domains_on_user_builds:\s*\[\]string\{([^}]*)\}"
    )
    m = pat.search(text)
    if not m:
        return text, False
    body = m.group(1)
    items = [x.strip().strip('"') for x in body.split(",") if x.strip()]
    if DOMAIN in items:
        return text, False
    items.append(DOMAIN)
    joined = ", ".join(f'"{x}"' for x in items)
    new = f"Permissive_domains_on_user_builds: []string{{{joined}}}"
    return text[: m.start()] + new + text[m.end() :], True


def main() -> None:
    if len(sys.argv) < 2:
        raise SystemExit("usage: patch_sepolicy_android_bp.py <SOURCE_DIR>")
    root = Path(sys.argv[1])
    bp = root / "system/sepolicy/Android.bp"
    if not bp.is_file():
        print(f"[ksu-grant] WARN: missing {bp}", file=sys.stderr)
    else:
        text = bp.read_text(encoding="utf-8")
        new, changed = ensure_in_list(text)
        if not changed:
            print("[ksu-grant] Android.bp already whitelists aurora_ksu_grant")
        else:
            bp.write_text(new, encoding="utf-8")
            print(f"[ksu-grant] whitelisted {DOMAIN} in {bp}")

    cil = root / "system/sepolicy/build/soong/compat_cil.go"
    if not cil.is_file():
        print(f"[ksu-grant] WARN: missing {cil}", file=sys.stderr)
        return
    text = cil.read_text(encoding="utf-8")
    new, changed = ensure_compat_cil(text)
    if not changed:
        print("[ksu-grant] compat_cil.go already whitelists aurora_ksu_grant")
        return
    cil.write_text(new, encoding="utf-8")
    print(f"[ksu-grant] whitelisted {DOMAIN} in {cil}")


if __name__ == "__main__":
    main()
