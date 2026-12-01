package org.auroraos.aurorakit

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/**
 * AuroraKit 主题入口。所有 Aurora 基础应用统一从这里拿配色：
 * - Android 12+（含 17）走系统动态取色（Monet），保证 10 个应用随壁纸统一变色；
 * - 低版本回退到 Aurora 固定种子色。
 *
 * Views 系基座（Fossify/Etar/Breezy 等）不走本文件，改色走各应用的
 * Material3 主题文件 + RRO overlay，保持色调一致即可。
 */
object AuroraColors {
    val Seed = Color(0xFF6C8CE8)
}

@Composable
fun AuroraTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val scheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> darkColorScheme(primary = AuroraColors.Seed)
        else -> lightColorScheme(primary = AuroraColors.Seed)
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
