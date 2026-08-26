#!/usr/bin/env python3
"""Replace user-visible LunarisAOSP branding with PlasmaAOSP in synced source tree."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "<!-- PlasmaOS: rebranded from LunarisAOSP -->"

# (relative to source root, list of (old, new) pairs applied in order)
FILE_REPLACEMENTS: dict[str, list[tuple[str, str]]] = {
    "packages/apps/Updater/app/src/main/res/values/strings.xml": [
        ("LunarisAOSP updates/", "PlasmaAOSP updates/"),
        ("LunarisAOSP Recovery", "PlasmaAOSP Recovery"),
        ("LunarisAOSP", "PlasmaAOSP"),
    ],
    "packages/apps/LineageParts/res/values/strings.xml": [
        ("LunarisAOSP Settings", "PlasmaAOSP Settings"),
        ("LunarisAOSP statistics", "PlasmaAOSP statistics"),
        ("LunarisAOSP Statistics", "PlasmaAOSP Statistics"),
        ("developers of LunarisAOSP", "developers of PlasmaAOSP"),
        ("make LunarisAOSP better", "make PlasmaAOSP better"),
        ("LunarisAOSP Easter Egg", "PlasmaAOSP Easter Egg"),
        ("recommended by LunarisAOSP", "recommended by PlasmaAOSP"),
        ("LunarisAOSP build", "PlasmaAOSP build"),
        (">LunarisAOSP<", ">PlasmaAOSP<"),
        ("LunarisAOSP", "PlasmaAOSP"),
    ],
    "packages/apps/Launcher3/res/values/cr_strings.xml": [
        ('>Lunaris Launcher<', '>PlasmaAOSP Launcher<'),
    ],
    "packages/apps/SetupWizard/res/values/strings.xml": [
        ("LunarisAOSP Recovery", "PlasmaAOSP Recovery"),
        ("LunarisAOSP features", "PlasmaAOSP features"),
        ("LunarisAOSP", "PlasmaAOSP"),
    ],
    "packages/apps/Settings/res/values/lunaris_strings.xml": [
        ("Lunaris-AOSP Version", "PlasmaAOSP Version"),
    ],
    "packages/apps/Singularity/res/values/lunaris_strings.xml": [
        ("Lunaris Launcher", "PlasmaAOSP Launcher"),
        ("Lunaris servers", "PlasmaAOSP servers"),
        ("/sdcard/LunarisGlymps", "/sdcard/ArtistGlymps"),
    ],
    "vendor/plasmaos/personalizations/res/values/plasma_strings.xml": [
        ("Lunaris default", "PlasmaAOSP default"),
        ("Lunaris Singularity", "Singularity"),
        ("Lunaris button settings", "Singularity button settings"),
        ("Open Lunaris button settings", "Open Singularity button settings"),
    ],
}

LOCALE_SUFFIXES = (
    "values-zh-rCN",
    "values-zh-rTW",
    "values-zh-rHK",
)


def patch_file(path: Path, replacements: list[tuple[str, str]]) -> bool:
    if not path.is_file():
        return False
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        return False
    new = text
    for old, new_val in replacements:
        new = new.replace(old, new_val)
    if new == text:
        return False
    if path.suffix == ".xml" and "<resources" in new and MARKER not in new:
        new = new.replace("<resources>", "<resources>\n    " + MARKER, 1)
    path.write_text(new, encoding="utf-8")
    print(f"[artistos-rebrand] patched {path}")
    return True


def patch_locale_dir(source: Path, rel_dir: str, rel_file: str, replacements: list[tuple[str, str]]) -> None:
    for suffix in LOCALE_SUFFIXES:
        patch_file(source / rel_dir / suffix / rel_file, replacements)


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    source = Path(sys.argv[1])
    if not (source / "build").is_dir():
        raise SystemExit(f"source tree not ready: {source}")

    for rel, reps in FILE_REPLACEMENTS.items():
        patch_file(source / rel, reps)

    updater_locale_reps = [
        ("LunarisAOSP Recovery", "PlasmaAOSP Recovery"),
        ("LunarisAOSP 恢复", "PlasmaAOSP 恢复"),
        ("LunarisAOSP", "PlasmaAOSP"),
    ]
    patch_locale_dir(
        source,
        "packages/apps/Updater/app/src/main/res",
        "strings.xml",
        updater_locale_reps,
    )

    lineage_locale_reps = [
        ("LunarisAOSP 设置", "PlasmaAOSP 设置"),
        ("LunarisAOSP 統計", "PlasmaAOSP 統計"),
        ("LunarisAOSP 统计", "PlasmaAOSP 统计"),
        ("LunarisAOSP Statistics", "PlasmaAOSP Statistics"),
        ("LunarisAOSP", "PlasmaAOSP"),
    ]
    patch_locale_dir(
        source,
        "packages/apps/LineageParts/res",
        "strings.xml",
        lineage_locale_reps,
    )

    setupwizard_locale_reps = [
        ("LunarisAOSP 恢复", "PlasmaAOSP 恢复"),
        ("LunarisAOSP 功能", "PlasmaAOSP 功能"),
        ("LunarisAOSP Recovery", "PlasmaAOSP Recovery"),
        ("LunarisAOSP features", "PlasmaAOSP features"),
        ("LunarisAOSP", "PlasmaAOSP"),
    ]
    patch_locale_dir(
        source,
        "packages/apps/SetupWizard/res",
        "strings.xml",
        setupwizard_locale_reps,
    )

    singularity_locale_reps = [
        ("Lunaris 启动器", "PlasmaAOSP 桌面"),
        ("Lunaris 啟動器", "PlasmaAOSP 桌面"),
        ("/sdcard/LunarisGlymps", "/sdcard/ArtistGlymps"),
    ]
    for base in (
        "packages/apps/Singularity/res",
        "packages/apps/Settings/Singularity/res",
    ):
        patch_locale_dir(source, base, "lunaris_strings.xml", singularity_locale_reps)
        patch_file(
            source / base / "values/lunaris_strings.xml",
            [("Lunaris Launcher", "PlasmaAOSP Launcher")],
        )

    patch_file(
        source / "vendor/plasmaos/personalizations/res/values-zh-rCN/plasma_strings.xml",
        [
            ("Lunaris 默认", "PlasmaAOSP 默认"),
            ("Lunaris Singularity", "Singularity"),
            ("打开 Lunaris 按键设置", "打开 Singularity 按键设置"),
            ("在 Lunaris Singularity 中进行完整 Evolver 风格自定义", "在 Singularity 中进行完整 Evolver 风格自定义"),
        ],
    )

    print("[artistos-rebrand] done")


if __name__ == "__main__":
    main()
