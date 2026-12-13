// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.FontFamily

/**
 * Resolves a `.prism` resource path (`resources/<sha256>.ttf`, `shaders/...`, ...) for the active
 * theme. Hosts provide it once around [PrismHost]; the default is a loader that returns nothing so
 * a bare [PrismRecipeSurface] still works with literal fonts only.
 */
val LocalPrismResourceLoader = staticCompositionLocalOf<(String) -> ByteArray?> { { null } }

/**
 * The icon vocabulary of the active theme.
 *
 * [codepoints] maps the token a host passes in [NodeLabel.icon] (a legacy glyph such as `◇`, or a
 * semantic name such as `palette`) to a Unicode codepoint in [fontFamily]. Tokens that are not
 * mapped keep the original text-glyph rendering, which is what makes icon fonts a purely additive
 * theme capability: old packs, old hosts and mixed glyph/name vocabularies all keep working.
 */
@Immutable
data class PrismIconSpec(
    val fontFamily: FontFamily? = null,
    val codepoints: Map<String, Int> = emptyMap(),
)

val LocalPrismIconSpec = staticCompositionLocalOf { PrismIconSpec() }

/** A resolved icon: the text to draw plus the font family that must be used, if any. */
@Immutable
data class PrismResolvedIcon(
    val text: String,
    val fontFamily: FontFamily? = null,
)

/**
 * Turns a host icon token into drawable text.
 *
 * 1. Token present in the theme's `iconMap` and the icon font loaded → codepoint from the font.
 * 2. Token is a legacy single-glyph string → draw it with the inherited text style.
 * 3. Anything else (e.g. a bare semantic name in a theme without an icon font) → `null`, so the
 *    slot renders nothing instead of leaking an English word into the UI.
 */
@Composable
fun resolvePrismIcon(raw: String?): PrismResolvedIcon? {
    val token = raw?.trim().orEmpty()
    if (token.isEmpty()) return null
    val spec = LocalPrismIconSpec.current
    val codepoint = spec.codepoints[token]
    if (codepoint != null && spec.fontFamily != null && codepoint in 0..0x10FFFF) {
        return PrismResolvedIcon(String(Character.toChars(codepoint)), spec.fontFamily)
    }
    return if (isRenderableIconGlyph(token)) PrismResolvedIcon(token) else null
}

/**
 * True when [raw] is a short text glyph (`◇`, `↺`, `⌕`, ...) rather than a semantic name. Kept
 * from the original renderer so themes without an icon font keep every existing icon unchanged.
 */
fun isRenderableIconGlyph(raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return false
    if (trimmed.length > 2 && trimmed.all { it.code < 128 && (it.isLetterOrDigit() || it == '_' || it == '-') }) {
        return false
    }
    return true
}
