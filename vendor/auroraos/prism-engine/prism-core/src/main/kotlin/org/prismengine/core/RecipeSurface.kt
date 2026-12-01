// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch

@Composable
fun resolvePrismColorScheme(
    appearance: PrismAppearance,
    dark: Boolean = isSystemInDarkTheme(),
): ColorScheme {
    val context = LocalContext.current
    val scheme = if (appearance.palette == PaletteMode.Dynamic) {
        remember(context, dark) { if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context) }
    } else rememberPrismSeedColorScheme(
        seedColor = Color(appearance.seed), isDark = dark, isAmoled = dark && (appearance.palette == PaletteMode.Oled || appearance.palette == PaletteMode.Exact),
    )
    val roles = if (dark) appearance.darkRoles else appearance.roles
    val exactAccent = if (appearance.palette == PaletteMode.Exact) Color(appearance.seed) else null
    val exactOnAccent = exactAccent?.let { c ->
        val lum = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
        if (lum > 0.58f) Color.Black else Color.White
    }
    return remember(scheme, roles, exactAccent, exactOnAccent) {
        scheme.copy(
            primary = roles.primary?.let(::Color) ?: exactAccent ?: scheme.primary,
            onPrimary = roles.onPrimary?.let(::Color) ?: exactOnAccent ?: scheme.onPrimary,
            background = roles.background?.let(::Color) ?: scheme.background,
            onBackground = roles.onBackground?.let(::Color) ?: scheme.onBackground,
            surface = roles.surface?.let(::Color) ?: scheme.surface,
            onSurface = roles.onSurface?.let(::Color) ?: scheme.onSurface,
            surfaceVariant = roles.surfaceVariant?.let(::Color) ?: scheme.surfaceVariant,
            onSurfaceVariant = roles.onSurfaceVariant?.let(::Color) ?: scheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PrismRecipeSurface(
    shell: PrismShell,
    recipe: LayoutRecipe,
    appearance: PrismAppearance,
    modifier: Modifier = Modifier,
    effects: RecipeEffects = ExpressiveEffects,
    resourceLoader: (String) -> ByteArray? = { null },
) {
    val colors = resolvePrismColorScheme(appearance)
    val bodyFont = remember(appearance.font, resourceLoader) {
        resolvePrismFontFamily(appearance.font, resourceLoader)
    }
    val displayFont = remember(appearance.displayFont, resourceLoader) {
        resolvePrismFontFamily(appearance.displayFont, resourceLoader)
    }
    val baseTypography = MaterialTheme.typography
    val typography = remember(baseTypography, bodyFont, displayFont) {
        applyPrismFonts(baseTypography, bodyFont, displayFont)
    }
    MaterialExpressiveTheme(colorScheme = colors, typography = typography) {
        val holder = rememberSaveableStateHolder()
        Surface(modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
            if (shell.sections.isNotEmpty()) {
                val selected = shell.sections.indexOfFirst { it.id == shell.selectedSection }.coerceAtLeast(0)
                when (recipe.shell) {
                    ShellTopology.BottomBar, ShellTopology.FloatingCapsule ->
                        StandardShell(shell, selected, recipe, appearance) { section, padding ->
                            holder.SaveableStateProvider(section.id) {
                                RenderSection(section, recipe, appearance, effects, Modifier.fillMaxSize(), padding = padding)
                            }
                        }
                    ShellTopology.PanoramaPivot -> PanoramaShell(shell, selected, appearance) { page, modifier, offset ->
                        val section = shell.sections[page]
                        RenderSection(section, recipe, appearance, effects, modifier, offset)
                    }
                }
            }
            SemanticOverlay(shell.overlay, recipe, appearance)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StandardShell(
    shell: PrismShell, selected: Int, recipe: LayoutRecipe, appearance: PrismAppearance,
    content: @Composable (PrismSection, PaddingValues) -> Unit,
) {
    val section = shell.sections[selected]
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        snapAnimationSpec = spring(dampingRatio = .75f, stiffness = 650f),
    )
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            LargeTopAppBar(
                title = { Text(appearance.text.apply(section.title, TextScope.Section), Modifier.semantics { heading() }) },
                actions = {
                    if (shell.commands.isNotEmpty()) CommandMenu(shell.commands, appearance)
                },
                scrollBehavior = scroll,
            )
        },
        bottomBar = {
            val capsule = recipe.shell == ShellTopology.FloatingCapsule
            Box(if (capsule) Modifier.navigationBarsPadding().padding(12.dp) else Modifier) {
                NavigationBar(
                    modifier = if (capsule) Modifier.clip(RoundedCornerShape(50)) else Modifier,
                    windowInsets = if (capsule) WindowInsets(0) else NavigationBarDefaults.windowInsets,
                ) {
                    shell.sections.forEachIndexed { index, item ->
                        NavigationBarItem(
                            selected = index == selected, onClick = { shell.onSelectSection(item.id) },
                            icon = { Text(item.icon, fontSize = 21.sp) },
                            label = { Text(appearance.text.apply(item.title, TextScope.Section), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
        },
    ) { padding -> content(section, padding) }
}

@Composable
private fun PanoramaShell(
    shell: PrismShell, selected: Int, appearance: PrismAppearance,
    content: @Composable (Int, Modifier, PageProgress) -> Unit,
) {
    val sections = shell.sections
    val count = sections.size
    val middle = (Int.MAX_VALUE / 2 / count) * count
    val pager = rememberPagerState(initialPage = if (count == 1) 0 else middle + selected) { if (count > 1) Int.MAX_VALUE else 1 }
    val scope = rememberCoroutineScope()
    val currentShell by rememberUpdatedState(shell)
    LaunchedEffect(pager, count) {
        snapshotFlow { pager.settledPage }.collect { page ->
            val section = currentShell.sections[page % count]
            if (currentShell.selectedSection != section.id) currentShell.onSelectSection(section.id)
        }
    }
    LaunchedEffect(selected, count) {
        val page = pager.settledPage
        val relative = selected - page % count
        val offset = when {
            relative > count / 2 -> relative - count
            relative < -count / 2 -> relative + count
            else -> relative
        }
        if (offset != 0) pager.animateScrollToPage(page + offset)
    }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
    ) {
        val rawHeader = when {
            appearance.label.isBlank() -> shell.title
            "{title}" in appearance.label -> appearance.label.replace("{title}", shell.title)
            else -> appearance.label
        }
        val headerLabel = appearance.text.apply(rawHeader, TextScope.AppTitle)
        Text(
            headerLabel.uppercase(),
            Modifier.padding(start = appearance.outerPadding.dp, top = 12.dp),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.4.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val active = pager.currentPage % count
        Box(Modifier.fillMaxWidth().selectableGroup()) {
            Row(
                Modifier.fillMaxWidth().align(Alignment.CenterStart)
                    .padding(start = appearance.outerPadding.dp, end = appearance.outerPadding.dp, top = 2.dp, bottom = 10.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                val displayed = if (count == 1) 1 else 2
                repeat(displayed) { index ->
                    val section = sections[(active + index) % count]
                    Text(
                        appearance.text.apply(section.title, TextScope.Section),
                        modifier = Modifier.heightIn(min = 48.dp).graphicsLayer {
                            translationX = -(pager.currentPageOffsetFraction * 44.dp.toPx())
                        }.then(if (index == 0) Modifier else Modifier.widthIn(max = 150.dp))
                            .selectable(index == 0, role = Role.Tab, onClick = {
                                if (index != 0) scope.launch { pager.animateScrollToPage(pager.currentPage + index) }
                            }).semantics { heading() },
                        fontSize = appearance.pivotTitleSize.sp,
                        lineHeight = (appearance.pivotTitleSize * 1.08f).sp,
                        fontWeight = FontWeight(appearance.headingWeight),
                        fontFamily = MaterialTheme.typography.displayLarge.fontFamily,
                        color = if (index == 0) MaterialTheme.colorScheme.onBackground
                            else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.34f),
                        maxLines = 1, overflow = TextOverflow.Clip,
                    )
                }
            }
        }
        HorizontalPager(
            state = pager, modifier = Modifier.weight(1f), userScrollEnabled = count > 1,
            key = { page -> page },
        ) { page ->
            val progress = remember(pager, page) {
                object : PageProgress {
                    override fun offset() = (pager.currentPage - page) + pager.currentPageOffsetFraction
                    override fun departing() = page == pager.settledPage
                }
            }
            content(page % count, Modifier.fillMaxSize(), progress)
        }
        if (shell.commands.isNotEmpty()) {
            PivotCommandBar(shell.commands, appearance)
        }
    }
}

@Composable
private fun PivotCommandBar(commands: List<PrismNode.Action>, appearance: PrismAppearance) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val quickActions = commands.filter { !it.label.icon.isNullOrBlank() }.take(3)
    val overflowActions = commands.filter { it !in quickActions }
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .animateContentSize(animationSpec = tween(240, easing = CubicBezierEasing(0.1f, 0.9f, 0.2f, 1f))),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.onSurface.copy(alpha = 0.16f)))
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = appearance.outerPadding.dp, vertical = 8.dp),
        ) {
            Row(
                Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.Top,
            ) {
                quickActions.forEach { command ->
                    val alpha = if (command.enabled) 1f else 0.36f
                    Column(
                        modifier = Modifier
                            .widthIn(min = 56.dp, max = 88.dp)
                            .clickable(enabled = command.enabled, role = Role.Button) {
                                expanded = false
                                command.invoke()
                            }
                            .semantics(mergeDescendants = true) {
                                contentDescription = command.title
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            Modifier
                                .size(38.dp)
                                .border(BorderStroke(1.5.dp, colors.onSurface.copy(alpha = 0.9f * alpha)), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                command.label.icon.orEmpty(),
                                fontSize = 18.sp,
                                color = colors.onSurface.copy(alpha = alpha),
                                maxLines = 1,
                            )
                        }
                        if (expanded) {
                            Text(
                                appearance.text.apply(command.title, TextScope.Button),
                                fontSize = 11.sp,
                                color = colors.onSurface.copy(alpha = 0.85f * alpha),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .heightIn(min = 38.dp)
                    .widthIn(min = 48.dp)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics {
                        contentDescription = "更多命令"
                        stateDescription = if (expanded) "已展开" else "已收起"
                    },
                contentAlignment = Alignment.CenterEnd,
            ) { Text("•••", fontSize = 20.sp, color = colors.onSurface) }
        }
        if (expanded && overflowActions.isNotEmpty()) {
            overflowActions.forEach { command ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(enabled = command.enabled, role = Role.Button) {
                            expanded = false
                            command.invoke()
                        }
                        .padding(horizontal = appearance.outerPadding.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        appearance.text.apply(command.title, TextScope.Button),
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface.copy(alpha = if (command.enabled) 1f else 0.4f),
                    )
                }
            }
        }
    }
}

@Composable
private fun CommandMenu(commands: List<PrismNode.Action>, appearance: PrismAppearance) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val shape = RoundedCornerShape(appearance.corner.dp)
    Box {
        TextButton(onClick = { expanded = !expanded }, shape = shape,
            modifier = Modifier.semantics { contentDescription = "更多命令" }) { Text("•••", fontSize = 21.sp) }
        DropdownMenu(
            expanded, onDismissRequest = { expanded = false }, shape = shape,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            commands.forEach { command ->
                DropdownMenuItem(
                    text = { Text(appearance.text.apply(command.title, TextScope.Button)) },
                    onClick = { expanded = false; command.invoke() },
                    enabled = command.enabled,
                )
            }
        }
    }
}

@Composable
internal fun RenderSection(
    section: PrismSection, recipe: LayoutRecipe, appearance: PrismAppearance, effects: RecipeEffects,
    modifier: Modifier, progress: PageProgress? = null, padding: PaddingValues = PaddingValues(),
) {
    val density = androidx.compose.ui.platform.LocalLayoutDirection.current
    val outer = appearance.outerPadding.dp
    val shape = remember(appearance.corner) { RoundedCornerShape(appearance.corner.dp) }
    LazyColumn(
        modifier.semantics { isTraversalGroup = true },
        contentPadding = PaddingValues(
            start = outer + padding.calculateStartPadding(density), end = outer + padding.calculateEndPadding(density),
            top = 8.dp + padding.calculateTopPadding(), bottom = 16.dp + padding.calculateBottomPadding(),
        ),
    ) {
        section.collections.forEach { collection ->
            if (collection.title != null && appearance.showSectionHeading) {
                item(key = "${collection.id}/heading", contentType = "section-heading") {
                    Text(
                        appearance.text.apply(collection.title, TextScope.Heading),
                        Modifier.padding(top = 14.dp, bottom = 9.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            when (recipe.collectionFor(collection.role)) {
                CollectionTopology.TileGrid -> tileItems(collection, recipe, appearance, shape, effects, progress)
                CollectionTopology.GroupedCards, CollectionTopology.VerticalList -> {
                    val grouped = recipe.collectionFor(collection.role) == CollectionTopology.GroupedCards
                    items(
                        collection.nodes.size, key = { "${collection.id}/node/${collection.nodes[it].id}" },
                        contentType = { collection.nodes[it].kind },
                    ) { index ->
                        val node = collection.nodes[index]
                        val container = if (!grouped) shape else {
                            val top = if (index == 0) appearance.corner.dp else 4.dp
                            val bottom = if (index == collection.nodes.lastIndex) appearance.corner.dp else 4.dp
                            RoundedCornerShape(top, top, bottom, bottom)
                        }
                        val base = Modifier.fillMaxWidth().padding(bottom = if (grouped) 2.dp else appearance.gap.dp)
                        SemanticNode(
                            node, recipe.slots.getValue(node.kind), appearance,
                            if (grouped) base.clip(container).background(MaterialTheme.colorScheme.surfaceContainerHigh) else base,
                            NodePosition(index, collection.nodes.size, index, 0), progress, effects, shape = container,
                            controlStyle = recipe.controls,
                        )
                    }
                }
            }
        }
    }
}

private fun LazyListScope.tileItems(
    collection: PrismCollection, recipe: LayoutRecipe, appearance: PrismAppearance,
    shape: RoundedCornerShape, effects: RecipeEffects, progress: PageProgress?,
) {
    val tiles = placeTiles(collection.nodes.map(recipe::spanOf), recipe.trackCount)
    var start = 0
    while (start < tiles.size) {
        val first = start
        val row = tiles[first].row
        var endRow = row + tiles[first].height
        do {
            val tile = tiles[start++]
            endRow = maxOf(endRow, tile.row + tile.height)
        } while (start < tiles.size && tiles[start].row < endRow)
        val last = start
        val cells = endRow - row
        item(key = "${collection.id}/band/${collection.nodes[first].id}", contentType = "tile-band") {
            val gap = appearance.gap.dp
            val height = appearance.tileTrackHeight.dp
            Layout(
                modifier = Modifier.fillMaxWidth().height((height + gap) * cells).semantics { isTraversalGroup = true },
                content = {
                    for (index in first until last) {
                        val node = collection.nodes[index]
                        val tile = tiles[index]
                        key(node.id) {
                            SemanticNode(
                                node, recipe.slots.getValue(node.kind), appearance, Modifier.fillMaxSize(),
                                NodePosition(index, tiles.size, tile.row, tile.column), progress, effects, tile = true, shape = shape,
                                controlStyle = recipe.controls,
                            )
                        }
                    }
                },
            ) { children, constraints ->
                val gapPx = gap.roundToPx()
                val heightPx = height.roundToPx()
                val available = (constraints.maxWidth - (recipe.trackCount - 1) * gapPx).coerceAtLeast(recipe.trackCount)
                fun boundary(track: Int) = available * track / recipe.trackCount + gapPx * track
                val measured = children.mapIndexed { index, child ->
                    val tile = tiles[first + index]
                    val width = boundary(tile.column + tile.width) - boundary(tile.column) - gapPx
                    child.measure(Constraints.fixed(width, (heightPx + gapPx) * tile.height - gapPx))
                }
                layout(constraints.maxWidth, constraints.maxHeight) {
                    measured.forEachIndexed { index, child ->
                        val tile = tiles[first + index]
                        child.placeRelative(boundary(tile.column), (heightPx + gapPx) * (tile.row - row))
                    }
                }
            }
        }
    }
}
