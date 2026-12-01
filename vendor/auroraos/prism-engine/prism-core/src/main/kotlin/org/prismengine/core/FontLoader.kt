// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily as AndroidFontFamily
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontFamily
import java.nio.ByteBuffer
import java.util.Locale

/**
 * Resolves a Prism font specification (`""`, `"default"`, `"sans-serif"`, `"serif"`,
 * `"monospace"`, `"cursive"`, or a pack resource path `"resources/<sha256>.(ttf|otf)"`)
 * into a Compose [FontFamily].
 *
 * Custom TTF/OTF bytes are loaded purely in-memory via [Font.Builder] (API 29+) with
 * automatic `"sans-serif"` fallback so missing glyphs (e.g. CJK characters in a Latin-only
 * font) render cleanly. Returns `null` on invalid or missing fonts so callers safely fall
 * back to the system default typography.
 */
fun resolvePrismFontFamily(
    spec: String,
    resourceLoader: (String) -> ByteArray? = { null },
): FontFamily? {
    val trimmed = spec.trim()
    if (trimmed.isEmpty() || trimmed.equals("default", ignoreCase = true)) return null
    when (trimmed.lowercase(Locale.ROOT)) {
        "sans-serif", "sans" -> return FontFamily.SansSerif
        "serif" -> return FontFamily.Serif
        "monospace", "mono" -> return FontFamily.Monospace
        "cursive" -> return FontFamily.Cursive
    }
    val bytes = resourceLoader(trimmed) ?: return null
    return loadFontFamilyFromBytes(bytes)
}

internal fun loadFontFamilyFromBytes(bytes: ByteArray): FontFamily? {
    if (bytes.size < 12) return null
    return runCatching {
        val buffer = ByteBuffer.allocateDirect(bytes.size).apply {
            put(bytes)
            flip()
        }
        val font = Font.Builder(buffer).build()
        val androidFamily = AndroidFontFamily.Builder(font).build()
        val typeface = Typeface.CustomFallbackBuilder(androidFamily)
            .setSystemFallback("sans-serif")
            .build()
        FontFamily(typeface)
    }.getOrNull()
}

fun applyPrismFonts(
    base: Typography,
    body: FontFamily?,
    display: FontFamily?,
): Typography {
    if (body == null && display == null) return base
    val bodyFamily = body ?: display
    val displayFamily = display ?: body
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = displayFamily),
        displayMedium = base.displayMedium.copy(fontFamily = displayFamily),
        displaySmall = base.displaySmall.copy(fontFamily = displayFamily),
        headlineLarge = base.headlineLarge.copy(fontFamily = displayFamily),
        headlineMedium = base.headlineMedium.copy(fontFamily = displayFamily),
        headlineSmall = base.headlineSmall.copy(fontFamily = displayFamily),
        titleLarge = base.titleLarge.copy(fontFamily = displayFamily),
        titleMedium = base.titleMedium.copy(fontFamily = bodyFamily),
        titleSmall = base.titleSmall.copy(fontFamily = bodyFamily),
        bodyLarge = base.bodyLarge.copy(fontFamily = bodyFamily),
        bodyMedium = base.bodyMedium.copy(fontFamily = bodyFamily),
        bodySmall = base.bodySmall.copy(fontFamily = bodyFamily),
        labelLarge = base.labelLarge.copy(fontFamily = bodyFamily),
        labelMedium = base.labelMedium.copy(fontFamily = bodyFamily),
        labelSmall = base.labelSmall.copy(fontFamily = bodyFamily),
    )
}
