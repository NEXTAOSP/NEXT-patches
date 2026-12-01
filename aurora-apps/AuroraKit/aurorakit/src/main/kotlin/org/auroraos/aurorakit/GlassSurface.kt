package org.auroraos.aurorakit

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeMaterials
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * 毛玻璃的唯一入口（AuroraKit 之外禁止直接 import dev.chrisbanes.haze.*）。
 *
 * 用法（两步）：
 * 1. 背景（图片/渐变/内容列表所在的根 Box）：`Modifier.auroraGlassHost(state)`
 * 2. 需要毛玻璃的表面（底栏/顶栏/卡片）：`Modifier.auroraGlass(state)`
 *
 * Haze 版本升级导致 API 变化时只改本文件。
 */
data class AuroraGlassStyle(
    val blur: HazeStyle,
)

object AuroraGlassDefaults {
    /** 底栏/对话框级别的模糊 */
    fun thick(container: Color): AuroraGlassStyle =
        AuroraGlassStyle(HazeMaterials.thick(container))

    /** 卡片/小面板级别的模糊 */
    fun regular(container: Color): AuroraGlassStyle =
        AuroraGlassStyle(HazeMaterials.regular(container))

    /** 默认表面圆角：与悬浮底栏一致的胶囊系 */
    val SurfaceShape: Shape = RoundedCornerShape(28.dp)
}

@Composable
fun rememberAuroraGlassState(): HazeState = rememberHazeState()

/** 根内容标记为毛玻璃取景源。 */
fun Modifier.auroraGlassHost(state: HazeState): Modifier = hazeSource(state)

/** 表面应用毛玻璃。container 一般传 colorScheme.surface。 */
fun Modifier.auroraGlass(
    state: HazeState,
    container: Color,
    thick: Boolean = false,
): Modifier = hazeEffect(state = state) {
    this.style = if (thick) HazeMaterials.thick(container) else HazeMaterials.regular(container)
}
