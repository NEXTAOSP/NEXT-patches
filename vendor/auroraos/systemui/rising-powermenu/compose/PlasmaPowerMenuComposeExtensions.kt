/*
 * AuroraOS: QS tile picker + layout helpers for Rising Compose power menu.
 */
package com.android.systemui.globalactions.compose

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.drawable.toBitmap
import com.android.compose.ui.graphics.painter.rememberDrawablePainter
import com.android.systemui.globalactions.PlasmaPowerMenuQsBridge
import com.android.systemui.globalactions.QsTilePowerAction
import org.json.JSONArray
import org.json.JSONObject

internal fun loadPowerMenuLayout(
    prefs: SharedPreferences,
    allTiles: List<TileConfig>,
    isLandscape: Boolean,
    qsBridge: PlasmaPowerMenuQsBridge?,
): LayoutState {
    val key = if (isLandscape) "active_tiles_land" else "active_tiles"
    val activeJson = prefs.getString(key, null) ?: return getDefaultPowerMenuLayout(allTiles)

    return try {
        val activeArray = JSONArray(activeJson)
        val activeTiles = mutableListOf<TileConfig>()
        val activeIds = mutableSetOf<String>()

        for (i in 0 until activeArray.length()) {
            val obj = activeArray.getJSONObject(i)
            val id = obj.getString("id")
            val spanCols = obj.optInt("spanCols", 1)
            val spanRows = obj.optInt("spanRows", 1)
            val position = obj.getInt("position")

            val resolved = allTiles.find { it.id == id }
                ?: resolveQsTile(id, spanCols, spanRows, position, qsBridge)

            if (resolved != null) {
                // Always apply saved span/order. allTiles carries default sizes
                // (ShutDown/Restart=2, others=1); omitting copy() made list-style
                // (span=4) reopen as the default grid.
                activeTiles.add(
                    resolved.copy(spanCols = spanCols, spanRows = spanRows, position = position)
                )
                activeIds.add(id)
            }
        }

        val inactiveTiles = allTiles.filter { !activeIds.contains(it.id) }
        LayoutState(activeTiles.sortedBy { it.position }, inactiveTiles)
    } catch (_: Exception) {
        getDefaultPowerMenuLayout(allTiles)
    }
}

private fun resolveQsTile(
    id: String,
    spanCols: Int,
    spanRows: Int,
    position: Int,
    qsBridge: PlasmaPowerMenuQsBridge?,
): TileConfig? {
    if (!id.startsWith(QsTilePowerAction.ID_PREFIX) || qsBridge == null) {
        return null
    }
    val spec = id.removePrefix(QsTilePowerAction.ID_PREFIX)
    val action = qsBridge.createAction(spec)
    if (!action.isEnabled) {
        return null
    }
    return TileConfig.fromAction(action, spanCols, spanRows, position).copy(id = id)
}

internal fun getDefaultPowerMenuLayout(allTiles: List<TileConfig>): LayoutState {
    val active = allTiles.take(8).mapIndexed { i, t -> t.copy(position = i) }
    val inactive = allTiles.drop(8)
    return LayoutState(active, inactive)
}

internal fun savePowerMenuLayout(
    prefs: SharedPreferences,
    layoutState: LayoutState,
    isLandscape: Boolean,
) {
    val activeArray = JSONArray()
    layoutState.activeTiles.forEachIndexed { index, tile ->
        val obj = JSONObject().apply {
            put("id", tile.id)
            put("spanCols", tile.spanCols)
            put("spanRows", tile.spanRows)
            put("position", index)
        }
        activeArray.put(obj)
    }
    val key = if (isLandscape) "active_tiles_land" else "active_tiles"
    prefs.edit().putString(key, activeArray.toString()).commit()
}

