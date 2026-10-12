/*
 * AuroraOS: Rising power menu skin drawables (baked into SystemUI, no product overlay).
 */
package com.android.systemui.globalactions.compose

import android.content.Context
import android.provider.Settings
import com.android.systemui.res.R

object PlasmaPowerMenuStyles {
    const val SETTING = "aurora_powermenu_style"

    fun readStyleIndex(context: Context): Int {
        return Settings.Secure.getInt(context.contentResolver, SETTING, 5).coerceIn(0, 5)
    }

    fun panelBackgroundRes(style: Int): Int = when (style) {
        1 -> R.drawable.aurora_pm_style1_global_actions_lite_background
        2 -> R.drawable.aurora_pm_style2_global_actions_lite_background
        3 -> R.drawable.aurora_pm_style3_global_actions_lite_background
        4 -> R.drawable.aurora_pm_style4_global_actions_lite_background
        5 -> R.drawable.aurora_pm_style5_global_actions_lite_background
        else -> R.drawable.global_actions_lite_background
    }

    fun tileButtonRes(style: Int): Int = when (style) {
        1 -> R.drawable.aurora_pm_style1_global_actions_lite_button
        2 -> R.drawable.aurora_pm_style2_global_actions_lite_button
        3 -> R.drawable.aurora_pm_style3_global_actions_lite_button
        4 -> R.drawable.aurora_pm_style4_global_actions_lite_button
        5 -> R.drawable.aurora_pm_style5_global_actions_lite_button
        else -> R.drawable.global_actions_lite_button
    }
}
