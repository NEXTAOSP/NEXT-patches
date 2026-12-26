// SPDX-License-Identifier: Apache-2.0
package org.prismengine.lockscreen

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Unified, decoupled lockscreen personalization contract shared across Prism Engine,
 * Prism Studio (`LockscreenStudioActivity`), SystemUI (`com.android.systemui.aurora.lockscreen`),
 * and Settings (`AuroraSettingsSyncStore`).
 *
 * Keeping all implicit action names, `Settings.Secure` keys, defaults, and serialization helpers
 * in `aurora_prism_core` avoids hardcoding ROM-specific package names (such as `uwuSettingsExt`)
 * so the entire lockscreen stack can be ported cleanly across AOSP/VoltageOS 17 bases.
 */
object AuroraLockscreenContract {

    /** Implicit intent action for launching the WYSIWYG Lockscreen Studio gallery. */
    const val ACTION_LOCKSCREEN_STUDIO = "org.auroraaosp.action.LOCKSCREEN_STUDIO"

    // ---- Aurora Lockscreen Settings.Secure Keys ----

    /** Long-press empty lockscreen area to open [ACTION_LOCKSCREEN_STUDIO] (`1` = on, `0` = off). */
    const val KEY_LONG_PRESS_EDIT = "aurora_ls_long_press_edit"

    /** Master toggle for the 4-slot lockscreen widget bar below the clock. */
    const val KEY_WIDGETS_ENABLED = "aurora_ls_widgets_enabled"

    /** Comma-separated ordered list of up to 4 widget slot IDs (e.g. `weather,battery,media,torch`). */
    const val KEY_WIDGETS_SLOTS = "aurora_ls_widgets_slots"

    /** Visual presentation style of lockscreen widget capsules (`glass_capsule`, `pill_outline`, `minimal_mono`). */
    const val KEY_WIDGETS_STYLE = "aurora_ls_widgets_style"

    /** Bottom-left lockscreen shortcut action ID. */
    const val KEY_SHORTCUT_LEFT = "aurora_ls_shortcut_left"

    /** Bottom-right lockscreen shortcut action ID. */
    const val KEY_SHORTCUT_RIGHT = "aurora_ls_shortcut_right"

    /** Master toggle for new-notification / AOD edge breathing light overlay. */
    const val KEY_EDGE_LIGHT_ENABLED = "aurora_ls_edge_light_enabled"

    /** Edge light animation style (`pulse`, `wave`, `neon_arc`, `prism_ribbon`). */
    const val KEY_EDGE_LIGHT_STYLE = "aurora_ls_edge_light_style"

    /** Edge light color source (`prism_token`, `notification`, `wallpaper`, `custom`). */
    const val KEY_EDGE_LIGHT_COLOR_MODE = "aurora_ls_edge_light_color_mode"

    /** ARGB integer color used when [KEY_EDGE_LIGHT_COLOR_MODE] is `custom`. */
    const val KEY_EDGE_LIGHT_CUSTOM_COLOR = "aurora_ls_edge_light_custom_color"

    // ---- Lockscreen Custom Signature Keys ----

    /** Master toggle for the custom lockscreen signature (`1` = on, `0` = off). */
    const val KEY_SIGNATURE_ENABLED = "aurora_ls_signature_enabled"

    /** Custom signature text shown on the lockscreen (up to [MAX_SIGNATURE_LENGTH] chars). */
    const val KEY_SIGNATURE_TEXT = "aurora_ls_signature_text"

    /** Visual style of the signature (`minimal`, `glass_pill`, `italic_quote`, `accent_dot`). */
    const val KEY_SIGNATURE_STYLE = "aurora_ls_signature_style"

    /** Vertical placement of the signature (`below_widgets`, `above_clock`, `bottom_hint`). */
    const val KEY_SIGNATURE_POSITION = "aurora_ls_signature_position"

    /** Whether to continue showing the signature in low-power monochrome on AOD (`1` = on, `0` = off). */
    const val KEY_SIGNATURE_SHOW_AOD = "aurora_ls_signature_show_aod"

