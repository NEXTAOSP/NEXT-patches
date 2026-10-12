#!/usr/bin/env python3
"""Wire EvolutionX-style brightness + volume sliders into Voltage Compose QS (QuickSettingsLayout).

Does not replace the whole QS panel or Infinity modules.
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "PlasmaOS: EvoX QS compose sliders"
VM_MARKER = "PlasmaOS: EvoX QS volume slider"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    print(f"[plasma-qs-sliders] patched {path}")


def replace_once(text: str, old: str, new: str, label: str) -> str:
    if old not in text:
        raise SystemExit(f"[plasma-qs-sliders] anchor missing ({label})")
    return text.replace(old, new, 1)


def patch_view_model(path: Path) -> None:
    if not path.is_file():
        print(f"[plasma-qs-sliders] skip missing {path.name}")
        return
    text = read(path)
    if "val volumeSliderViewModel" in text:
        if VM_MARKER not in text:
            text = text.replace(
                "val volumeSliderViewModel =",
                f"// {VM_MARKER}\n    val volumeSliderViewModel =",
                1,
            )
            write(path, text)
        else:
            print(f"[plasma-qs-sliders] skip {path.name} (volumeSliderViewModel present)")
        return

    text = replace_once(
        text,
        "import com.android.systemui.media.remedia.ui.viewmodel.MediaViewModel\n",
        "import com.android.systemui.media.remedia.ui.viewmodel.MediaViewModel\n"
        "import android.media.AudioManager\n"
        "import com.android.settingslib.volume.shared.model.AudioStream\n"
        f"import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.AudioStreamSliderViewModel\n",
        "viewmodel imports",
    )

    text = replace_once(
        text,
        "    val mediaViewModelFactory: MediaViewModel.Factory,\n) : Dumpable, ExclusiveActivatable() {",
        "    val mediaViewModelFactory: MediaViewModel.Factory,\n"
        "    audioStreamSliderViewModelFactory: AudioStreamSliderViewModel.Factory,\n"
        ") : Dumpable, ExclusiveActivatable() {",
        "viewmodel ctor",
    )

    insert = (
        f"\n    // {VM_MARKER}\n"
        "    val volumeSliderViewModel =\n"
        "        audioStreamSliderViewModelFactory.create(\n"
        "            AudioStreamSliderViewModel.FactoryAudioStreamWrapper(\n"
        "                AudioStream(AudioManager.STREAM_MUSIC)\n"
        "            ),\n"
        "            lifecycleScope,\n"
        "        )\n"
    )
    text = replace_once(
        text,
        "    val quickQuickSettingsViewModel = quickQuickSettingsViewModelFactory.create()\n",
        "    val quickQuickSettingsViewModel = quickQuickSettingsViewModelFactory.create()\n" + insert,
        "viewmodel volumeSliderViewModel",
    )
    write(path, text)


def patch_lineage_brightness_to_secure(text: str) -> str:
    if "LineageSettings.Secure.QS_SHOW_BRIGHTNESS_SLIDER" not in text:
        return text
    text = text.replace("import lineageos.providers.LineageSettings\n", "")
    text = text.replace("LineageSettings.Secure.", "Settings.Secure.")
    return text


def patch_compose(path: Path) -> None:
    if not path.is_file():
        print(f"[plasma-qs-sliders] skip missing {path.name}")
        return
    text = read(path)
    text = patch_lineage_brightness_to_secure(text)
    if MARKER in text:
        write(path, text)
        print(f"[plasma-qs-sliders] skip {path.name} (already patched)")
        return

    for imp in (
        "import androidx.lifecycle.compose.collectAsStateWithLifecycle\n",
        "import com.android.compose.PlatformSliderDefaults\n",
        "import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.AudioStreamSliderViewModel\n",
        "import com.android.systemui.volume.panel.component.volume.ui.composable.VolumeSlider\n",
    ):
        if imp not in text:
            text = replace_once(
                text,
                "import com.android.systemui.brightness.ui.compose.BrightnessSliderContainer\n",
                "import com.android.systemui.brightness.ui.compose.BrightnessSliderContainer\n" + imp,
                f"import {imp.strip()}",
            )

    text = replace_once(
        text,
        """                val BrightnessSlider: @Composable () -> Unit = {
                    Element(Elements.BrightnessSlider, modifier = modifier) {
                        BrightnessSlider(viewModel, layoutState)
                    }
                }
                // When always compose is false, this will always be true, and we'll be""",
        """                val BrightnessSlider: @Composable () -> Unit = {
                    Element(Elements.BrightnessSlider, modifier = modifier) {
                        BrightnessSlider(viewModel, layoutState)
                    }
                }
                val VolumeSliderSlot: @Composable () -> Unit = {
                    Element(Elements.VolumeSlider, modifier = modifier) {
                        QsComposeVolumeSlider(viewModel.volumeSliderViewModel)
                    }
                }
                // When always compose is false, this will always be true, and we'll be""",
        "qqs VolumeSliderSlot",
    )

    text = replace_once(
        text,
        """                        QuickQuickSettingsLayout(
                            brightness = BrightnessSlider,
                            tiles = Tiles,
                            media = stockMedia,
                            mediaInRow = viewModel.qqsMediaInRow,""",
        """                        QuickQuickSettingsLayout(
                            brightness = BrightnessSlider,
                            volume = VolumeSliderSlot,
                            tiles = Tiles,
                            media = stockMedia,
                            mediaInRow = viewModel.qqsMediaInRow,""",
        "qqs QuickQuickSettingsLayout call",
    )

    text = replace_once(
        text,
        """                        val BrightnessSlider: @Composable () -> Unit = {
                            Element(Elements.BrightnessSlider, modifier = modifier) {
                                BrightnessSlider(viewModel, layoutState)
                            }
                        }
                        val TileGrid =""",
        """                        val BrightnessSlider: @Composable () -> Unit = {
                            Element(Elements.BrightnessSlider, modifier = modifier) {
                                BrightnessSlider(viewModel, layoutState)
                            }
                        }
                        val VolumeSliderSlot: @Composable () -> Unit = {
                            Element(Elements.VolumeSlider, modifier = modifier) {
                                QsComposeVolumeSlider(viewModel.volumeSliderViewModel)
                            }
                        }
                        val TileGrid =""",
        "qs VolumeSliderSlot",
    )

    text = replace_once(
        text,
        """                            QuickSettingsLayout(
                                brightness =
                                    if (viewModel.isBrightnessSliderVisible) {
                                        { BrightnessSlider() }
                                    } else {
                                        {}
                                    },
                                tiles = TileGrid,
                                media = Media,
                                mediaInRow = viewModel.qsMediaInRow,
                            )""",
        """                            QuickSettingsLayout(
                                brightness =
                                    if (viewModel.isBrightnessSliderVisible) {
                                        { BrightnessSlider() }
                                    } else {
                                        {}
                                    },
                                volume = { VolumeSliderSlot() },
                                tiles = TileGrid,
                                media = Media,
                                mediaInRow = viewModel.qsMediaInRow,
                            )""",
        "qs QuickSettingsLayout call",
    )

    text = replace_once(
        text,
        """fun QuickQuickSettingsLayout(
    brightness: @Composable () -> Unit,
    tiles: @Composable () -> Unit,
    media: @Composable () -> Unit,
    mediaInRow: Boolean,
    infinityModule: @Composable (() -> Unit)? = null, // AuroraOS: Infinity QS modules
) {
    val brightnessSettings = rememberQsBrightnessSettings()
    val sliderAtTop = brightnessSettings.sliderAtTop
    val showSlider = brightnessSettings.showSlider

    Column(verticalArrangement = spacedBy(dimensionResource(R.dimen.qs_tile_margin_vertical))) {
        infinityModule?.invoke()
        if (showSlider == 2 && sliderAtTop) {
            brightness()
        }

        if (mediaInRow) {
            Row(
                horizontalArrangement = spacedBy(QuickSettingsShade.Dimensions.HorizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) { tiles() }
                Box(modifier = Modifier.weight(1f)) { media() }
            }
        } else {
            tiles()
        }

        if (showSlider == 2 && !sliderAtTop) {
            brightness()
        }

        if (!mediaInRow) {
            media()
        }
    }
}""",
        f"""// {MARKER}
fun QuickQuickSettingsLayout(
    brightness: @Composable () -> Unit,
    volume: @Composable () -> Unit,
    tiles: @Composable () -> Unit,
    media: @Composable () -> Unit,
    mediaInRow: Boolean,
    infinityModule: @Composable (() -> Unit)? = null, // AuroraOS: Infinity QS modules
) {{
    val brightnessSettings = rememberQsBrightnessSettings()
    val volumeSettings = rememberQsVolumeSettings()
    val brightnessAtTop = brightnessSettings.sliderAtTop
    val brightnessShow = brightnessSettings.showSlider
    val volumeAtTop = volumeSettings.sliderAtTop
    val volumeShow = volumeSettings.showSlider

    Column(verticalArrangement = spacedBy(dimensionResource(R.dimen.qs_tile_margin_vertical))) {{
        infinityModule?.invoke()
        if (brightnessShow == 2 && brightnessAtTop) {{
            brightness()
        }}
        if (volumeShow == 2 && volumeAtTop) {{
            volume()
        }}

        if (mediaInRow) {{
            Row(
                horizontalArrangement = spacedBy(QuickSettingsShade.Dimensions.HorizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {{
                Box(modifier = Modifier.weight(1f)) {{ tiles() }}
                Box(modifier = Modifier.weight(1f)) {{ media() }}
            }}
        }} else {{
            tiles()
        }}

        if (brightnessShow == 2 && !brightnessAtTop) {{
            brightness()
        }}
        if (volumeShow == 2 && !volumeAtTop) {{
            volume()
        }}

        if (!mediaInRow) {{
            media()
        }}
    }}
}}""",
        "QuickQuickSettingsLayout body",
    )

    # Fallback signature without infinityModule (stock Voltage)
    if MARKER not in text:
        text = replace_once(
            text,
            """fun QuickQuickSettingsLayout(
    brightness: @Composable () -> Unit,
    tiles: @Composable () -> Unit,
    media: @Composable () -> Unit,
    mediaInRow: Boolean,
) {
    val brightnessSettings = rememberQsBrightnessSettings()
    val sliderAtTop = brightnessSettings.sliderAtTop
    val showSlider = brightnessSettings.showSlider

    Column(verticalArrangement = spacedBy(dimensionResource(R.dimen.qs_tile_margin_vertical))) {
        if (showSlider == 2 && sliderAtTop) {
            brightness()
        }

        if (mediaInRow) {
            Row(
                horizontalArrangement = spacedBy(dimensionResource(R.dimen.qs_tile_margin_vertical)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) { tiles() }
                Box(modifier = Modifier.weight(1f)) { media() }
            }
        } else {
            tiles()
        }

        if (showSlider == 2 && !sliderAtTop) {
            brightness()
        }

        if (!mediaInRow) {
            media()
        }
    }
}""",
            f"""// {MARKER}
fun QuickQuickSettingsLayout(
    brightness: @Composable () -> Unit,
    volume: @Composable () -> Unit,
    tiles: @Composable () -> Unit,
    media: @Composable () -> Unit,
    mediaInRow: Boolean,
) {{
    val brightnessSettings = rememberQsBrightnessSettings()
    val volumeSettings = rememberQsVolumeSettings()
    val brightnessAtTop = brightnessSettings.sliderAtTop
    val brightnessShow = brightnessSettings.showSlider
    val volumeAtTop = volumeSettings.sliderAtTop
    val volumeShow = volumeSettings.showSlider

    Column(verticalArrangement = spacedBy(dimensionResource(R.dimen.qs_tile_margin_vertical))) {{
        if (brightnessShow == 2 && brightnessAtTop) {{
            brightness()
        }}
        if (volumeShow == 2 && volumeAtTop) {{
            volume()
        }}

        if (mediaInRow) {{
            Row(
                horizontalArrangement = spacedBy(dimensionResource(R.dimen.qs_tile_margin_vertical)),
                verticalAlignment = Alignment.CenterVertically,
            ) {{
                Box(modifier = Modifier.weight(1f)) {{ tiles() }}
                Box(modifier = Modifier.weight(1f)) {{ media() }}
            }}
        }} else {{
            tiles()
        }}

        if (brightnessShow == 2 && !brightnessAtTop) {{
            brightness()
        }}
        if (volumeShow == 2 && !volumeAtTop) {{
            volume()
        }}

        if (!mediaInRow) {{
            media()
        }}
    }}
}}""",
            "QuickQuickSettingsLayout stock",
        )

    text = replace_once(
        text,
        """fun QuickSettingsLayout(
    brightness: @Composable () -> Unit,
    tiles: @Composable () -> Unit,
    media: @Composable () -> Unit,
    mediaInRow: Boolean,
) {
    val brightnessSettings = rememberQsBrightnessSettings()
    val sliderAtTop = brightnessSettings.sliderAtTop
    val showSlider = brightnessSettings.showSlider

    Column(
        verticalArrangement = spacedBy(QuickSettingsShade.Dimensions.VerticalPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (showSlider != 0 && sliderAtTop) {
            brightness()
        }

        if (mediaInRow) {
            Row(
                horizontalArrangement = spacedBy(QuickSettingsShade.Dimensions.HorizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) { tiles() }
                Box(modifier = Modifier.weight(1f)) { media() }
            }
        } else {
            tiles()
        }

        if (showSlider != 0 && !sliderAtTop) {
            brightness()
        }

        if (!mediaInRow) {
            media()
        }
    }
}""",
        f"""// {MARKER}
fun QuickSettingsLayout(
    brightness: @Composable () -> Unit,
    volume: @Composable () -> Unit,
    tiles: @Composable () -> Unit,
    media: @Composable () -> Unit,
    mediaInRow: Boolean,
) {{
    val brightnessSettings = rememberQsBrightnessSettings()
    val volumeSettings = rememberQsVolumeSettings()
    val brightnessAtTop = brightnessSettings.sliderAtTop
    val brightnessShow = brightnessSettings.showSlider
    val volumeAtTop = volumeSettings.sliderAtTop
    val volumeShow = volumeSettings.showSlider

    Column(
        verticalArrangement = spacedBy(QuickSettingsShade.Dimensions.VerticalPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {{
        if (brightnessShow != 0 && brightnessAtTop) {{
            brightness()
        }}
        if (volumeShow != 0 && volumeAtTop) {{
            volume()
        }}

        if (mediaInRow) {{
            Row(
                horizontalArrangement = spacedBy(QuickSettingsShade.Dimensions.HorizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {{
                Box(modifier = Modifier.weight(1f)) {{ tiles() }}
                Box(modifier = Modifier.weight(1f)) {{ media() }}
            }}
        }} else {{
            tiles()
        }}

        if (brightnessShow != 0 && !brightnessAtTop) {{
            brightness()
        }}
        if (volumeShow != 0 && !volumeAtTop) {{
            volume()
        }}

        if (!mediaInRow) {{
            media()
        }}
    }}
}}""",
        "QuickSettingsLayout",
    )

    # Alternate spacing (plasma vendor / pre-aurora)
    if MARKER not in text:
        text = replace_once(
            text,
            """fun QuickSettingsLayout(
    brightness: @Composable () -> Unit,
    tiles: @Composable () -> Unit,
    media: @Composable () -> Unit,
    mediaInRow: Boolean,
) {
    val brightnessSettings = rememberQsBrightnessSettings()
    val sliderAtTop = brightnessSettings.sliderAtTop
    val showSlider = brightnessSettings.showSlider

    Column(
        verticalArrangement = spacedBy(dimensionResource(R.dimen.qs_tile_margin_vertical)),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (showSlider != 0 && sliderAtTop) {
            brightness()
        }

        if (mediaInRow) {
            Row(
                horizontalArrangement = spacedBy(dimensionResource(R.dimen.qs_tile_margin_vertical)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) { tiles() }
                Box(modifier = Modifier.weight(1f)) { media() }
            }
        } else {
            tiles()
        }

        if (showSlider != 0 && !sliderAtTop) {
            brightness()
        }

        if (!mediaInRow) {
            media()
        }
    }
}""",
            f"""// {MARKER}
fun QuickSettingsLayout(
    brightness: @Composable () -> Unit,
    volume: @Composable () -> Unit,
    tiles: @Composable () -> Unit,
    media: @Composable () -> Unit,
    mediaInRow: Boolean,
) {{
    val brightnessSettings = rememberQsBrightnessSettings()
    val volumeSettings = rememberQsVolumeSettings()
    val brightnessAtTop = brightnessSettings.sliderAtTop
    val brightnessShow = brightnessSettings.showSlider
    val volumeAtTop = volumeSettings.sliderAtTop
    val volumeShow = volumeSettings.showSlider

    Column(
        verticalArrangement = spacedBy(dimensionResource(R.dimen.qs_tile_margin_vertical)),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {{
        if (brightnessShow != 0 && brightnessAtTop) {{
            brightness()
        }}
        if (volumeShow != 0 && volumeAtTop) {{
            volume()
        }}

        if (mediaInRow) {{
            Row(
                horizontalArrangement = spacedBy(dimensionResource(R.dimen.qs_tile_margin_vertical)),
                verticalAlignment = Alignment.CenterVertically,
            ) {{
                Box(modifier = Modifier.weight(1f)) {{ tiles() }}
                Box(modifier = Modifier.weight(1f)) {{ media() }}
            }}
        }} else {{
            tiles()
        }}

        if (brightnessShow != 0 && !brightnessAtTop) {{
            brightness()
        }}
        if (volumeShow != 0 && !volumeAtTop) {{
            volume()
        }}

        if (!mediaInRow) {{
            media()
        }}
    }}
}}""",
            "QuickSettingsLayout dimen variant",
        )

    volume_block = f"""
@Composable
private fun QsComposeVolumeSlider(viewModel: AudioStreamSliderViewModel) {{
    val volumeSliderState by viewModel.slider.collectAsStateWithLifecycle()
    VolumeSlider(
        modifier = Modifier.fillMaxWidth(),
        showLabel = false,
        state = volumeSliderState,
        onValueChange = {{ newValue: Float ->
            viewModel.onValueChanged(volumeSliderState, newValue)
        }},
        onValueChangeFinished = {{ viewModel.onValueChangeFinished() }},
        onIconTapped = {{ viewModel.toggleMuted(volumeSliderState) }},
        sliderColors = PlatformSliderDefaults.defaultPlatformSliderColors(),
        hapticsViewModelFactory = viewModel.getSliderHapticsViewModelFactory(),
    )
}}

@Composable
private fun rememberQsVolumeSettings(): QsSliderSettings {{
    val context = LocalContext.current
    val cr = remember {{ context.contentResolver }}

    fun readCurrent(): QsSliderSettings {{
        val position =
            runCatching {{
                    Settings.Secure.getIntForUser(
                        cr,
                        Settings.Secure.QS_VOLUME_SLIDER_POSITION,
                        0,
                        UserHandle.USER_CURRENT,
                    )
                }}
                .getOrElse {{ 0 }}

        val showSliderValue =
            runCatching {{
                    Settings.Secure.getIntForUser(
                        cr,
                        Settings.Secure.QS_SHOW_VOLUME_SLIDER,
                        1,
                        UserHandle.USER_CURRENT,
                    )
                }}
                .getOrElse {{ 1 }}

        return QsSliderSettings(sliderAtTop = position == 0, showSlider = showSliderValue)
    }}

    var state by remember {{ mutableStateOf(readCurrent()) }}

    DisposableEffect(Unit) {{
        val observer =
            object : ContentObserver(null) {{
                override fun onChange(selfChange: Boolean) {{
                    context.mainExecutor.execute {{ state = readCurrent() }}
                }}
            }}

        cr.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.QS_VOLUME_SLIDER_POSITION),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        cr.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.QS_SHOW_VOLUME_SLIDER),
            false,
            observer,
            UserHandle.USER_ALL,
        )

        onDispose {{ cr.unregisterContentObserver(observer) }}
    }}

    return state
}}

private data class QsSliderSettings(val sliderAtTop: Boolean, val showSlider: Int)
"""

    text = replace_once(
        text,
        "private data class QsBrightnessSettings(val sliderAtTop: Boolean, val showSlider: Int)\n",
        "private data class QsBrightnessSettings(val sliderAtTop: Boolean, val showSlider: Int)\n"
        + volume_block,
        "volume helpers",
    )

    # Unify brightness settings type alias for readability (optional rename skipped)

    write(path, text)


def patch_elements_volume_key(path: Path) -> None:
    if not path.is_file():
        return
    text = read(path)
    if "VolumeSlider" in text and MARKER in text:
        return
    if 'val VolumeSlider = ElementKey("VolumeSlider")' in text:
        return
    if "val BrightnessSlider = ElementKey" not in text:
        return
    text = replace_once(
        text,
        '    val BrightnessSlider = ElementKey("BrightnessSlider")\n',
        '    val BrightnessSlider = ElementKey("BrightnessSlider")\n'
        f'    // {MARKER}\n'
        '    val VolumeSlider = ElementKey("VolumeSlider")\n',
        "QuickSettings Elements.VolumeSlider",
    )
    write(path, text)


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <SystemUI-src>")
    root = Path(sys.argv[1])
    patch_view_model(
        root / "src/com/android/systemui/qs/composefragment/viewmodel/QSFragmentComposeViewModel.kt"
    )
    patch_compose(root / "src/com/android/systemui/qs/composefragment/QSFragmentCompose.kt")
    patch_elements_volume_key(root / "src/com/android/systemui/qs/shared/ui/QuickSettings.kt")
    print("[plasma-qs-sliders] done")


if __name__ == "__main__":
    main()
