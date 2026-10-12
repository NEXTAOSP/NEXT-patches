#!/usr/bin/env python3
"""AuroraOS: landscape status-bar cutout reserve + privacy-dot min padding.

System settings (not Secure — custom keys persist more reliably):
  aurora_sb_land_cutout_reserve  (0=no side gap default, 1=add ~93px camera-side pad)
  aurora_privacy_dot_min_padding (0..40 dp; default = resource ongoing_appops_dot_min_padding)

With UDC RectApproximation cleared (see patch_cerro_clear_udc_cutout.py), toggle ON
artificially reserves landscape side padding; toggle OFF matches no-cutout devices.

LTR privacy padding matches Voltage/AOSP stock (end/right only) — do NOT pad both sides.
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "AuroraOS: status bar cutout/privacy insets"
MARKER_V2 = "AuroraOS: status bar cutout/privacy insets v2"

BUGGY_LAND_RESERVE = (
    "ROTATION_LANDSCAPE -> minLeft = max(minLeft, landReservePx)"
)

STOCK_LTR_MINMAX = """        // Voltage/AOSP stock: LTR pads privacy-dot on the end only (not both sides).
        if (configurationController.isLayoutRtl) {
            minLeft = max(minDotPadding, roundedCornerPadding)
            minRight = roundedCornerPadding
        } else {
            minLeft = roundedCornerPadding
            minRight = max(minDotPadding, roundedCornerPadding)
        }