    // ---- Shared Clock / Depth Bridge Keys (Decoupled from uwuSettingsExt) ----

    /** Dynamic / Penguin lockscreen clock style preset (`minimal`, `dynamic`, `bold`, `editorial`, `vertical`). */
    const val KEY_CLOCK_STYLE = "aurora_dynamic_clock_preset"

    /** Dynamic lockscreen clock master toggle (`1` = on, `0` = off). */
    const val KEY_CLOCK_ENABLED = "aurora_dynamic_clock_enabled"

    /** Lockscreen clock typography family (`system`, `serif`, `condensed`, `rounded`, `mono`). */
    const val KEY_CLOCK_FONT = "aurora_ls_clock_font"

    /** Wallpaper subject depth-layering toggle (`1` = on, `0` = off). */
    const val KEY_CLOCK_DEPTH_ENABLED = "aurora_ls_clock_depth_enabled"

    // ---- Defaults & Allowed Values ----

    const val MAX_WIDGET_SLOTS = 4
    const val MAX_SIGNATURE_LENGTH = 80
    const val DEFAULT_LONG_PRESS_EDIT = true
    const val DEFAULT_WIDGETS_ENABLED = true
    const val DEFAULT_WIDGETS_SLOTS = "weather,battery,media,torch"
    const val DEFAULT_WIDGETS_STYLE = "glass_capsule"
    const val DEFAULT_SHORTCUT_LEFT = "flashlight"
    const val DEFAULT_SHORTCUT_RIGHT = "camera"
    const val DEFAULT_EDGE_LIGHT_ENABLED = true
    const val DEFAULT_EDGE_LIGHT_STYLE = "pulse"
    const val DEFAULT_EDGE_LIGHT_COLOR_MODE = "prism_token"
    const val DEFAULT_EDGE_LIGHT_CUSTOM_COLOR = 0xFF64B5F6.toInt()
    const val DEFAULT_SIGNATURE_ENABLED = false
    const val DEFAULT_SIGNATURE_TEXT = ""
    const val DEFAULT_SIGNATURE_STYLE = "minimal"
    const val DEFAULT_SIGNATURE_POSITION = "below_widgets"
    const val DEFAULT_SIGNATURE_SHOW_AOD = true
    const val DEFAULT_CLOCK_STYLE = "dynamic"
    const val DEFAULT_CLOCK_FONT = "system"
    const val DEFAULT_CLOCK_DEPTH_ENABLED = true

    val WIDGET_SLOT_CATALOG = listOf(
        "weather",
        "battery",
        "media",
        "torch",
        "wifi",
        "bluetooth",
        "dnd",
        "alarm",
        "calendar",
        "none",
    )

    val WIDGET_STYLES = listOf(
        "glass_capsule",
        "pill_outline",
        "minimal_mono",
    )

    val SHORTCUT_CATALOG = listOf(
        "none",
        "flashlight",
        "camera",
        "qr_scanner",
        "wallet",
        "dnd",
        "mute",
        "notes",
        "calculator",
    )

    val EDGE_LIGHT_STYLES = listOf(
        "pulse",
        "wave",
        "neon_arc",
        "prism_ribbon",
    )

    val EDGE_LIGHT_COLOR_MODES = listOf(
        "prism_token",
        "notification",
        "wallpaper",
        "custom",
    )

    val SIGNATURE_STYLES = listOf(
        "minimal",
        "glass_pill",
        "italic_quote",
        "accent_dot",
    )

    val SIGNATURE_POSITIONS = listOf(
        "below_widgets",
        "above_clock",
        "bottom_hint",
    )

    val CLOCK_STYLES = listOf(
        "minimal",
        "dynamic",
        "bold",
        "editorial",
        "vertical",
    )

    val CLOCK_FONTS = listOf(
        "system",
        "serif",
        "condensed",
        "rounded",
        "mono",
    )

