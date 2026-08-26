#!/usr/bin/env python3
"""Route font picker through FontOverlayManager for full overlay + prop sync."""
from __future__ import annotations

import sys
from pathlib import Path

TARGETS = [
    "packages/apps/Singularity/src/org/lunaris/settings/preferences/FontsPickerPreference.kt",
    "packages/apps/Settings/Singularity/src/org/lunaris/settings/preferences/FontsPickerPreference.kt",
]

IMPORT = "import org.lunaris.settings.fragments.themes.fonts.FontOverlayManager\n"

OLD_APPLY = """        private fun applyOverlayInBackground(
            oldPkg: String,
            newPkg: String,
            onDone: () -> Unit
        ) {
            overlayExecutor.execute {
                try {
                    themeUtils.setOverlayEnabled(CATEGORY, oldPkg, oldPkg)
                    themeUtils.setOverlayEnabled(CATEGORY, newPkg, "android")
                } finally {
                    mainHandler.post { onDone() }
                }
            }
        }"""

NEW_APPLY = """        private fun applyOverlayInBackground(
            oldPkg: String,
            newPkg: String,
            onDone: () -> Unit
        ) {
            overlayExecutor.execute {
                try {
                    val manager = FontOverlayManager(ctx)
                    val ok = manager.applyOverlay(if (newPkg == "android") null else newPkg)
                    if (ok) {
                        Typeface.changeFont()
                    }
                } finally {
                    mainHandler.post { onDone() }
                }
            }
        }"""


def patch_file(path: Path) -> None:
    if not path.is_file():
        return
    text = path.read_text(encoding="utf-8")
    if "FontOverlayManager(ctx)" in text:
        print(f"[artistos-fonts] already patched {path}")
        return
    if IMPORT.strip() not in text:
        text = text.replace(
            "import org.lunaris.settings.utils.SystemUtils\n",
            IMPORT + "import org.lunaris.settings.utils.SystemUtils\n",
            1,
        )
    if OLD_APPLY not in text:
        raise SystemExit(f"{path}: applyOverlayInBackground block not found")
    path.write_text(text.replace(OLD_APPLY, NEW_APPLY, 1), encoding="utf-8")
    print(f"[artistos-fonts] patched {path}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <source-tree>")
    root = Path(sys.argv[1])
    for rel in TARGETS:
        patch_file(root / rel)


if __name__ == "__main__":
    main()
