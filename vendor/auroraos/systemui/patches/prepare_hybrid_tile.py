#!/usr/bin/env python3
"""Build Tile.kt: full InfinityX base + Axion large-tile chrome only."""
import sys
from pathlib import Path

tile = Path(sys.argv[1])
src = tile.with_suffix(".kt.infinityx")
if not src.is_file():
    sys.exit(f"missing {src}")

text = src.read_text(encoding="utf-8")

# AuroraOsTileColors (Axion preset) needs the same helper as TileDefaults.
text = text.replace(
    "private fun rememberForceWhiteIconOnActiveTile(): Boolean",
    "fun rememberForceWhiteIconOnActiveTile(): Boolean",
    1,
)

text = text.replace(
    "        val colors = TileDefaults.getColorForState(uiState, iconOnly)",
    """        val useAxionTileChrome = rememberUsesAxionTileChrome()
        val colors =
            if (useAxionTileChrome) {
                AuroraOsTileColors.getColorForState(uiState, iconOnly)
            } else {
                TileDefaults.getColorForState(uiState, iconOnly)
            }""",
    1,
)

old_large = """                        LargeTileContent(
                            label = uiState.label,
                            secondaryLabel = uiState.secondaryLabel,
                            iconProvider = iconProvider,
                            sideDrawable = uiState.sideDrawable,
                            colors = colors,
                            iconShape = iconShape,
                            toggleClick = secondaryClick,
                            onLongClick = longClick,
                            accessibilityUiState = uiState.accessibilityUiState,
                            squishiness = squishiness,
                            isVisible = isVisible,
                            textScale = { contentBounceable.textBounceScale },
                            modifier =
                                Modifier.largeTilePadding(isDualTarget = uiState.handlesLongClick),
                        )"""

new_large = """                        if (useAxionTileChrome) {
                            AxLargeTileContent(
                                label = uiState.label,
                                secondaryLabel = uiState.secondaryLabel,
                                iconProvider = iconProvider,
                                sideDrawable = uiState.sideDrawable,
                                colors = colors,
                                squishiness = squishiness,
                                tileState = uiState.state,
                                iconShape = iconShape,
                                toggleClick = secondaryClick,
                                onLongClick = longClick,
                                accessibilityUiState = uiState.accessibilityUiState,
                                isVisible = isVisible,
                                textScale = { contentBounceable.textBounceScale },
                                modifier =
                                    Modifier.largeTilePadding(isDualTarget = uiState.handlesLongClick),
                            )
                        } else {
                        LargeTileContent(
                            label = uiState.label,
                            secondaryLabel = uiState.secondaryLabel,
                            iconProvider = iconProvider,
                            sideDrawable = uiState.sideDrawable,
                            colors = colors,
                            iconShape = iconShape,
                            toggleClick = secondaryClick,
                            onLongClick = longClick,
                            accessibilityUiState = uiState.accessibilityUiState,
                            squishiness = squishiness,
                            isVisible = isVisible,
                            textScale = { contentBounceable.textBounceScale },
                            modifier =
                                Modifier.largeTilePadding(isDualTarget = uiState.handlesLongClick),
                        )
                        }"""

if old_large not in text:
    sys.exit("Tile.kt.infinityx: LargeTileContent anchor not found")
text = text.replace(old_large, new_large, 1)

tile.write_text(text, encoding="utf-8")
print(f"[plasma] prepared hybrid {tile.name} ({len(text.splitlines())} lines)")
