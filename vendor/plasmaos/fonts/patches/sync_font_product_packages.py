#!/usr/bin/env python3
"""Register all Font* / ClockFont* overlays from vendor/extras in config.mk."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "# PlasmaOS: auto font overlay packages"


def has_build_file(overlay_dir: Path) -> bool:
    return (overlay_dir / "Android.bp").is_file() or (overlay_dir / "Android.mk").is_file()


def overlay_names(themes_dir: Path, prefix: str) -> list[str]:
    if not themes_dir.is_dir():
        return []
    return sorted(
        child.name
        for child in themes_dir.iterdir()
        if child.is_dir()
        and child.name.startswith(prefix)
        and child.name.endswith("Overlay")
        and has_build_file(child)
    )


def format_pkg_line(pkg: str, is_last: bool) -> str:
    suffix = "" if is_last else " \\"
    return f"    {pkg}{suffix}"


def replace_section(lines: list[str], start_prefix: str, end_prefix: str, new_pkgs: list[str]) -> list[str]:
    start = next(i for i, line in enumerate(lines) if line.strip().startswith(start_prefix))
    end = start
    while end < len(lines):
        stripped = lines[end].strip()
        if stripped.startswith(end_prefix) or stripped.startswith(start_prefix[: len(start_prefix) - 5]):
            if end > start and not stripped.startswith("ClockFont") and not stripped.startswith("Font"):
                break
        if end > start and stripped.startswith("Font") and not stripped.startswith(start_prefix[:4]):
            break
        if end > start and not (stripped.startswith("ClockFont") or stripped.startswith("Font")):
            break
        end += 1
    # end points to first line after clock/font run
    if start_prefix.startswith("ClockFont"):
        while end < len(lines) and lines[end].strip().startswith("ClockFont"):
            end += 1
    else:
        while end < len(lines) and lines[end].strip().startswith("Font"):
            end += 1

    new_lines = [format_pkg_line(pkg, i == len(new_pkgs) - 1) + "\n" for i, pkg in enumerate(new_pkgs)]
    return lines[:start] + new_lines + lines[end:]


def patch_config_mk(config_mk: Path, extras: Path) -> None:
    lines = config_mk.read_text(encoding="utf-8").splitlines(keepends=True)

    font_pkgs = overlay_names(extras / "themes/fonts", "Font")
    plasma_fonts = Path(__file__).resolve().parents[1]
    for child in sorted(plasma_fonts.iterdir()):
        if (
            child.is_dir()
            and child.name.startswith("Font")
            and child.name.endswith("Overlay")
            and has_build_file(child)
            and child.name not in font_pkgs
        ):
            font_pkgs.append(child.name)
    font_pkgs = sorted(set(font_pkgs))

    clock_pkgs = overlay_names(extras / "themes/lockscreenclockfonts", "ClockFont")

    # Find clock section start
    clock_start = next(i for i, l in enumerate(lines) if l.strip().startswith("ClockFont"))
    clock_end = clock_start
    while clock_end < len(lines) and lines[clock_end].strip().startswith("ClockFont"):
        clock_end += 1
    clock_lines = [
        format_pkg_line(pkg, i == len(clock_pkgs) - 1 and not font_pkgs) + "\n"
        for i, pkg in enumerate(clock_pkgs)
    ]
    lines = lines[:clock_start] + clock_lines + lines[clock_end:]

    font_start = next(i for i, l in enumerate(lines) if l.strip().startswith("Font") and "Overlay" in l)
    font_end = font_start
    while font_end < len(lines) and lines[font_end].strip().startswith("Font"):
        font_end += 1
    font_lines = [format_pkg_line(pkg, i == len(font_pkgs) - 1) + "\n" for i, pkg in enumerate(font_pkgs)]
    lines = lines[:font_start] + font_lines + lines[font_end:]

    text = "".join(lines)
    if MARKER not in text:
        text = text.replace("# Fonts\n", f"# Fonts\n{MARKER}\n", 1)

    config_mk.write_text(text, encoding="utf-8")
    print(
        f"[artistos-fonts] {config_mk.name}: {len(font_pkgs)} Font overlays, "
        f"{len(clock_pkgs)} ClockFont overlays"
    )


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1])
    config_mk = source / "vendor/extras/config.mk"
    if not config_mk.is_file():
        raise SystemExit(f"missing {config_mk}")
    patch_config_mk(config_mk, source / "vendor/extras")


if __name__ == "__main__":
    main()
