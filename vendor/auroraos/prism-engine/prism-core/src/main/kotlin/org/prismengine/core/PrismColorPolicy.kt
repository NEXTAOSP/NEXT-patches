// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

/**
 * Shared Settings.Secure key name for AOSP host apps that expose a "follow system colours" toggle.
 * Reading the setting is the host's responsibility; `:prism-core` itself never touches
 * `android.provider.Settings`.
 */
const val PRISM_FOLLOW_SYSTEM_COLORS = "prism_follow_system_colors"

fun PrismColorRoles.isExplicit(): Boolean =
    primary != null || onPrimary != null || background != null || onBackground != null ||
        surface != null || onSurface != null || surfaceVariant != null || onSurfaceVariant != null

/** True when the active pack asked for colours of its own rather than "follow the host". */
fun PrismAppearance.declaresOwnColors(): Boolean =
    palette != PaletteMode.Dynamic || roles.isExplicit() || darkRoles.isExplicit()