    /** All `aurora_ls_*` keys to observe in `Settings.Secure` ContentObservers. */
    val ALL_SECURE_KEYS: List<String> = listOf(
        KEY_LONG_PRESS_EDIT,
        KEY_WIDGETS_ENABLED,
        KEY_WIDGETS_SLOTS,
        KEY_WIDGETS_STYLE,
        KEY_SHORTCUT_LEFT,
        KEY_SHORTCUT_RIGHT,
        KEY_EDGE_LIGHT_ENABLED,
        KEY_EDGE_LIGHT_STYLE,
        KEY_EDGE_LIGHT_COLOR_MODE,
        KEY_EDGE_LIGHT_CUSTOM_COLOR,
        KEY_SIGNATURE_ENABLED,
        KEY_SIGNATURE_TEXT,
        KEY_SIGNATURE_STYLE,
        KEY_SIGNATURE_POSITION,
        KEY_SIGNATURE_SHOW_AOD,
    )

    /** Extended list including shared clock font & depth keys. */
    val ALL_LOCKSCREEN_AND_CLOCK_KEYS: List<String> = ALL_SECURE_KEYS + listOf(
        KEY_CLOCK_ENABLED,
        KEY_CLOCK_STYLE,
        KEY_CLOCK_FONT,
        KEY_CLOCK_DEPTH_ENABLED,
    )

    data class Config(
        val longPressEdit: Boolean = DEFAULT_LONG_PRESS_EDIT,
        val widgetsEnabled: Boolean = DEFAULT_WIDGETS_ENABLED,
        val widgetSlots: List<String> = parseSlots(DEFAULT_WIDGETS_SLOTS),
        val widgetsStyle: String = DEFAULT_WIDGETS_STYLE,
        val shortcutLeft: String = DEFAULT_SHORTCUT_LEFT,
        val shortcutRight: String = DEFAULT_SHORTCUT_RIGHT,
        val edgeLightEnabled: Boolean = DEFAULT_EDGE_LIGHT_ENABLED,
        val edgeLightStyle: String = DEFAULT_EDGE_LIGHT_STYLE,
        val edgeLightColorMode: String = DEFAULT_EDGE_LIGHT_COLOR_MODE,
        val edgeLightCustomColor: Int = DEFAULT_EDGE_LIGHT_CUSTOM_COLOR,
        val signatureEnabled: Boolean = DEFAULT_SIGNATURE_ENABLED,
        val signatureText: String = DEFAULT_SIGNATURE_TEXT,
        val signatureStyle: String = DEFAULT_SIGNATURE_STYLE,
        val signaturePosition: String = DEFAULT_SIGNATURE_POSITION,
        val signatureShowAod: Boolean = DEFAULT_SIGNATURE_SHOW_AOD,
        val clockEnabled: Boolean = true,
        val clockStyle: String = DEFAULT_CLOCK_STYLE,
        val clockFont: String = DEFAULT_CLOCK_FONT,
        val clockDepthEnabled: Boolean = DEFAULT_CLOCK_DEPTH_ENABLED,
    ) {
        val effectiveSignatureText: String
            get() = sanitizeSignature(signatureText)

        val hasVisibleSignature: Boolean
            get() = signatureEnabled && effectiveSignatureText.isNotEmpty()
    }

    fun sanitizeSignature(raw: String?): String =
        raw.orEmpty()
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(Regex("\n{2,}"), "\n")
            .trim()
            .take(MAX_SIGNATURE_LENGTH)