"""


def fix_val_min_reassign(text: str) -> str:
    """landReservePx block reassigns minLeft/minRight; upstream declares them as val."""
    if BUGGY_LAND_RESERVE not in text:
        return text
    return text.replace(
        "        val minLeft: Int\n        val minRight: Int",
        "        var minLeft: Int\n        var minRight: Int",
        1,
    )


def strip_both_side_privacy_pad(text: str) -> tuple[str, bool]:
    """Remove mistaken UDC both-side privacy pad; restore Voltage stock LTR."""
    if "padBothSidesForPrivacy" not in text:
        return text, False
    text2, n = re.subn(
        r"\n        // AuroraOS: UDC.*?\n"
        r"        val padBothSidesForPrivacy =.*?\n"
        r"        if \(configurationController\.isLayoutRtl\) \{.*?\n"
        r"        \} else \{.*?\n"
        r"        \}\n",
        "\n" + STOCK_LTR_MINMAX,
        text,
        count=1,
        flags=re.S,
    )
    return (text2, True) if n else (text, False)


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    fixed = fix_val_min_reassign(text)
    if fixed != text:
        path.write_text(fixed, encoding="utf-8")
        print(f"[plasma-sb-insets] fixed val->var minLeft/minRight {path}")
        text = fixed
    if MARKER_V2 in text:
        text = fix_val_min_reassign(text)
        text, stripped = strip_both_side_privacy_pad(text)
        path.write_text(text, encoding="utf-8")
        if stripped:
            print(f"[plasma-sb-insets] stripped both-side privacy pad (stock LTR) {path}")
        else:
            print(f"[plasma-sb-insets] already v2 {path}")
        return

    # If old v1 patch present, strip Plasma blocks then re-apply
    if MARKER in text and MARKER_V2 not in text:
        print(f"[plasma-sb-insets] upgrading v1 -> v2")
        # Restore from git if possible is ideal; here surgically remove old plasma fields/helpers
        # and revert effectiveCutout / minDotPadding to stock, then fall through.
        # Safer: require clean file. Try to replace known v1 sections with stock-ish then continue.
        pass

    if "private fun getCalculatedAreaForRotation(" not in text:
        print(f"[plasma-sb-insets] 跳过: getCalculatedAreaForRotation missing")
        return
    if "override fun start() {" not in text:
        print(f"[plasma-sb-insets] 跳过: start() missing")
        return

    for imp in (
        "import android.database.ContentObserver",
        "import android.os.Handler",
        "import android.os.Looper",
        "import android.os.UserHandle",
        "import android.provider.Settings",
        "import kotlin.math.roundToInt",
    ):
        if imp not in text:
            text = text.replace(
                "import android.content.Context",
                f"import android.content.Context\n{imp}",
                1,
            )

    # If already has v1 fields, replace the whole plasma field+helper+calc sections via markers
    if MARKER in text:
        # Replace reloadPlasmaInsetSettings body with System + Secure migrate
        import re as _re
        text, n = _re.subn(
            r"    // AuroraOS: status bar cutout/privacy insets(?: v2)?\n"
            r"    private fun defaultPrivacyDotPaddingDp\(\): Int \{.*?\n    \}\n\n"
            r"    private fun reloadPlasmaInsetSettings\(\) \{.*?\n    \}\n",
            "",
            text,
            count=1,
            flags=_re.S,
        )
        text, n2 = _re.subn(
            r"    // AuroraOS: status bar cutout/privacy insets(?: v2)?\n"
            r"    private fun reloadPlasmaInsetSettings\(\) \{.*?\n    \}\n",
            "",
            text,
            count=1,
            flags=_re.S,
        )
        helper = '''    // AuroraOS: status bar cutout/privacy insets v2
    private fun defaultPrivacyDotPaddingDp(): Int {
        val px = context.resources.getDimensionPixelSize(R.dimen.ongoing_appops_dot_min_padding)
        val dp = (px / context.resources.displayMetrics.density).roundToInt()
        return dp.coerceIn(0, 40)
    }

    private fun reloadPlasmaInsetSettings() {
        val cr = context.contentResolver
        var land =
            Settings.System.getIntForUser(
                cr,
                "aurora_sb_land_cutout_reserve",
                -1,
                UserHandle.USER_CURRENT,
            )
        if (land < 0) {
            land =
                Settings.Secure.getIntForUser(
                    cr,
                    "aurora_sb_land_cutout_reserve",
                    0,
                    UserHandle.USER_CURRENT,
                )
            Settings.System.putIntForUser(
                cr,
                "aurora_sb_land_cutout_reserve",
                land,
                UserHandle.USER_CURRENT,
            )
        }
        landCutoutReserve = land == 1

        var privacy =
            Settings.System.getIntForUser(
                cr,
                "aurora_privacy_dot_min_padding",
                -1,
                UserHandle.USER_CURRENT,
            )
        if (privacy < 0) {
            privacy =
                Settings.Secure.getIntForUser(
                    cr,
                    "aurora_privacy_dot_min_padding",
                    -1,
                    UserHandle.USER_CURRENT,
                )
            if (privacy < 0) {
                privacy = defaultPrivacyDotPaddingDp()
            } else {
                Settings.System.putIntForUser(
                    cr,
                    "aurora_privacy_dot_min_padding",
                    privacy,
                    UserHandle.USER_CURRENT,
                )
            }
        }
        privacyDotMinPaddingDp = privacy.coerceIn(0, 40)
    }

'''
        # Insert helpers before registerPlasmaInsetSettingsObserver or start()
        if "private fun registerPlasmaInsetSettingsObserver()" in text:
            text = text.replace(
                "    private fun registerPlasmaInsetSettingsObserver()",
                helper + "    private fun registerPlasmaInsetSettingsObserver()",
                1,
            )
        # Force System URIs
        text = text.replace(
            'Settings.Secure.getUriFor("aurora_sb_land_cutout_reserve")',
            'Settings.System.getUriFor("aurora_sb_land_cutout_reserve")',
        )
        text = text.replace(
            'Settings.Secure.getUriFor("aurora_privacy_dot_min_padding")',
            'Settings.System.getUriFor("aurora_privacy_dot_min_padding")',
        )
        # Inject land reserve into minLeft/minRight if not present (Voltage stock LTR end-only privacy)
        if "landReservePx" not in text:
            old_minmax = """        if (configurationController.isLayoutRtl) {
            minLeft = max(minDotPadding, roundedCornerPadding)
            minRight = roundedCornerPadding
        } else {
            minLeft = roundedCornerPadding
            minRight = max(minDotPadding, roundedCornerPadding)
        }"""
            new_minmax = f"""        // {MARKER_V2}: optional artificial landscape camera-side reserve
        val landReservePx =
            if (
                landCutoutReserve &&
                    (targetRotation == ROTATION_LANDSCAPE ||
                        targetRotation == ROTATION_SEASCAPE)
            ) {{
                // Former RectApproximation height (px @ native) for UDC side reserve
                93
            }} else {{
                0
            }}
        // Voltage/AOSP stock: LTR pads privacy-dot on the end only (not both sides).
        if (configurationController.isLayoutRtl) {{
            minLeft = max(minDotPadding, roundedCornerPadding)
            minRight = roundedCornerPadding
        }} else {{
            minLeft = roundedCornerPadding
            minRight = max(minDotPadding, roundedCornerPadding)
        }}
        if (landReservePx > 0) {{
            when (targetRotation) {{
                ROTATION_LANDSCAPE -> minLeft = max(minLeft, landReservePx)
                ROTATION_SEASCAPE -> minRight = max(minRight, landReservePx)
            }}
        }}"""
            if old_minmax not in text:
                print("[plasma-sb-insets] WARN: minLeft/minRight block missing for landReserve")
            else:
                text = text.replace(old_minmax, new_minmax, 1)
        text = fix_val_min_reassign(text)
        # Tag as v2 only when still on bare MARKER (avoid "v2 v2..." append)
        if MARKER_V2 not in text:
            text = text.replace(MARKER, MARKER_V2, 1)
        path.write_text(text, encoding="utf-8")
        print(f"[plasma-sb-insets] upgraded to v2 {path}")
        return

    # --- Fresh (unpatched) apply ---
    cache_anchor = "    private val insetsCache = LruCache<CacheKey, Rect>(MAX_CACHE_SIZE)\n"
    if cache_anchor not in text:
        print(f"[plasma-sb-insets] 跳过: insetsCache anchor missing")
        return
    fields = f"""{cache_anchor}
    // {MARKER_V2}
    private val plasmaSettingsHandler = Handler(Looper.getMainLooper())
    private var landCutoutReserve = false
    private var privacyDotMinPaddingDp = 20
    private val plasmaInsetsObserver =
        object : ContentObserver(plasmaSettingsHandler) {{
            override fun onChange(selfChange: Boolean) {{
                reloadPlasmaInsetSettings()
                clearCachedInsets()
            }}
        }}
