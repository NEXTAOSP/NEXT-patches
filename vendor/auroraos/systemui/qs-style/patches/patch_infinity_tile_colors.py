#!/usr/bin/env python3
"""InfinityX tile color hooks on Voltage Tile.kt (alternate / dual-target / gradient).

MARKER: AuroraOS: Infinity tile colors
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: Infinity tile colors"


def die(msg: str) -> None:
    raise SystemExit(msg)


def main() -> None:
    if len(sys.argv) != 2:
        die(f"usage: {sys.argv[0]} <frameworks/base>")
    fb = Path(sys.argv[1])
    path = (
        fb
        / "packages/SystemUI/src/com/android/systemui/qs/panels/ui/compose/infinitegrid/Tile.kt"
    )
    if not path.is_file():
        die(f"missing {path}")
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[qs-style] already patched {path.name} ({MARKER})")
        return

    # Brush import if missing
    if "import androidx.compose.ui.graphics.Brush\n" not in text:
        if "import androidx.compose.ui.graphics.Color\n" not in text:
            die(f"{path.name}: Color import not found")
        text = text.replace(
            "import androidx.compose.ui.graphics.Color\n",
            "import androidx.compose.ui.graphics.Brush\n"
            "import androidx.compose.ui.graphics.Color\n",
            1,
        )

    if "import com.android.systemui.qs.panels.ui.compose.infinitegrid.CustomColorScheme\n" not in text:
        # same package — CustomColorScheme is same package, no import needed
        pass

    old_colors = (
        "data class TileColors(\n"
        "    val background: Color,\n"
        "    val iconBackground: Color,\n"
        "    val label: Color,\n"
        "    val secondaryLabel: Color,\n"
        "    val icon: Color,\n"
        ")\n"
    )
    new_colors = (
        "data class TileColors(\n"
        "    val background: Color,\n"
        "    val iconBackground: Color,\n"
        "    val label: Color,\n"
        "    val secondaryLabel: Color,\n"
        "    val icon: Color,\n"
        f"    val backgroundBrush: Brush? = null, // {MARKER}\n"
        ")\n"
    )
    if old_colors not in text:
        die(f"{path.name}: TileColors data class anchor not found")
    text = text.replace(old_colors, new_colors, 1)

    old_active = (
        "    fun activeTileColors(vibrant: Boolean = false): TileColors {\n"
        "        // AuroraOS: AlphaDroid UI Styles — accent from LocalAlphaColorScheme when provided\n"
        "        val scheme = LocalAlphaColorScheme.current\n"
        "        val activeColor = if (vibrant) {\n"
        "            colorAttr(com.android.internal.R.attr.colorAccent).boost()\n"
        "        } else {\n"
        "            scheme.accent\n"
        "        }\n"
        "        return TileColors(\n"
        "            background = activeColor,\n"
        "            iconBackground = activeColor,\n"
        "            label = scheme.onAccent,\n"
        "            secondaryLabel = scheme.onAccent,\n"
        "            icon = scheme.onAccent,\n"
        "        )\n"
        "    }\n"
    )
    new_active = (
        "    fun activeTileColors(vibrant: Boolean = false): TileColors {\n"
        "        // AuroraOS: AlphaDroid UI Styles — accent from LocalAlphaColorScheme when provided\n"
        "        val scheme = LocalAlphaColorScheme.current\n"
        "        val activeColor = if (vibrant) {\n"
        "            colorAttr(com.android.internal.R.attr.colorAccent).boost()\n"
        "        } else {\n"
        "            scheme.accent\n"
        "        }\n"
        f"        val brush = rememberQsTileBackgroundBrush() // {MARKER}\n"
        "        return TileColors(\n"
        "            background = activeColor,\n"
        "            iconBackground = activeColor,\n"
        "            label = scheme.onAccent,\n"
        "            secondaryLabel = scheme.onAccent,\n"
        "            icon = scheme.onAccent,\n"
        "            backgroundBrush = brush,\n"
        "        )\n"
        "    }\n"
    )
    if old_active not in text:
        die(f"{path.name}: activeTileColors anchor not found")
    text = text.replace(old_active, new_active, 1)

    old_dual = (
        "    fun activeDualTargetTileColors(vibrant: Boolean = false): TileColors {\n"
        "        val scheme = LocalAlphaColorScheme.current\n"
        "        val iconBackgroundColor = if (vibrant) {\n"
        "            colorAttr(com.android.internal.R.attr.colorAccent).boost()\n"
        "        } else {\n"
        "            scheme.accent\n"
        "        }\n"
        "        return TileColors(\n"
        "            background = LocalAndroidColorScheme.current.surfaceEffect1,\n"
        "            iconBackground = iconBackgroundColor,\n"
        "            label = MaterialTheme.colorScheme.onSurface,\n"
        "            secondaryLabel = MaterialTheme.colorScheme.onSurface,\n"
        "            icon = scheme.onAccent,\n"
        "        )\n"
        "    }\n"
    )
    new_dual = (
        "    fun activeDualTargetTileColors(vibrant: Boolean = false): TileColors {\n"
        "        val scheme = LocalAlphaColorScheme.current\n"
        "        val iconBackgroundColor = if (vibrant) {\n"
        "            colorAttr(com.android.internal.R.attr.colorAccent).boost()\n"
        "        } else {\n"
        "            scheme.accent\n"
        "        }\n"
        f"        val singleTone = rememberDualTargetSingleTone() // {MARKER}\n"
        "        val brush = rememberQsTileBackgroundBrush()\n"
        "        return if (singleTone) {\n"
        "            TileColors(\n"
        "                background = iconBackgroundColor,\n"
        "                iconBackground = Color.Transparent,\n"
        "                label = scheme.onAccent,\n"
        "                secondaryLabel = scheme.onAccent,\n"
        "                icon = scheme.onAccent,\n"
        "                backgroundBrush = brush,\n"
        "            )\n"
        "        } else {\n"
        "            TileColors(\n"
        "                background = CustomColorScheme.current.qsTileColor,\n"
        "                iconBackground = iconBackgroundColor,\n"
        "                label = MaterialTheme.colorScheme.onSurface,\n"
        "                secondaryLabel = MaterialTheme.colorScheme.onSurface,\n"
        "                icon = scheme.onAccent,\n"
        "                backgroundBrush = null,\n"
        "            )\n"
        "        }\n"
        "    }\n"
    )
    if old_dual not in text:
        die(f"{path.name}: activeDualTargetTileColors anchor not found")
    text = text.replace(old_dual, new_dual, 1)

    old_inactive_dual = (
        "    @Composable\n"
        "    @ReadOnlyComposable\n"
        "    fun inactiveDualTargetTileColors(): TileColors =\n"
        "        TileColors(\n"
        "            background = LocalAndroidColorScheme.current.surfaceEffect1,\n"
        "            iconBackground = LocalAndroidColorScheme.current.surfaceEffect2,\n"
        "            label = MaterialTheme.colorScheme.onSurface,\n"
        "            secondaryLabel = MaterialTheme.colorScheme.onSurface,\n"
        "            icon = MaterialTheme.colorScheme.onSurface,\n"
        "        )\n"
    )
    new_inactive_dual = (
        "    @Composable\n"
        "    fun inactiveDualTargetTileColors(): TileColors {\n"
        f"        val singleTone = rememberDualTargetSingleTone() // {MARKER}\n"
        "        return if (singleTone) {\n"
        "            TileColors(\n"
        "                background = CustomColorScheme.current.qsTileColor,\n"
        "                iconBackground = Color.Transparent,\n"
        "                label = MaterialTheme.colorScheme.onSurface,\n"
        "                secondaryLabel = MaterialTheme.colorScheme.onSurface,\n"
        "                icon = MaterialTheme.colorScheme.onSurface,\n"
        "            )\n"
        "        } else {\n"
        "            TileColors(\n"
        "                background = CustomColorScheme.current.qsTileColor,\n"
        "                iconBackground = LocalAndroidColorScheme.current.surfaceEffect2,\n"
        "                label = MaterialTheme.colorScheme.onSurface,\n"
        "                secondaryLabel = MaterialTheme.colorScheme.onSurface,\n"
        "                icon = MaterialTheme.colorScheme.onSurface,\n"
        "            )\n"
        "        }\n"
        "    }\n"
    )
    if old_inactive_dual not in text:
        die(f"{path.name}: inactiveDualTargetTileColors anchor not found")
    text = text.replace(old_inactive_dual, new_inactive_dual, 1)

    old_inactive = (
        "    fun inactiveTileColors(): TileColors =\n"
        "        TileColors(\n"
        "            background = LocalAndroidColorScheme.current.surfaceEffect1,\n"
        "            iconBackground = Color.Transparent,\n"
        "            label = MaterialTheme.colorScheme.onSurface,\n"
        "            secondaryLabel = MaterialTheme.colorScheme.onSurface,\n"
        "            icon = MaterialTheme.colorScheme.onSurface,\n"
        "        )\n"
    )
    new_inactive = (
        "    fun inactiveTileColors(): TileColors =\n"
        "        TileColors(\n"
        f"            background = CustomColorScheme.current.qsTileColor, // {MARKER}\n"
        "            iconBackground = Color.Transparent,\n"
        "            label = MaterialTheme.colorScheme.onSurface,\n"
        "            secondaryLabel = MaterialTheme.colorScheme.onSurface,\n"
        "            icon = MaterialTheme.colorScheme.onSurface,\n"
        "        )\n"
    )
    if old_inactive not in text:
        die(f"{path.name}: inactiveTileColors anchor not found")
    text = text.replace(old_inactive, new_inactive, 1)

    # Apply brush on tile surface when present (TileExpandable color stays solid fallback)
    old_expandable = (
        "            TileExpandable(\n"
        "                expandable = expandable,\n"
        "                color = { if (alphaQs) Color.Transparent else animatedColor },\n"
        "                shape = tileShape,\n"
    )
    new_expandable = (
        f"            // {MARKER}\n"
        "            val tileBrush = colors.backgroundBrush\n"
        "            TileExpandable(\n"
        "                expandable = expandable,\n"
        "                color = {\n"
        "                    when {\n"
        "                        alphaQs -> Color.Transparent\n"
        "                        tileBrush != null -> Color.Transparent\n"
        "                        else -> animatedColor\n"
        "                    }\n"
        "                },\n"
        "                shape = tileShape,\n"
    )
    if old_expandable not in text:
        die(f"{path.name}: TileExpandable color anchor not found")
    text = text.replace(old_expandable, new_expandable, 1)

    # Add background brush modifier after shape clip — find bounceable chain end before TileContainer
    # Safer: wrap modifier with thenIf brush
    old_mod = (
        "                modifier =\n"
        "                    modifier\n"
        "                        .then(surfaceRevealModifier)\n"
        "                        .borderOnFocus(\n"
        "                            color = MaterialTheme.colorScheme.secondary,\n"
        "                            tileShape.topEnd,\n"
        "                        )\n"
        "                        .sysuiResTag(\"tile_expandable\")\n"
        "                        .fillMaxWidth()\n"
    )
    new_mod = (
        "                modifier =\n"
        "                    modifier\n"
        "                        .then(surfaceRevealModifier)\n"
        "                        .borderOnFocus(\n"
        "                            color = MaterialTheme.colorScheme.secondary,\n"
        "                            tileShape.topEnd,\n"
        "                        )\n"
        "                        .sysuiResTag(\"tile_expandable\")\n"
        "                        .fillMaxWidth()\n"
        f"                        .then( // {MARKER}\n"
        "                            if (tileBrush != null) {\n"
        "                                Modifier.background(tileBrush, tileShape)\n"
        "                            } else {\n"
        "                                Modifier\n"
        "                            }\n"
        "                        )\n"
    )
    if old_mod not in text:
        die(f"{path.name}: TileExpandable modifier chain anchor not found")
    text = text.replace(old_mod, new_mod, 1)

    path.write_text(text, encoding="utf-8")
    print(f"[qs-style] patched {path.name}: Infinity tile colors")


if __name__ == "__main__":
    main()
