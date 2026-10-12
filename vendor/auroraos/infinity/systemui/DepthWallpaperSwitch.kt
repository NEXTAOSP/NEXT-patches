/*
 * AuroraOS: use InfinityX Settings depth_wallpaper_enabled instead of Avium persist prop.
 */
package org.avium.systemui.depthwallpaper

import android.content.Context
import android.provider.Settings

object DepthWallpaperSwitch {
    fun isEnabled(context: Context): Boolean {
        return Settings.System.getInt(
            context.contentResolver,
            "depth_wallpaper_enabled",
            0,
        ) == 1
    }
}