"""
    text = text.replace(cache_anchor, fields, 1)

    start_anchor = "    override fun start() {"
    helpers = f"""    // {MARKER_V2}
    private fun defaultPrivacyDotPaddingDp(): Int {{
        val px = context.resources.getDimensionPixelSize(R.dimen.ongoing_appops_dot_min_padding)
        val dp = (px / context.resources.displayMetrics.density).roundToInt()
        return dp.coerceIn(0, 40)
    }}

    private fun reloadPlasmaInsetSettings() {{
        val cr = context.contentResolver
        landCutoutReserve =
            Settings.System.getIntForUser(
                cr,
                "aurora_sb_land_cutout_reserve",
                0,
                UserHandle.USER_CURRENT,
            ) == 1
        privacyDotMinPaddingDp =
            Settings.System.getIntForUser(
                    cr,
                    "aurora_privacy_dot_min_padding",
                    defaultPrivacyDotPaddingDp(),
                    UserHandle.USER_CURRENT,
                )
                .coerceIn(0, 40)
    }}

    private fun registerPlasmaInsetSettingsObserver() {{
        reloadPlasmaInsetSettings()
        val cr = context.contentResolver
        cr.registerContentObserver(
            Settings.System.getUriFor("aurora_sb_land_cutout_reserve"),
            false,
            plasmaInsetsObserver,
            UserHandle.USER_ALL,
        )
        cr.registerContentObserver(
            Settings.System.getUriFor("aurora_privacy_dot_min_padding"),
            false,
            plasmaInsetsObserver,
            UserHandle.USER_ALL,
        )
    }}