    fun parseSlots(raw: String?): List<String> {
        val parsed = raw.orEmpty()
            .split(',')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() && it in WIDGET_SLOT_CATALOG }
            .take(MAX_WIDGET_SLOTS)
            .toMutableList()
        if (parsed.isEmpty()) {
            return DEFAULT_WIDGETS_SLOTS.split(',')
        }
        while (parsed.size < MAX_WIDGET_SLOTS) {
            parsed.add("none")
        }
        return parsed
    }

    fun serializeSlots(slots: List<String>): String =
        slots.take(MAX_WIDGET_SLOTS)
            .map { id -> id.trim().lowercase().takeIf { it in WIDGET_SLOT_CATALOG } ?: "none" }
            .let { list ->
                if (list.size >= MAX_WIDGET_SLOTS) list
                else list + List(MAX_WIDGET_SLOTS - list.size) { "none" }
            }
            .joinToString(",")

    fun read(cr: ContentResolver): Config = Config(
        longPressEdit = readBool(cr, KEY_LONG_PRESS_EDIT, DEFAULT_LONG_PRESS_EDIT),
        widgetsEnabled = readBool(cr, KEY_WIDGETS_ENABLED, DEFAULT_WIDGETS_ENABLED),
        widgetSlots = parseSlots(readString(cr, KEY_WIDGETS_SLOTS, DEFAULT_WIDGETS_SLOTS)),
        widgetsStyle = readString(cr, KEY_WIDGETS_STYLE, DEFAULT_WIDGETS_STYLE)
            .takeIf { it in WIDGET_STYLES } ?: DEFAULT_WIDGETS_STYLE,
        shortcutLeft = readString(cr, KEY_SHORTCUT_LEFT, DEFAULT_SHORTCUT_LEFT)
            .takeIf { it in SHORTCUT_CATALOG } ?: DEFAULT_SHORTCUT_LEFT,
        shortcutRight = readString(cr, KEY_SHORTCUT_RIGHT, DEFAULT_SHORTCUT_RIGHT)
            .takeIf { it in SHORTCUT_CATALOG } ?: DEFAULT_SHORTCUT_RIGHT,
        edgeLightEnabled = readBool(cr, KEY_EDGE_LIGHT_ENABLED, DEFAULT_EDGE_LIGHT_ENABLED),
        edgeLightStyle = readString(cr, KEY_EDGE_LIGHT_STYLE, DEFAULT_EDGE_LIGHT_STYLE)
            .takeIf { it in EDGE_LIGHT_STYLES } ?: DEFAULT_EDGE_LIGHT_STYLE,
        edgeLightColorMode = readString(cr, KEY_EDGE_LIGHT_COLOR_MODE, DEFAULT_EDGE_LIGHT_COLOR_MODE)
            .takeIf { it in EDGE_LIGHT_COLOR_MODES } ?: DEFAULT_EDGE_LIGHT_COLOR_MODE,
        edgeLightCustomColor = readInt(cr, KEY_EDGE_LIGHT_CUSTOM_COLOR, DEFAULT_EDGE_LIGHT_CUSTOM_COLOR),
        signatureEnabled = readBool(cr, KEY_SIGNATURE_ENABLED, DEFAULT_SIGNATURE_ENABLED),
        signatureText = sanitizeSignature(readRawString(cr, KEY_SIGNATURE_TEXT, DEFAULT_SIGNATURE_TEXT)),
        signatureStyle = readString(cr, KEY_SIGNATURE_STYLE, DEFAULT_SIGNATURE_STYLE)
            .takeIf { it in SIGNATURE_STYLES } ?: DEFAULT_SIGNATURE_STYLE,
        signaturePosition = readString(cr, KEY_SIGNATURE_POSITION, DEFAULT_SIGNATURE_POSITION)
            .takeIf { it in SIGNATURE_POSITIONS } ?: DEFAULT_SIGNATURE_POSITION,
        signatureShowAod = readBool(cr, KEY_SIGNATURE_SHOW_AOD, DEFAULT_SIGNATURE_SHOW_AOD),
        clockEnabled = readBool(cr, KEY_CLOCK_ENABLED, true),
        clockStyle = readString(cr, KEY_CLOCK_STYLE, DEFAULT_CLOCK_STYLE)
            .takeIf { it in CLOCK_STYLES } ?: DEFAULT_CLOCK_STYLE,
        clockFont = readString(cr, KEY_CLOCK_FONT, DEFAULT_CLOCK_FONT)
            .takeIf { it in CLOCK_FONTS } ?: DEFAULT_CLOCK_FONT,
        clockDepthEnabled = readBool(cr, KEY_CLOCK_DEPTH_ENABLED, DEFAULT_CLOCK_DEPTH_ENABLED),
    )

    fun resetToDefaults(context: Context) {
        writeBool(context, KEY_LONG_PRESS_EDIT, DEFAULT_LONG_PRESS_EDIT)
        writeBool(context, KEY_WIDGETS_ENABLED, DEFAULT_WIDGETS_ENABLED)
        writeString(context, KEY_WIDGETS_SLOTS, DEFAULT_WIDGETS_SLOTS)
        writeString(context, KEY_WIDGETS_STYLE, DEFAULT_WIDGETS_STYLE)
        writeString(context, KEY_SHORTCUT_LEFT, DEFAULT_SHORTCUT_LEFT)
        writeString(context, KEY_SHORTCUT_RIGHT, DEFAULT_SHORTCUT_RIGHT)
        writeBool(context, KEY_EDGE_LIGHT_ENABLED, DEFAULT_EDGE_LIGHT_ENABLED)
        writeString(context, KEY_EDGE_LIGHT_STYLE, DEFAULT_EDGE_LIGHT_STYLE)
        writeString(context, KEY_EDGE_LIGHT_COLOR_MODE, DEFAULT_EDGE_LIGHT_COLOR_MODE)
        writeInt(context, KEY_EDGE_LIGHT_CUSTOM_COLOR, DEFAULT_EDGE_LIGHT_CUSTOM_COLOR)
        writeBool(context, KEY_SIGNATURE_ENABLED, DEFAULT_SIGNATURE_ENABLED)
        writeString(context, KEY_SIGNATURE_TEXT, DEFAULT_SIGNATURE_TEXT)
        writeString(context, KEY_SIGNATURE_STYLE, DEFAULT_SIGNATURE_STYLE)
        writeString(context, KEY_SIGNATURE_POSITION, DEFAULT_SIGNATURE_POSITION)
        writeBool(context, KEY_SIGNATURE_SHOW_AOD, DEFAULT_SIGNATURE_SHOW_AOD)
        writeBool(context, KEY_CLOCK_ENABLED, true)
        writeString(context, KEY_CLOCK_STYLE, DEFAULT_CLOCK_STYLE)
        writeString(context, KEY_CLOCK_FONT, DEFAULT_CLOCK_FONT)
        writeBool(context, KEY_CLOCK_DEPTH_ENABLED, DEFAULT_CLOCK_DEPTH_ENABLED)
    }

    fun createStudioIntent(): Intent = Intent(ACTION_LOCKSCREEN_STUDIO).apply {
        addCategory(Intent.CATEGORY_DEFAULT)
    }

    fun writeBool(context: Context, key: String, value: Boolean) {
        runCatching {
            Settings.Secure.putInt(context.contentResolver, key, if (value) 1 else 0)
        }
    }

    fun writeString(context: Context, key: String, value: String) {
        runCatching {
            Settings.Secure.putString(context.contentResolver, key, value)
        }
    }

    fun writeInt(context: Context, key: String, value: Int) {
        runCatching {
            Settings.Secure.putInt(context.contentResolver, key, value)
        }
    }

    private fun readBool(cr: ContentResolver, key: String, default: Boolean): Boolean =
        runCatching {
            Settings.Secure.getInt(cr, key, if (default) 1 else 0) != 0
        }.getOrDefault(default)

    private fun readInt(cr: ContentResolver, key: String, default: Int): Int =
        runCatching {
            Settings.Secure.getInt(cr, key, default)
        }.getOrDefault(default)

    private fun readString(cr: ContentResolver, key: String, default: String): String =
        runCatching {
            Settings.Secure.getString(cr, key)?.takeIf { it.isNotBlank() } ?: default
        }.getOrDefault(default)

    private fun readRawString(cr: ContentResolver, key: String, default: String): String =
        runCatching {
            Settings.Secure.getString(cr, key) ?: default
        }.getOrDefault(default)
}