internal fun availableQsPickerSpecs(
    qsBridge: PlasmaPowerMenuQsBridge?,
    layoutState: LayoutState,
): List<String> {
    if (qsBridge == null) {
        return emptyList()
    }
    val used = (layoutState.activeTiles + layoutState.inactiveTiles)
        .map { it.id }
        .toSet()
    return qsBridge.availableTileSpecs.filter { spec ->
        val id = QsTilePowerAction.toTileId(spec)
        !used.contains(id) && qsBridge.isPickerSpecSupported(spec)
    }
}

@Composable
internal fun PowerMenuTileFill(
    modifier: Modifier = Modifier,
    corner: Dp = 24.dp,
    color: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(color),
    )
}

@Composable
internal fun PowerMenuDrawableBackground(
    resId: Int,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val drawable = remember(resId, context) {
        AppCompatResources.getDrawable(context, resId)
    }
    if (drawable != null) {
        Image(
            painter = rememberDrawablePainter(drawable),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = modifier,
        )
    }
}

@Composable
internal fun PowerMenuStyledPanel(
    style: Int,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(32.dp),
    shadowElevation: Dp = 8.dp,
    content: @Composable () -> Unit,
) {
    if (style == 0) {
        Surface(
            modifier = modifier,
            shape = shape,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = shadowElevation,
            content = content,
        )
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = Color.Transparent,
            shadowElevation = shadowElevation,
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                PowerMenuDrawableBackground(
                    resId = PlasmaPowerMenuStyles.panelBackgroundRes(style),
                    modifier = Modifier.matchParentSize(),
                )
                Box(modifier = Modifier.fillMaxWidth()) {
                    content()
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QsTilePickerScreen(
    qsBridge: PlasmaPowerMenuQsBridge,
    layoutState: LayoutState,
    onPick: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val style = remember { PlasmaPowerMenuStyles.readStyleIndex(context) }
    val specs = remember(layoutState) { availableQsPickerSpecs(qsBridge, layoutState) }

    PowerMenuStyledPanel(
        style = style,
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Column(modifier = Modifier.padding(24.dp)) {
            RowHeader(
                title = "Add QS Tiles",
                leading = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
            Spacer(modifier = Modifier.height(16.dp))
            if (specs.isEmpty()) {
                Text(
                    text = "No more quick settings tiles available",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    specs.forEach { spec ->
                        QsPickerChip(
                            label = qsBridge.getTileLabel(spec).toString(),
                            icon = qsBridge.getTileIcon(spec),
                            style = style,
                            onClick = { onPick(spec) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QsPickerChip(
    label: String,
    icon: android.graphics.drawable.Drawable?,
    style: Int,
    onClick: () -> Unit,
) {
    val styled = style != 0
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (styled) Color.Transparent else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.size(width = 104.dp, height = 96.dp),
    ) {
        if (styled) {
            PowerMenuTileFill(modifier = Modifier.fillMaxSize(), corner = 20.dp)
        }
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val bitmap = remember(icon) {
                icon?.toBitmap(72, 72)?.asImageBitmap()
            }
            if (bitmap != null) {
                Image(bitmap = bitmap, contentDescription = null, modifier = Modifier.size(28.dp))
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
            )
        }
    }
}

@Composable
internal fun RowHeader(
    title: String,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    androidx.compose.foundation.layout.Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            leading?.invoke()
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(2f),
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            trailing?.invoke()
        }
    }
}

@Composable
internal fun PowerMenuHeaderActions(
    isEditMode: Boolean,
    showQsPicker: Boolean,
    onOpenQsPicker: () -> Unit,
    onToggleEdit: () -> Unit,
) {
    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isEditMode && showQsPicker) {
            IconButton(
                onClick = onOpenQsPicker,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Add QS tile",
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        IconButton(
            onClick = onToggleEdit,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = if (isEditMode) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                contentColor = if (isEditMode) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            ),
        ) {
            Icon(
                imageVector = if (isEditMode) Icons.Rounded.Check else Icons.Filled.Edit,
                contentDescription = "Edit",
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