{start_anchor}"""
    text = text.replace(start_anchor, helpers, 1)

    start_body = """    override fun start() {
        configurationController.addCallback(this)"""
    text = text.replace(
        start_body,
        f"""    override fun start() {{
        // {MARKER_V2}
        registerPlasmaInsetSettingsObserver()
        configurationController.addCallback(this)""",
        1,
    )

    stop_body = """    override fun stop() {
        configurationController.removeCallback(this)"""
    if stop_body in text:
        text = text.replace(
            stop_body,
            f"""    override fun stop() {{
        // {MARKER_V2}
        context.contentResolver.unregisterContentObserver(plasmaInsetsObserver)
        configurationController.removeCallback(this)""",
            1,
        )

    old_calc_start = """    private fun getCalculatedAreaForRotation(
        sysUICutout: SysUICutoutInformation?,
        @Rotation targetRotation: Int,
        rotatedResources: Resources,
    ): Rect {
        val currentRotation = getExactRotation(context)

        val roundedCornerPadding =
            if (displayId == DEFAULT_DISPLAY) {
                rotatedResources.getDimensionPixelSize(R.dimen.rounded_corner_content_padding)
            } else {
                // Currently the padding is hardcoded for each device default display, and there is
                // no mapping between the rounded corner radius (that you could get from
                // Display#getRoundedCorner) and a padding value. The proper way of doing this is
                // using safe insets, that take this into account already.
                // For now, as external displays with corner radius are extremely uncommon, we're
                // just returning an hardcoded small padding.
                rotatedResources.getDimensionPixelSize(
                    R.dimen.status_bar_padding_without_rounded_corners
                )
            }
        val minDotPadding =
            if (isPrivacyDotEnabled)
                rotatedResources.getDimensionPixelSize(R.dimen.ongoing_appops_dot_min_padding)
            else 0"""

    if old_calc_start not in text:
        print(f"[plasma-sb-insets] 跳过: getCalculatedAreaForRotation block missing (maybe half-patched)")
        path.write_text(text, encoding="utf-8")
        return

    new_calc_start = f"""    private fun getCalculatedAreaForRotation(
        sysUICutout: SysUICutoutInformation?,
        @Rotation targetRotation: Int,
        rotatedResources: Resources,
    ): Rect {{
        val currentRotation = getExactRotation(context)

        // {MARKER_V2}: ignore cutout for landscape when not reserving (UDC / no-hole look)
        val effectiveCutout =
            if (
                !landCutoutReserve &&
                    (targetRotation == ROTATION_LANDSCAPE ||
                        targetRotation == ROTATION_SEASCAPE)
            ) {{
                null
            }} else {{
                sysUICutout
            }}

        val roundedCornerPadding =
            if (displayId == DEFAULT_DISPLAY) {{
                rotatedResources.getDimensionPixelSize(R.dimen.rounded_corner_content_padding)
            }} else {{
                rotatedResources.getDimensionPixelSize(
                    R.dimen.status_bar_padding_without_rounded_corners
                )
            }}
        // {MARKER_V2}: user privacy-dot placeholder (System setting; default from dimen)
        val minDotPadding =
            if (isPrivacyDotEnabled) {{
                (privacyDotMinPaddingDp * rotatedResources.displayMetrics.density).roundToInt()
            }} else {{
                0
            }}"""

    text = text.replace(old_calc_start, new_calc_start, 1)

    old_minmax = """        if (configurationController.isLayoutRtl) {
            minLeft = max(minDotPadding, roundedCornerPadding)
            minRight = roundedCornerPadding
        } else {
            minLeft = roundedCornerPadding
            minRight = max(minDotPadding, roundedCornerPadding)
        }"""
    new_minmax = f"""        // {MARKER_V2}
        val landReservePx =
            if (
                landCutoutReserve &&
                    (targetRotation == ROTATION_LANDSCAPE ||
                        targetRotation == ROTATION_SEASCAPE)
            ) {{
                93
            }} else {{
                0
            }}
        // Voltage/AOSP stock: LTR pads privacy-dot on the end only (not both sides).
        if (configurationController.isLayoutRtl) {{
            minLeft = max(minDotPadding, roundedCornerPadding)
            minRight = roundedCornerPadding
        }} else {{
            minLeft = roundedCornerPadding
            minRight = max(minDotPadding, roundedCornerPadding)
        }}
        if (landReservePx > 0) {{
            when (targetRotation) {{
                ROTATION_LANDSCAPE -> minLeft = max(minLeft, landReservePx)
                ROTATION_SEASCAPE -> minRight = max(minRight, landReservePx)
            }}
        }}"""
    text = text.replace(old_minmax, new_minmax, 1)
    text = fix_val_min_reassign(text)

    old_call = """        return calculateInsetsForRotationWithRotatedResources(
            currentRotation,
            targetRotation,
            sysUICutout,
            context.resources.configuration.windowConfiguration.maxBounds,"""
    new_call = """        return calculateInsetsForRotationWithRotatedResources(
            currentRotation,
            targetRotation,
            effectiveCutout,
            context.resources.configuration.windowConfiguration.maxBounds,"""
    if old_call in text:
        text = text.replace(old_call, new_call, 1)

    path.write_text(text, encoding="utf-8")
    print(f"[plasma-sb-insets] patched v2 {path}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(f"usage: {sys.argv[0]} <SOURCE_DIR or StatusBarContentInsetsProvider.kt>")
    arg = Path(sys.argv[1])
    if arg.is_dir():
        arg = (
            arg
            / "frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/layout/StatusBarContentInsetsProvider.kt"
        )
    if not arg.is_file():
        raise SystemExit(f"missing {arg}")
    patch(arg)
