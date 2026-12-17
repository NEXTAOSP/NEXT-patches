/*
 * SPDX-FileCopyrightText: 2026 AuroraAOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.launcher3.prism

import android.graphics.Color
import android.os.SystemClock
import android.util.Log
import org.json.JSONObject
import java.io.File

/**
 * Reads declarative Prism Launcher theme configuration (`/data/system/prism/active/system/launcher.json`).
 * Returns null whenever no Prism pack is active, safe mode is armed, or `system/launcher.json` is absent.
 */
object PrismLauncherTheme {
    private const val TAG = "PrismLauncherTheme"
    private const val GENERATION_POLL_MS = 500L

    private val ACTIVE = File("/data/system/prism/active")
    private val GENERATION_FILE = File("/data/system/prism/generation.txt")
    private val SAFE_MODE_FLAG = File("/data/system/prism/safe_mode.flag")

    data class CellFrameSpec(
        val enabled: Boolean = false,
        val style: String = "none",
        val cornerRadiusDp: Float = 0f,
        val dividerWidthDp: Float = 1f,
        val dividerDarkColor: Int = 0x36000000,
        val dividerHighlightColor: Int = 0x24FFFFFF,
    )

    data class DockSpec(
        val style: String = "stock",
        val heightDp: Int = 0,
        val hideQsb: Boolean = false,
        val showLabels: Boolean = true,
        val topDividerWidthDp: Float = 0f,
        val topDividerDarkColor: Int = 0x45000000,
        val topDividerHighlightColor: Int = 0x2AFFFFFF,
        val backgroundDark: Int = 0,
        val backgroundLight: Int = 0,
    )

    data class IconLabelSpec(
        val visible: Boolean = true,
        val textSizeSp: Float = 12f,
        val fontWeight: Int = 400,
        val colorDark: Int? = null,
        val colorLight: Int? = null,
        val shadowColor: Int? = null,
        val shadowRadiusDp: Float = 0f,
        val shadowDyDp: Float = 0f,
    )

    data class BadgeSpec(
        val style: String = "stock",
        val backgroundColor: Int = 0xFFD93829.toInt(),
        val borderColor: Int = Color.WHITE,
        val borderWidthDp: Float = 1.5f,
        val sizeDp: Float = 20f,
        val textColor: Int = Color.WHITE,
        val textSizeSp: Float = 11f,
    )

    data class FolderSpec(
        val iconStyle: String = "stock",
        val plaqueBackgroundColor: Int = 0xFFF3F4F6.toInt(),
        val plaqueBorderColor: Int = 0x2E000000,
        val plaqueCornerRadiusDp: Float = 10f,
        val shelfDividerColor: Int = 0x26000000,
        val shelfDividerWidthDp: Float = 1f,
    )

    data class LauncherSpec(
        val enabled: Boolean = false,
        val cellFrame: CellFrameSpec = CellFrameSpec(),
        val dock: DockSpec = DockSpec(),
        val iconLabel: IconLabelSpec = IconLabelSpec(),
        val badge: BadgeSpec = BadgeSpec(),
        val folder: FolderSpec = FolderSpec(),
    )

    private var cachedGeneration = Long.MIN_VALUE
    private var lastCheckMs = 0L
    private var cachedSpec: LauncherSpec? = null

    @JvmStatic
    fun isActive(): Boolean = !SAFE_MODE_FLAG.exists() && GENERATION_FILE.isFile

    @JvmStatic
    @Synchronized
    fun spec(): LauncherSpec? {
        if (!isActive()) {
            cachedSpec = null
            cachedGeneration = Long.MIN_VALUE
            return null
        }
        val now = SystemClock.uptimeMillis()
        if (cachedGeneration != Long.MIN_VALUE && now - lastCheckMs < GENERATION_POLL_MS) {
            return cachedSpec
        }
        lastCheckMs = now
        val gen = runCatching { GENERATION_FILE.readText().trim().toLongOrNull() ?: Long.MIN_VALUE }
            .getOrDefault(Long.MIN_VALUE)
        if (gen == cachedGeneration) return cachedSpec
        cachedGeneration = gen
        cachedSpec = readLauncherSpec()
        return cachedSpec
    }

    @JvmStatic
    fun dock(): DockSpec? = spec()?.takeIf { it.enabled }?.dock

    private fun parseColor(raw: String?, fallback: Int): Int =
        parseColorOrNull(raw) ?: fallback

    private fun parseColorOrNull(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        return runCatching { Color.parseColor(raw.trim()) }.getOrNull()
    }

