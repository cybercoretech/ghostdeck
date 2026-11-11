package net.cybercoretech.ghostdeck.home

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import android.content.ComponentName
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.abs
import kotlin.math.roundToInt
import net.cybercoretech.ghostdeck.model.Cell
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.home.edit.DropGeometry
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.AppWidgetItem
import net.cybercoretech.ghostdeck.model.GridSize
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.Page
import net.cybercoretech.ghostdeck.model.SUB
import net.cybercoretech.ghostdeck.model.StackItem
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.TileKind
import net.cybercoretech.ghostdeck.model.WidgetVisibility
import net.cybercoretech.ghostdeck.model.isWidget
import net.cybercoretech.ghostdeck.ui.theme.HAUNT_MS
import net.cybercoretech.ghostdeck.ui.theme.HauntEdge
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens
import net.cybercoretech.ghostdeck.ui.theme.haunt
import net.cybercoretech.ghostdeck.widgets.Relevance
import net.cybercoretech.ghostdeck.widgets.WidgetContext
import net.cybercoretech.ghostdeck.widgets.WidgetSlot
import net.cybercoretech.ghostdeck.widgets.WidgetRegistry
import net.cybercoretech.ghostdeck.widgets.StackRenderer

private val MAX_ICON = 56.dp
private const val ICON_FRACTION = 0.6f

/**
 * Places items in sub-units: one sub-unit is half a cell, so half-offset items sit between columns. Widgets are
 * drawn at their span; [pageVisible] is false while the page is off screen, so they get no updates (spec 9.0.2).
 */
@Composable
fun PageGrid(page: Page, grid: GridSize, env: TileEnv, modifier: Modifier = Modifier, pageIndex: Int = 0, pageVisible: Boolean = true) {
    val geometry = env.geometry
    if (geometry != null) DisposableEffect(pageIndex) { onDispose { geometry.grids.remove(pageIndex) } }
    BoxWithConstraints(
        modifier.fillMaxSize().testTag("page-grid")
            .then(if (env.gridBounds) Modifier.drawBehind { drawCellOutlines(grid) } else Modifier).then(
            if (geometry == null) Modifier else Modifier.onGloballyPositioned { geometry.grids[pageIndex] = it.boundsInRoot() },
        ),
    ) {
        val subW = maxWidth / (grid.cols * SUB)
        val subH = maxHeight / (grid.rows * SUB)
        page.placed.forEachIndexed { index, placed ->
            // Keyed by item id: reordering moves a tile's state with the item, not with the slot.
            key(placed.item.id) {
                val c = placed.cell
                val w = subW * c.spanX
                val h = subH * c.spanY
                val at = Modifier.offset(subW * c.x, subH * c.y).size(w, h)
                if (placed.item.isWidget) {
                    WidgetCell(placed.item, c, env, DpSize(w, h), DpSize(subW, subH), grid, pageVisible, at)
                } else {
                    ItemTile(
                        item = placed.item, env = env, iconSize = minOf(w * ICON_FRACTION, h * ICON_FRACTION, MAX_ICON),
                        showLabel = true, index = index, modifier = at,
                    )
                }
            }
        }
    }
}

private val WIDGET_INSET = 4.dp
private val REASON_HEIGHT = 16.dp
private const val DIMMED_ALPHA = 0.4f
private const val VOID_EDIT_ALPHA = 0.5f
private const val DRAGGING_WIDGET_ALPHA = 0.25f

/** A widget the user set to Void, or a stack holding one: drawn only while relevant (spec 2b.1). */
internal fun Item.voidCapable(): Boolean = when (this) {
    is TileItem -> visibility == WidgetVisibility.VOID
    is AppWidgetItem -> visibility == WidgetVisibility.VOID
    is StackItem -> members.any { it.voidCapable() }
    else -> false
}

/** What a widget is called in menus and by TalkBack. */
fun widgetTitle(item: Item, apps: Map<AppKey, AppEntry> = emptyMap()): String = when (item) {
    is TileItem -> when (item.kind) {
        TileKind.CLOCK -> "Clock"
        TileKind.NEXT_ALARM -> "Next alarm"
        TileKind.BATTERY -> "Battery"
        TileKind.QUICK_NOTE -> "Quick note"
        TileKind.NEXT_EVENT -> "Next event"
        TileKind.SYSTEM -> "System"
    }
    is AppWidgetItem -> {
        val pkg = ComponentName.unflattenFromString(item.provider)?.packageName
        apps.values.firstOrNull { it.key.packageName == pkg && it.key.userSerial == item.userSerial }?.label?.let { "$it widget" } ?: "Widget"
    }
    is StackItem -> "Widget stack"
    else -> "Widget"
}

