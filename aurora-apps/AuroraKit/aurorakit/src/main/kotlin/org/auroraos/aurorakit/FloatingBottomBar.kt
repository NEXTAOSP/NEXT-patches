package org.auroraos.aurorakit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** 悬浮底栏的导航项。icon 用 material-icons-extended 的 ImageVector。 */
data class AuroraNavItem(
    val icon: ImageVector,
    val label: String,
)

/**
 * Aurora 统一悬浮底栏：胶囊形、离边 16dp、毛玻璃背景、选中项弹性放大。
 * 内容页自己负责滚到底时的列表 padding（约 88dp）。
 */
@Composable
fun AuroraFloatingBottomBar(
    items: List<AuroraNavItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    glassState: HazeState? = null,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 16.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = if (glassState != null) 0.72f else 1f),
        tonalElevation = 3.dp,
    ) {
        val surfaceModifier = if (glassState != null) {
            Modifier.auroraGlass(glassState, MaterialTheme.colorScheme.surface, thick = true)
        } else {
            Modifier
        }
        Row(modifier = surfaceModifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
            items.forEachIndexed { index, item ->
                AuroraNavItemSlot(
                    item = item,
                    selected = index == selected,
                    onClick = { onSelect(index) },
                )
            }
        }
    }
}

@Composable
private fun RowScope.AuroraNavItemSlot(
    item: AuroraNavItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tint by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "navTint",
    )
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.15f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "navScale",
    )
    Column(
        modifier = Modifier
            .weight(1f)
            .clickableNoRipple(onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .scale(scale),
                contentAlignment = Alignment.Center,
            ) {
                Icon(item.icon, contentDescription = item.label, tint = tint)
            }
        }
        Text(item.label, style = MaterialTheme.typography.labelMedium, color = tint)
    }
}
