#!/usr/bin/env python3
"""Whitelist aurora_ksu_grant as a permissive domain on user builds.

Adapted from the PenguinAOSP port: uwuAOSP lacks Voltage's existing backuptool
whitelist entries, so inject the property into the relevant se_policy_binary /
precompiled blocks, and into compat_cil.go CreateModule when missing.
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

DOMAIN = "aurora_ksu_grant"
MARKER = "// AuroraAOSP: ksu-grant permissive whitelist"


def _append_domain_to_list_body(body: str) -> tuple[str, bool]:
    items = [x.strip().strip('"') for x in body.split(",") if x.strip()]
    if DOMAIN in items:
        return body, False
    items.append(DOMAIN)
    return ", ".join(f'"{x}"' for x in items), True


def ensure_in_list(text: str) -> tuple[str, bool]:
    changed = False

    def repl_one(m: re.Match[str]) -> str:
        nonlocal changed
        joined, did = _append_domain_to_list_body(m.group(1))
        if not did:
            return m.group(0)
        changed = True
        return f"permissive_domains_on_user_builds: [{joined}],"

    text2 = re.sub(
        r"permissive_domains_on_user_builds:\s*\[([^\]]*)\],",
        repl_one,
        text,
    )

    # Inject into named binaries that lack the property entirely (UwU baseline).
    inject_names = (
        "precompiled_sepolicy_without_vendor",
        "precompiled_sepolicy",
        "sepolicy.recovery",
        "base_product_sepolicy",
    )
    for name in inject_names:
        # Match the property block opening through its closing } before next top-level
        pat = re.compile(
            rf'(se_policy_binary|{re.escape("precompiled_se_policy_binary")}) \{{\n'
            rf'    name: "{re.escape(name)}",\n'
            rf'(.*?)\n\}}',
            re.S,
        )

        def inject(m: re.Match[str], _name: str = name) -> str:
            nonlocal changed
            head, body = m.group(1), m.group(2)
            block = m.group(0)
            if "permissive_domains_on_user_builds" in block:
                return block
            # Insert before closing brace
            changed = True
            return (
                f"{head} {{\n    name: \"{_name}\",\n{body}\n"
                f'    permissive_domains_on_user_builds: ["{DOMAIN}"],\n}}'
            )

        text2, n = pat.subn(inject, text2, count=1)
        if n:
            pass

    return text2, changed


def ensure_compat_cil(text: str) -> tuple[str, bool]:
    """Ensure CreateModule sets Permissive_domains_on_user_builds including DOMAIN."""
    # Already has field with our domain
    if f'"{DOMAIN}"' in text and "Permissive_domains_on_user_builds" in text:
        # still ensure DOMAIN is in the list
        pat = re.compile(
            r"Permissive_domains_on_user_builds:\s*\[\]string\{([^}]*)\}"
        )
        m = pat.search(text)
        if m:
            joined, did = _append_domain_to_list_body(m.group(1))
            if not did:
                return text, False
            new = f"Permissive_domains_on_user_builds: []string{{{joined}}}"
            return text[: m.start()] + new + text[m.end() :], True
        return text, False

    # No field — inject into policyBinaryProperties literal in createCompatTestModule
    needle = (
        "\t}, &policyBinaryProperties{\n"
        "\t\tSrcs:              srcs,\n"
        "\t\tIgnore_neverallow: proptools.BoolPtr(true),\n"
        "\t\tInstallable:       proptools.BoolPtr(false),\n"
        "\t})"
    )
    repl = (
        "\t}, &policyBinaryProperties{\n"
        "\t\tSrcs:              srcs,\n"
        "\t\tIgnore_neverallow: proptools.BoolPtr(true),\n"
        "\t\tInstallable:       proptools.BoolPtr(false),\n"
        f"\t\t// {MARKER}\n"
        f'\t\tPermissive_domains_on_user_builds: []string{{"{DOMAIN}"}},\n'
        "\t})"
    )
    if needle not in text:
        # try without tabs variation
        needle2 = (
            "}, &policyBinaryProperties{\n"
            "\t\tSrcs:              srcs,\n"
            "\t\tIgnore_neverallow: proptools.BoolPtr(true),\n"
            "\t\tInstallable:       proptools.BoolPtr(false),\n"
            "\t})"
        )
        if needle2 not in text:
            return text, False
        text = text.replace(needle2, repl.lstrip("\t").replace("\t},", "},", 1), 1)
        return text, True
    return text.replace(needle, repl, 1), True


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
