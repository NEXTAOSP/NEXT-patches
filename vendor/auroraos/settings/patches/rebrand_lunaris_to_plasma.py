#!/usr/bin/env python3
"""Replace user-visible LunarisAOSP branding with AuroraAOSP in synced source tree."""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "<!-- AuroraOS: rebranded from LunarisAOSP -->"

# (relative to source root, list of (old, new) pairs applied in order)
FILE_REPLACEMENTS: dict[str, list[tuple[str, str]]] = {
    "packages/apps/Updater/app/src/main/res/values/strings.xml": [
        ("LunarisAOSP updates/", "AuroraAOSP updates/"),
        ("LunarisAOSP Recovery", "AuroraAOSP Recovery"),
        ("LunarisAOSP", "AuroraAOSP"),
    ],
    "packages/apps/LineageParts/res/values/strings.xml": [
        ("LunarisAOSP Settings", "AuroraAOSP Settings"),
        ("LunarisAOSP statistics", "AuroraAOSP statistics"),
        ("LunarisAOSP Statistics", "AuroraAOSP Statistics"),
        ("developers of LunarisAOSP", "developers of AuroraAOSP"),
        ("make LunarisAOSP better", "make AuroraAOSP better"),
        ("LunarisAOSP Easter Egg", "AuroraAOSP Easter Egg"),
        ("recommended by LunarisAOSP", "recommended by AuroraAOSP"),
        ("LunarisAOSP build", "AuroraAOSP build"),
        (">LunarisAOSP<", ">AuroraAOSP<"),
        ("LunarisAOSP", "AuroraAOSP"),
    ],
    "packages/apps/Launcher3/res/values/cr_strings.xml": [
        ('>Lunaris Launcher<', '>AuroraAOSP Launcher<'),
    ],
    "packages/apps/SetupWizard/res/values/strings.xml": [
        ("LunarisAOSP Recovery", "AuroraAOSP Recovery"),
        ("LunarisAOSP features", "AuroraAOSP features"),
        ("LunarisAOSP", "AuroraAOSP"),
    ],
    "packages/apps/Settings/res/values/lunaris_strings.xml": [
        ("Lunaris-AOSP Version", "AuroraAOSP Version"),
    ],
    "packages/apps/Singularity/res/values/lunaris_strings.xml": [
        ("Lunaris Launcher", "AuroraAOSP Launcher"),
        ("Lunaris servers", "AuroraAOSP servers"),
        ("/sdcard/LunarisGlymps", "/sdcard/ArtistGlymps"),
    ],
    "vendor/auroraos/personalizations/res/values/aurora_strings.xml": [
        ("Lunaris default", "AuroraAOSP default"),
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
        ("LunarisAOSP Recovery", "AuroraAOSP Recovery"),
        ("LunarisAOSP 恢复", "AuroraAOSP 恢复"),
        ("LunarisAOSP", "AuroraAOSP"),
    ]
    patch_locale_dir(
        source,
        "packages/apps/Updater/app/src/main/res",
        "strings.xml",
        updater_locale_reps,
    )

    lineage_locale_reps = [
        ("LunarisAOSP 设置", "AuroraAOSP 设置"),
        ("LunarisAOSP 統計", "AuroraAOSP 統計"),
        ("LunarisAOSP 统计", "AuroraAOSP 统计"),
        ("LunarisAOSP Statistics", "AuroraAOSP Statistics"),
        ("LunarisAOSP", "AuroraAOSP"),
    ]
    patch_locale_dir(
        source,
        "packages/apps/LineageParts/res",
        "strings.xml",
        lineage_locale_reps,
    )

    setupwizard_locale_reps = [
        ("LunarisAOSP 恢复", "AuroraAOSP 恢复"),
        ("LunarisAOSP 功能", "AuroraAOSP 功能"),
        ("LunarisAOSP Recovery", "AuroraAOSP Recovery"),
        ("LunarisAOSP features", "AuroraAOSP features"),
        ("LunarisAOSP", "AuroraAOSP"),
    ]
    patch_locale_dir(
        source,
        "packages/apps/SetupWizard/res",
        "strings.xml",
        setupwizard_locale_reps,
    )

    singularity_locale_reps = [
        ("Lunaris 启动器", "AuroraAOSP 桌面"),
        ("Lunaris 啟動器", "AuroraAOSP 桌面"),
        ("/sdcard/LunarisGlymps", "/sdcard/ArtistGlymps"),
    ]
    for base in (
        "packages/apps/Singularity/res",
        "packages/apps/Settings/Singularity/res",
    ):
        patch_locale_dir(source, base, "lunaris_strings.xml", singularity_locale_reps)
        patch_file(
            source / base / "values/lunaris_strings.xml",
            [("Lunaris Launcher", "AuroraAOSP Launcher")],
        )

    patch_file(
        source / "vendor/auroraos/personalizations/res/values-zh-rCN/aurora_strings.xml",
        [
            ("Lunaris 默认", "AuroraAOSP 默认"),
            ("Lunaris Singularity", "Singularity"),
            ("打开 Lunaris 按键设置", "打开 Singularity 按键设置"),
            ("在 Lunaris Singularity 中进行完整 Evolver 风格自定义", "在 Singularity 中进行完整 Evolver 风格自定义"),
        ],
    )

    print("[artistos-rebrand] done")


if __name__ == "__main__":
    main()
