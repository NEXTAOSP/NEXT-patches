#!/usr/bin/env python3
"""Patch QSFragmentCompose.kt with InfinityX InfinityModule blocks."""
import re
import sys
from pathlib import Path

source = Path(sys.argv[1])
path = source / "frameworks/base/packages/SystemUI/src/com/android/systemui/qs/composefragment/QSFragmentCompose.kt"
text = path.read_text(encoding="utf-8")

# k2 lives in this file (InfinityX upstream), not quicklook.ui.
text = text.replace(
    "import com.android.systemui.quicklook.ui.k2\n", ""
)

imports = [
    "import com.android.systemui.qs.panels.ui.compose.infinitegrid.ProvideAuroraOsQsSettings\n",
    "import com.android.systemui.quicklook.ui.f0\n",
    "import com.android.systemui.temporarydisplay.helper.V0\n",
    "import com.android.systemui.temporarydisplay.helper.V1\n",
    "import com.android.systemui.temporarydisplay.helper.V3\n",
    "import com.android.systemui.temporarydisplay.helper.V5\n",
    "import com.android.systemui.temporarydisplay.helper.h0\n",
    "import com.android.systemui.temporarydisplay.helper.m0\n",
    "import com.android.systemui.temporarydisplay.helper.n0\n",
]
for imp in imports:
    if imp.strip() not in text:
        anchor = "import com.android.systemui.qs.panels.ui.compose.infinitegrid.LocalTileScale\n"
        if anchor in text:
            text = text.replace(anchor, anchor + imp, 1)
        else:
            sys.exit(f"{path.name}: LocalTileScale import anchor not found")

k2_block = """@Composable
private fun k2(v: Int, m: Modifier) {
    f0(style = v, modifier = m, animatedVisibility = false)
}

"""
if "private fun k2(v: Int, m: Modifier)" not in text:
    anchor = "val LocalQsScrolling = compositionLocalOf { false }\n"
    if anchor not in text:
        sys.exit(f"{path.name}: LocalQsScrolling anchor not found")
    text = text.replace(anchor, anchor + "\n" + k2_block, 1)

if "ProvideAuroraOsQsSettings {" not in text:
    needle = "        SceneTransitionLayout(state = sceneState, modifier = Modifier.fillMaxSize()) {"
    repl = "        ProvideAuroraOsQsSettings {\n        SceneTransitionLayout(state = sceneState, modifier = Modifier.fillMaxSize()) {"
    close = "            }\n        }\n    }\n\n    override fun setPanelView"
    close_repl = "            }\n        }\n        }\n    }\n\n    override fun setPanelView"
    if needle not in text or close not in text:
        sys.exit(f"{path.name}: SceneTransitionLayout anchors not found")
    text = text.replace(needle, repl, 1).replace(close, close_repl, 1)

qqs_marker = "// AuroraOS: InfinityModule in QQS"
if qqs_marker not in text:
    qqs_needle = """                    if (viewModel.isQsEnabled) {
                        val brightnessVisibility ="""
    qqs_insert = f"""                    {qqs_marker}
                    val composeFactor = h0()
                    val SIQM = composeFactor == V1 || composeFactor == V3 || composeFactor == V5
                    if (SIQM) {{
                        Element(
                            Elements.InfinityModule,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = qsHorizontalMargin(), vertical = 4.dp),
                        ) {{
                            k2(v = composeFactor, m = Modifier.fillMaxWidth())
                        }}
                    }}

                    if (viewModel.isQsEnabled) {{
                        val brightnessVisibility ="""
    if qqs_needle not in text:
        sys.exit(f"{path.name}: QQS brightness anchor not found")
    text = text.replace(qqs_needle, qqs_insert, 1)

qs_marker = "// AuroraOS: InfinityModule in expanded QS"
if qs_marker not in text:
    qs_needle = """                        val BrightnessSlider: @Composable () -> Unit = {
                            BrightnessSliderRow(layoutState = layoutState, modifier = modifier)
                        }"""
    qs_insert = f"""                        {qs_marker}
                        val composeFactor = h0()
                        if (n0(composeFactor)) {{
                            Element(
                                Elements.InfinityModule,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                            ) {{
                                k2(v = composeFactor, m = Modifier.fillMaxWidth())
                            }}
                        }}
                        val SMP = m0(composeFactor)
                        val BrightnessSlider: @Composable () -> Unit = {{
                            BrightnessSliderRow(layoutState = layoutState, modifier = modifier)
                        }}"""
    if qs_needle not in text:
        sys.exit(f"{path.name}: QS BrightnessSliderRow anchor not found")
    text = text.replace(qs_needle, qs_insert, 1)

    media_needle = """                        val Media =
                            @Composable {
                                if (viewModel.qsMediaVisible) {"""
    media_insert = """                        val Media =
                            @Composable {
                                if (viewModel.qsMediaVisible && SMP) {"""
    if media_needle not in text:
        sys.exit(f"{path.name}: QS Media anchor not found")
    text = text.replace(media_needle, media_insert, 1)
else:
    text = text.replace(
        "val SIQM = composeFactor == V1 || composeFactor == V3",
        "val SIQM = composeFactor == V1 || composeFactor == V3 || composeFactor == V5",
    )
    text = text.replace(
        "if (composeFactor != V0) {",
        "if (n0(composeFactor)) {",
    )
    text = text.replace(
        "val SMP = composeFactor == V0",
        "val SMP = m0(composeFactor)",
    )

path.write_text(text, encoding="utf-8")
print(f"[plasma] patched {path.name} (InfinityModule)")
