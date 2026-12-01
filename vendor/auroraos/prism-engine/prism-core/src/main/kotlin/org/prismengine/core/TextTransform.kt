// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import androidx.compose.runtime.Immutable
import java.util.Locale

enum class TextScope { All, AppTitle, Section, Heading, Title, Subtitle, Value, Button }
enum class TextCase { None, Upper, Lower }

/**
 * A single precompiled standard-regex text transform rule (supports `$0`, `$1`... capture groups).
 */
@Immutable
data class TextTransformRule(
    val pattern: String,
    val replacement: String,
    val scope: TextScope = TextScope.All,
    val ignoreCase: Boolean = false,
) {
    init {
        require(replacement.length <= MAX_REPLACEMENT_LENGTH) { "Text rule replacement length out of range" }
    }

    private val compiled: Regex = compileSafe(pattern, ignoreCase)

    fun applyTo(input: String): String {
        if (input.isEmpty()) return input
        return runCatching { compiled.replace(input, replacement) }.getOrDefault(input)
    }

    companion object {
        private const val MAX_PATTERN_LENGTH = 256
        private const val MAX_REPLACEMENT_LENGTH = 128
        // Reject obvious catastrophic-backtracking nested quantifiers like `(a+)+` or `(.*)*`.
        private val NESTED_QUANTIFIER = Regex("""\([^)]*[+*][^)]*\)[+*?]""")

        private fun compileSafe(pattern: String, ignoreCase: Boolean): Regex {
            require(pattern.length in 1..MAX_PATTERN_LENGTH) { "Text rule pattern length out of range" }
            require(!NESTED_QUANTIFIER.containsMatchIn(pattern)) {
                "Text rule pattern rejected due to nested quantifier backtracking risk: $pattern"
            }
            val options = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
            return Regex(pattern, options)
        }

        internal fun validateReplacement(replacement: String) {
            require(replacement.length <= MAX_REPLACEMENT_LENGTH) { "Text rule replacement length out of range" }
        }
    }
}

/**
 * Precompiled, zero-overhead-when-empty text transformation pipeline applied across all UI text.
 */
@Immutable
data class PrismTextPipeline(
    val rules: List<TextTransformRule> = emptyList(),
    val defaultCase: TextCase = TextCase.None,
    val scopeCases: Map<TextScope, TextCase> = emptyMap(),
) {
    val isIdentity: Boolean = rules.isEmpty() && defaultCase == TextCase.None && scopeCases.isEmpty()

    fun apply(text: String, scope: TextScope = TextScope.All): String {
        if (text.isEmpty() || isIdentity) return text
        var current = text
        for (rule in rules) {
            if (rule.scope == TextScope.All || rule.scope == scope) {
                current = rule.applyTo(current)
                if (current.length > MAX_OUTPUT_LENGTH) {
                    current = current.take(MAX_OUTPUT_LENGTH)
                }
            }
        }
        val targetCase = scopeCases[scope] ?: defaultCase
        return when (targetCase) {
            TextCase.None -> current
            TextCase.Upper -> current.uppercase(Locale.getDefault())
            TextCase.Lower -> current.lowercase(Locale.getDefault())
        }
    }

    companion object {
        const val MAX_RULES = 32
        private const val MAX_OUTPUT_LENGTH = 256
    }
}
