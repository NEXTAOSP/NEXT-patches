#!/usr/bin/env python3
"""
Validates and packages AuroraAOSP Prism extreme QS & Notification themes into `.prism` archives.

Usage:
  python3 scripts/build-prism-qs-themes.py
  python3 scripts/build-prism-qs-themes.py --output-dir out/prism-packs
  python3 scripts/build-prism-qs-themes.py --stage-adb win10-metro-qs
"""

import argparse
import json
import subprocess
import sys
import zipfile
from pathlib import Path

MAX_SHADER_BYTES = 32 * 1024
REQUIRED_THEME_FILES = [
    "manifest.json",
    "archetype.json",
    "tokens.json",
    "motion.json",
    "properties.json",
    "system/qs_panel.json",
    "system/notifications.json",
]


def validate_theme(theme_dir: Path) -> list[str]:
    errors: list[str] = []
    for rel in REQUIRED_THEME_FILES:
        p = theme_dir / rel
        if not p.is_file():
            errors.append(f"[{theme_dir.name}] missing required file: {rel}")
            continue
        try:
            json.loads(p.read_text(encoding="utf-8"))
        except Exception as exc:
            errors.append(f"[{theme_dir.name}] invalid JSON in {rel}: {exc}")

    qs_path = theme_dir / "system/qs_panel.json"
    if qs_path.is_file():
        qs = json.loads(qs_path.read_text(encoding="utf-8"))
        re_cfg = qs.get("renderEngine", {})
        for key in ("regionGlassShader", "cardSurfaceShader", "edgeSweepShader"):
            shader_rel = re_cfg.get(key)
            if shader_rel:
                sp = theme_dir / shader_rel
                if not sp.is_file():
                    errors.append(f"[{theme_dir.name}] missing shader {key}: {shader_rel}")
                else:
                    raw = sp.read_bytes()
                    if len(raw) == 0 or len(raw) > MAX_SHADER_BYTES:
                        errors.append(f"[{theme_dir.name}] shader {shader_rel} violates 32 KiB limit")
                    if b"\x00" in raw or b"main(" not in raw:
                        errors.append(f"[{theme_dir.name}] shader {shader_rel} missing main() or has NUL")

        compat = qs.get("lockscreenCompat", {})
        if not compat.get("disableGlassOnAod", False):
            errors.append(f"[{theme_dir.name}] lockscreenCompat.disableGlassOnAod must be true")
        if not compat.get("zeroBlurOnDoze", False):
            errors.append(f"[{theme_dir.name}] lockscreenCompat.zeroBlurOnDoze must be true")

    return errors


def build_prism_pack(theme_dir: Path, output_dir: Path) -> Path:
    output_dir.mkdir(parents=True, exist_ok=True)
    out_zip = output_dir / f"{theme_dir.name}.prism"
    with zipfile.ZipFile(out_zip, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for file_path in sorted(theme_dir.rglob("*")):
            if file_path.is_file():
                arcname = file_path.relative_to(theme_dir).as_posix()
                zf.write(file_path, arcname)
    return out_zip


def stage_via_adb(theme_dir: Path) -> None:
    cmds = [
        ["adb", "root"],
        ["adb", "shell", "mkdir -p /data/system/prism/active/system /data/system/prism/active/shaders"],
        ["adb", "push", str(theme_dir / "system/qs_panel.json"), "/data/system/prism/active/system/qs_panel.json"],
        ["adb", "push", str(theme_dir / "system/notifications.json"), "/data/system/prism/active/system/notifications.json"],
    ]
    shaders_dir = theme_dir / "shaders"
    if shaders_dir.is_dir():
        for sp in sorted(shaders_dir.glob("*.agsl")):
            cmds.append(["adb", "push", str(sp), f"/data/system/prism/active/shaders/{sp.name}"])
    cmds.append([
        "adb",
        "shell",
        "chmod -R a+rX /data/system/prism/active && rm -f /data/system/prism/safe_mode.flag && date +%s > /data/system/prism/generation.txt",
    ])
    for cmd in cmds:
        subprocess.run(cmd, check=True)


def main() -> int:
    parser = argparse.ArgumentParser(description="Validate and build AuroraAOSP Prism QS theme packs.")
    parser.add_argument(
        "--themes-root",
        type=Path,
        default=Path(__file__).resolve().parent.parent / "patches/aurora/prism-qs-themes/themes",
    )
    parser.add_argument(
        "--output-dir",
        type=Path,
        default=Path(__file__).resolve().parent.parent / "out/prism-qs-packs",
    )
    parser.add_argument("--stage-adb", type=str, default=None, help="Theme folder name to push directly to /data/system/prism/active via adb")
    args = parser.parse_args()

    theme_dirs = sorted(p for p in args.themes_root.iterdir() if p.is_dir())
    if not theme_dirs:
        print(f"No theme directories found in {args.themes_root}", file=sys.stderr)
        return 1

    all_errors: list[str] = []
    for td in theme_dirs:
        all_errors.extend(validate_theme(td))

    if all_errors:
        for err in all_errors:
            print("ERROR:", err, file=sys.stderr)
        return 1

    for td in theme_dirs:
        pack = build_prism_pack(td, args.output_dir)
        with zipfile.ZipFile(pack, "r") as zf:
            names = zf.namelist()
        print(f"BUILT {pack} ({pack.stat().st_size} bytes, {len(names)} entries)")

    if args.stage_adb:
        target = args.themes_root / args.stage_adb
        if not target.is_dir():
            print(f"Unknown theme: {args.stage_adb}", file=sys.stderr)
            return 1
        stage_via_adb(target)
        print(f"Staged {args.stage_adb} to device via adb.")

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