    private fun readLauncherSpec(): LauncherSpec? {
        val file = listOf(
            File(File(ACTIVE, "system"), "launcher.json"),
            File(ACTIVE, "launcher.json"),
        ).firstOrNull { it.isFile } ?: return null
        val root = runCatching { JSONObject(file.readText()) }.getOrElse {
            Log.w(TAG, "Unreadable launcher.json", it)
            return null
        }
        if (!root.optBoolean("enabled", true)) return null

        val cellFrame = root.optJSONObject("cellFrame")?.let { c ->
            CellFrameSpec(
                enabled = c.optBoolean("enabled", false),
                style = c.optString("style", "none").trim().lowercase(),
                cornerRadiusDp = c.optDouble("cornerRadiusDp", 0.0).toFloat().coerceIn(0f, 32f),
                dividerWidthDp = c.optDouble("dividerWidthDp", 1.0).toFloat().coerceIn(0f, 4f),
                dividerDarkColor = parseColor(c.optString("dividerDarkColor", null), 0x36000000),
                dividerHighlightColor = parseColor(c.optString("dividerHighlightColor", null), 0x24FFFFFF),
            )
        } ?: CellFrameSpec()

        val dock = root.optJSONObject("dock")?.let { d ->
            DockSpec(
                style = d.optString("style", "stock").trim().lowercase(),
                heightDp = d.optInt("heightDp", 0).coerceIn(0, 160),
                hideQsb = d.optBoolean("hideQsb", false),
                showLabels = d.optBoolean("showLabels", true),
                topDividerWidthDp = d.optDouble("topDividerWidthDp", 0.0).toFloat().coerceIn(0f, 4f),
                topDividerDarkColor = parseColor(d.optString("topDividerDarkColor", null), 0x45000000),
                topDividerHighlightColor = parseColor(d.optString("topDividerHighlightColor", null), 0x2AFFFFFF),
                backgroundDark = parseColor(d.optString("backgroundDark", null), 0),
                backgroundLight = parseColor(d.optString("backgroundLight", null), 0),
            )
        } ?: DockSpec()

        val iconLabel = root.optJSONObject("icons")?.optJSONObject("label")?.let { l ->
            IconLabelSpec(
                visible = l.optBoolean("visible", true),
                textSizeSp = l.optDouble("textSizeSp", 12.0).toFloat().coerceIn(8f, 20f),
                fontWeight = l.optInt("fontWeight", 400).coerceIn(100, 900),
                colorDark = parseColorOrNull(if (l.isNull("colorDark")) null else l.optString("colorDark", null)),
                colorLight = parseColorOrNull(if (l.isNull("colorLight")) null else l.optString("colorLight", null)),
                shadowColor = parseColorOrNull(if (l.isNull("shadowColor")) null else l.optString("shadowColor", null)),
                shadowRadiusDp = l.optDouble("shadowRadiusDp", 0.0).toFloat().coerceIn(0f, 8f),
                shadowDyDp = l.optDouble("shadowDyDp", 0.0).toFloat().coerceIn(0f, 8f),
            )
        } ?: IconLabelSpec()

        val badge = root.optJSONObject("badge")?.let { b ->
            BadgeSpec(
                style = b.optString("style", "stock").trim().lowercase(),
                backgroundColor = parseColor(b.optString("backgroundColor", null), 0xFFD93829.toInt()),
                borderColor = parseColor(b.optString("borderColor", null), Color.WHITE),
                borderWidthDp = b.optDouble("borderWidthDp", 1.5).toFloat().coerceIn(0f, 4f),
                sizeDp = b.optDouble("sizeDp", 20.0).toFloat().coerceIn(12f, 32f),
                textColor = parseColor(b.optString("textColor", null), Color.WHITE),
                textSizeSp = b.optDouble("textSizeSp", 11.0).toFloat().coerceIn(8f, 16f),
            )
        } ?: BadgeSpec()

        val folder = root.optJSONObject("folder")?.let { f ->
            FolderSpec(
                iconStyle = f.optString("iconStyle", "stock").trim().lowercase(),
                plaqueBackgroundColor = parseColor(f.optString("plaqueBackgroundColor", null), 0xFFF3F4F6.toInt()),
                plaqueBorderColor = parseColor(f.optString("plaqueBorderColor", null), 0x2E000000),
                plaqueCornerRadiusDp = f.optDouble("plaqueCornerRadiusDp", 10.0).toFloat().coerceIn(0f, 32f),
                shelfDividerColor = parseColor(f.optString("shelfDividerColor", null), 0x26000000),
                shelfDividerWidthDp = f.optDouble("shelfDividerWidthDp", 1.0).toFloat().coerceIn(0f, 4f),
            )
        } ?: FolderSpec()

        return LauncherSpec(
            enabled = true,
            cellFrame = cellFrame,
            dock = dock,
            iconLabel = iconLabel,
            badge = badge,
            folder = folder,
        )
    }
}