/**
 * One widget on the grid, in its whole cell. A Void widget that isn't relevant draws nothing but keeps its cell
 * (like a locked Private Space item), so nothing jumps when it haunts in; when it surfaces a one-line reason sits
 * under it, in a line that is always reserved. In edit mode every widget shows, so it can be moved.
 */
@Composable
private fun WidgetCell(
    item: Item,
    cell: Cell,
    env: TileEnv,
    size: DpSize,
    sub: DpSize,
    grid: GridSize,
    pageVisible: Boolean,
    modifier: Modifier,
) {
    env.onTileComposed?.let { hook -> SideEffect { hook(item.id) } }
    val state = env.stateOf(item)
    if (state == TileState.Hidden) {
        Box(modifier)
        return
    }
    // A stack never shows a hidden member (a locked Private Space widget): it is drawn without them.
    val drawn = remember(item, env.unavailableUsers, env.profiles) { env.visibleStack(item) }
    val slotRegistry = remember(drawn, item, env.widgets, env.onStackShown) { env.registryFor(item, drawn) }
    val void = item.voidCapable()
    val relevance by remember(item, env.widgets) { env.widgets.relevance.relevance(item) }
        .collectAsStateWithLifecycle(Relevance(relevant = !void, reason = null))
    val surfaced = relevance.relevant || !void
    val shown = surfaced || env.editing
    // Stays composed through the Haunt fade-out, then the content is dropped; the cell stays reserved either way.
    var composed by remember { mutableStateOf(shown) }
    var lastReason by remember { mutableStateOf(relevance.reason) }
    if (surfaced && relevance.reason != null) lastReason = relevance.reason
    LaunchedEffect(shown, env.reduceMotion) {
        if (shown) composed = true
        else {
            if (!env.reduceMotion) delay(HAUNT_MS.toLong())
            composed = false
        }
    }
    val geometry = env.geometry
    if (geometry != null) {
        DisposableEffect(item.id) { onDispose { geometry.items.remove(item.id) } }
        // A Void widget that isn't showing is empty space to long-press and drop: it leaves the hit map.
        LaunchedEffect(shown) { if (!shown) geometry.items.remove(item.id) }
    }
    val content = DpSize(
        size.width - WIDGET_INSET * 2,
        size.height - WIDGET_INSET * 2 - if (void) REASON_HEIGHT else 0.dp,
    )
    val ctx = WidgetContext(content, pageVisible = pageVisible && shown, reduceMotion = env.reduceMotion, editing = env.editing)
    val alpha = when {
        env.draggingId == item.id -> DRAGGING_WIDGET_ALPHA
        state == TileState.Dimmed -> DIMMED_ALPHA
        env.editing && !surfaced -> VOID_EDIT_ALPHA
        else -> 1f
    }
    Box(
        modifier.testTag("widget-${item.id}")
            .then(
                if (geometry == null || !shown) Modifier
                else Modifier.onGloballyPositioned { geometry.items[item.id] = DropGeometry.Entry(it.boundsInRoot(), env.layer) },
            ),
    ) {
        Column(Modifier.fillMaxSize().padding(WIDGET_INSET).alpha(alpha)) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (composed || shown) {
                    val haunt = if (void) Modifier.haunt(shown, HauntEdge.BOTTOM, env.reduceMotion) else Modifier
                    WidgetSlot(drawn, ctx, slotRegistry, Modifier.fillMaxSize().then(haunt))
                }
            }
            if (void) {
                val tokens = LocalTokens.current
                Text(
                    if (surfaced && (composed || shown)) lastReason.orEmpty() else "",
                    Modifier.fillMaxWidth().height(REASON_HEIGHT).padding(horizontal = 4.dp),
                    style = homeLabelStyle(tokens.text, LocalDensity.current.density),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val onResize = env.onResize
        if (env.editing && onResize != null && shown) {
            ResizeHandle(item, cell, sub, grid, onResize, Modifier.align(Alignment.BottomEnd))
        }
    }
}

/**
 * [item] as it may be drawn: a stack loses its hidden members, and if the member it shows is hidden it shows the
 * next visible one. A stack with every member hidden is already Hidden as a whole (its cell stays reserved).
 */
private fun TileEnv.visibleStack(item: Item): Item {
    if (item !is StackItem) return item
    val visible = item.members.filter { stateOf(it) != TileState.Hidden }
    if (visible.size == item.members.size || visible.isEmpty()) return item
    val n = item.members.size
    val start = item.shownIndex.coerceIn(0, n - 1)
    val shown = (0 until n).map { item.members[(start + it) % n] }.first { stateOf(it) != TileState.Hidden }
    return item.copy(members = visible, shownIndex = visible.indexOf(shown))
}

/**
 * The registry a cell draws with. A filtered stack gets its own StackRenderer whose swipes are reported by member
 * id, so the stored index points into the full member list, not the filtered one.
 */
private fun TileEnv.registryFor(item: Item, drawn: Item): WidgetRegistry {
    if (drawn === item || drawn !is StackItem) return widgets
    val report = onStackShown
    return WidgetRegistry().also { r ->
        r.relevance = widgets.relevance
        r.register(StackItem::class, StackRenderer(widgets) { id, i -> drawn.members.getOrNull(i)?.let { report?.invoke(id, it.id) } })
    }
}

/** Tile sizes in whole cells (spec 9.1); AppWidgets and stacks take any whole-cell size. */
private val TILE_SIZES = listOf(1 to 1, 2 to 1, 2 to 2, 4 to 1, 4 to 2)

/** The whole-cell span a resize to [cols]×[rows] ends at for [item]: the nearest allowed tile size for tiles. */
internal fun resizeTarget(item: Item, cols: Int, rows: Int, grid: GridSize): Pair<Int, Int> {
    val c = cols.coerceIn(1, grid.cols)
    val r = rows.coerceIn(1, grid.rows)
    if (item !is TileItem) return c to r
    return TILE_SIZES.filter { (tc, tr) -> tc <= grid.cols && tr <= grid.rows }
        .minBy { (tc, tr) -> abs(tc - c) + abs(tr - r) }
}

/**
 * The bottom-end corner handle of a widget in edit mode (spec 9.0: same handles for every source). Dragging it
 * snaps to whole cells on release and reports the new span; the layout checks bounds and overlaps.
 */
@Composable
private fun ResizeHandle(
    item: Item,
    cell: Cell,
    sub: DpSize,
    grid: GridSize,
    onResize: (String, Int, Int) -> Unit,
    modifier: Modifier,
) {
    val tokens = LocalTokens.current
    val density = LocalDensity.current
    val cellPx = with(density) { Offset((sub.width * SUB).toPx(), (sub.height * SUB).toPx()) }
    val latestCell by rememberUpdatedState(cell)
    val latestResize by rememberUpdatedState(onResize)
    Box(
        modifier.size(RESIZE_TOUCH).testTag("resize-${item.id}")
            .semantics { contentDescription = "Resize ${widgetTitle(item)}" }
            .pointerInput(item.id, cellPx, grid) {
                var total = Offset.Zero
                detectDragGestures(
                    onDragStart = { total = Offset.Zero },
                    onDragEnd = {
                        val c = latestCell
                        val cols = ((c.spanX * cellPx.x / SUB + total.x) / cellPx.x).roundToInt()
                        val rows = ((c.spanY * cellPx.y / SUB + total.y) / cellPx.y).roundToInt()
                        val (tc, tr) = resizeTarget(item, cols, rows, grid)
                        if (tc * SUB != c.spanX || tr * SUB != c.spanY) latestResize(item.id, tc * SUB, tr * SUB)
                    },
                ) { change, drag ->
                    change.consume()
                    total += drag
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(RESIZE_DOT).background(tokens.accent, CircleShape)
                .border(1.dp, HomeShadowColor, CircleShape),
        )
    }
}

private val RESIZE_TOUCH = 48.dp
private val RESIZE_DOT = 14.dp

/** Labs debug aid: a hairline rectangle around each whole cell. */
private fun DrawScope.drawCellOutlines(grid: GridSize) {
    val w = size.width / grid.cols
    val h = size.height / grid.rows
    for (c in 0 until grid.cols) for (r in 0 until grid.rows) {
        drawRect(Color(0xFFFF4DA6), Offset(c * w, r * h), Size(w, h), style = Stroke(1f))
    }
}
