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
    fun androidx.compose.ui.text.TextStyle.withBody() = copy(fontFamily = bodyFamily)
    fun androidx.compose.ui.text.TextStyle.withDisplay() = copy(fontFamily = displayFamily)
    return base.copy(
        // Classic 15-style scale.
        displayLarge = base.displayLarge.withDisplay(),
        displayMedium = base.displayMedium.withDisplay(),
        displaySmall = base.displaySmall.withDisplay(),
        headlineLarge = base.headlineLarge.withDisplay(),
        headlineMedium = base.headlineMedium.withDisplay(),
        headlineSmall = base.headlineSmall.withDisplay(),
        titleLarge = base.titleLarge.withDisplay(),
        titleMedium = base.titleMedium.withBody(),
        titleSmall = base.titleSmall.withBody(),
        bodyLarge = base.bodyLarge.withBody(),
        bodyMedium = base.bodyMedium.withBody(),
        bodySmall = base.bodySmall.withBody(),
        labelLarge = base.labelLarge.withBody(),
        labelMedium = base.labelMedium.withBody(),
        labelSmall = base.labelSmall.withBody(),
        // Material 3 Expressive adds 15 emphasized styles; a custom font must cover them too,
        // otherwise any M3E component that switches to an Emphasized style silently falls back to
        // the system font.
        displayLargeEmphasized = base.displayLargeEmphasized.withDisplay(),
        displayMediumEmphasized = base.displayMediumEmphasized.withDisplay(),
        displaySmallEmphasized = base.displaySmallEmphasized.withDisplay(),
        headlineLargeEmphasized = base.headlineLargeEmphasized.withDisplay(),
        headlineMediumEmphasized = base.headlineMediumEmphasized.withDisplay(),
        headlineSmallEmphasized = base.headlineSmallEmphasized.withDisplay(),
        titleLargeEmphasized = base.titleLargeEmphasized.withDisplay(),
        titleMediumEmphasized = base.titleMediumEmphasized.withBody(),
        titleSmallEmphasized = base.titleSmallEmphasized.withBody(),
        bodyLargeEmphasized = base.bodyLargeEmphasized.withBody(),
        bodyMediumEmphasized = base.bodyMediumEmphasized.withBody(),
        bodySmallEmphasized = base.bodySmallEmphasized.withBody(),
        labelLargeEmphasized = base.labelLargeEmphasized.withBody(),
        labelMediumEmphasized = base.labelMediumEmphasized.withBody(),
        labelSmallEmphasized = base.labelSmallEmphasized.withBody(),
    )
}
