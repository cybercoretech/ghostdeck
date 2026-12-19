package net.cybercoretech.ghostdeck.model

enum class LayoutError { OutOfBounds, Occupied, NestedFolder, DockFull, UnknownItem, InvalidTarget }

sealed interface LayoutResult {
    data class Ok(val layout: Layout) : LayoutResult
    data class Err(val error: LayoutError) : LayoutResult
}

sealed interface Target {
    data class Grid(val page: Int, val cell: Cell) : Target
    data class DockSlot(val index: Int) : Target
    data class IntoFolder(val folderId: String) : Target
}

// ---- geometry -------------------------------------------------------------

private fun Cell.overlaps(o: Cell): Boolean =
    x < o.x + o.spanX && o.x < x + spanX && y < o.y + o.spanY && o.y < y + spanY

private fun GridSize.contains(c: Cell): Boolean =
    c.spanX > 0 && c.spanY > 0 && c.x >= 0 && c.y >= 0 &&
        c.x + c.spanX <= cols * SUB && c.y + c.spanY <= rows * SUB

private fun <T> List<T>.replaceAt(i: Int, v: T): List<T> = mapIndexed { k, e -> if (k == i) v else e }

// ---- internal rewriting ---------------------------------------------------

/** A folder with one child collapses into it; with none it disappears. */
private fun collapse(folder: FolderItem, rest: List<Item>): Item? = when (rest.size) {
    0 -> null
    1 -> rest[0]
    else -> folder.copy(children = rest)
}

/** Drops every item matching [drop], at top level and inside folders. */
private fun rewrite(item: Item, drop: (Item) -> Boolean): Item? {
    if (drop(item)) return null
    if (item is StackItem) {
        val rest = item.members.filterNot(drop)
        return when {
            rest.size == item.members.size -> item
            rest.isEmpty() -> null
            rest.size == 1 -> rest[0]
            else -> item.copy(members = rest, shownIndex = item.shownIndex.coerceIn(0, rest.size - 1))
        }
    }
    if (item !is FolderItem) return item
    val rest = item.children.filterNot(drop)
    return if (rest.size == item.children.size) item else collapse(item, rest)
}

private fun Layout.dropWhere(drop: (Item) -> Boolean): Layout = copy(
    pages = pages.map { page ->
        page.copy(placed = page.placed.mapNotNull { p -> rewrite(p.item, drop)?.let { Placed(it, p.cell) } })
    },
    dock = Dock(dock.items.map { it?.let { i -> rewrite(i, drop) } }),
)

private fun Layout.mapItems(f: (Item) -> Item): Layout {
    fun one(item: Item): Item {
        val m = f(item)
        return if (m is FolderItem) m.copy(children = m.children.map(f)) else m
    }
    return copy(
        pages = pages.map { page -> page.copy(placed = page.placed.map { Placed(one(it.item), it.cell) }) },
        dock = Dock(dock.items.map { it?.let(::one) }),
    )
}

private fun Layout.withPage(page: Int, placed: List<Placed>): Layout =
    if (page == pages.size) copy(pages = pages + Page(placed))
    else copy(pages = pages.replaceAt(page, pages[page].copy(placed = placed)))

/** Where a folder holding [itemId] lives: its id, and its page (null when it is in the dock). */
private fun Layout.folderHolding(itemId: String): Pair<String, Int?>? {
    pages.forEachIndexed { pi, page ->
        page.placed.forEach { p ->
            val f = p.item
            if (f is FolderItem && f.children.any { it.id == itemId }) return f.id to pi
        }
    }
    dock.items.forEach { f ->
        if (f is FolderItem && f.children.any { it.id == itemId }) return f.id to null
    }
    return null
}

/**
 * Removes [childId] from [folderId] without collapsing it: a folder that still has children keeps them,
 * and only an empty folder disappears.
 */
private fun Layout.removeChildKeepingFolder(folderId: String, childId: String): Layout {
    fun rewrite(item: Item): Item? {
        if (item.id != folderId || item !is FolderItem) return item
        val rest = item.children.filterNot { it.id == childId }
        return if (rest.isEmpty()) null else item.copy(children = rest)
    }
    return copy(
        pages = pages.map { page -> page.copy(placed = page.placed.mapNotNull { p -> rewrite(p.item)?.let { Placed(it, p.cell) } }) },
        dock = Dock(dock.items.map { it?.let(::rewrite) }),
    )
}

// ---- queries --------------------------------------------------------------

fun Layout.findItem(itemId: String): Item? {
    fun search(item: Item?): Item? = when {
        item == null -> null
        item.id == itemId -> item
        item is FolderItem -> item.children.firstOrNull { it.id == itemId }
        item is StackItem -> item.members.firstOrNull { it.id == itemId }
        else -> null
    }
    pages.forEach { page -> page.placed.forEach { search(it.item)?.let { found -> return found } } }
    dock.items.forEach { search(it)?.let { found -> return found } }
    return null
}

fun Layout.allAppKeys(): Set<AppKey> {
    val keys = mutableSetOf<AppKey>()
    fun visit(item: Item?) {
        when (item) {
            is AppItem -> keys += item.app
            is FolderItem -> item.children.forEach(::visit)
            else -> Unit
        }
    }
    pages.forEach { p -> p.placed.forEach { visit(it.item) } }
    dock.items.forEach(::visit)
    return keys
}

fun Layout.allAppWidgetIds(): Set<Int> {
    val ids = mutableSetOf<Int>()
    fun visit(item: Item?) {
        when (item) {
            is AppWidgetItem -> ids += item.appWidgetId
            is StackItem -> item.members.forEach(::visit)
            else -> Unit
        }
    }
    pages.forEach { p -> p.placed.forEach { visit(it.item) } }
    return ids
}

/** First free [spanX]x[spanY] cell on [page], rows then columns; null if the page is full or absent. */
fun Layout.firstFreeCellOn(page: Int, spanX: Int = SUB, spanY: Int = SUB): Cell? {
    if (page !in pages.indices) return null
    val placed = pages[page].placed
    var y = 0
    while (y + spanY <= grid.rows * SUB) {
        var x = 0
        while (x + spanX <= grid.cols * SUB) {
            val c = Cell(x, y, spanX, spanY)
            if (placed.none { it.cell.overlaps(c) }) return c
            x += SUB
        }
        y += SUB
    }
    return null
}

fun Layout.firstFreeCell(spanX: Int = SUB, spanY: Int = SUB): Pair<Int, Cell> {
    for ((pi, page) in pages.withIndex()) {
        var y = 0
        while (y + spanY <= grid.rows * SUB) {
            var x = 0
            while (x + spanX <= grid.cols * SUB) {
                val c = Cell(x, y, spanX, spanY)
                if (page.placed.none { it.cell.overlaps(c) }) return pi to c
                x += SUB
            }
            y += SUB
        }
    }
    return pages.size to Cell(0, 0, spanX, spanY)
}

// ---- mutations ------------------------------------------------------------

fun Layout.place(item: Item, page: Int, cell: Cell): LayoutResult {
    if (findItem(item.id) != null) return LayoutResult.Err(LayoutError.InvalidTarget)
    if (page < 0 || page > pages.size) return LayoutResult.Err(LayoutError.OutOfBounds)
    if (!grid.contains(cell)) return LayoutResult.Err(LayoutError.OutOfBounds)
    val existing = if (page == pages.size) emptyList() else pages[page].placed
    if (existing.any { it.cell.overlaps(cell) }) return LayoutResult.Err(LayoutError.Occupied)
    return LayoutResult.Ok(withPage(page, existing + Placed(item, cell)))
}

fun Layout.remove(itemId: String): Layout = dropWhere { it.id == itemId }

fun Layout.removeApp(key: AppKey): Layout = dropWhere { it is AppItem && it.app == key }

private class Detached(val layout: Layout, val item: Item)

private fun Layout.detach(itemId: String): Detached? {
    val item = findItem(itemId) ?: return null
    return Detached(remove(itemId), item)
}

fun Layout.move(itemId: String, to: Target): LayoutResult {
    val detached = detach(itemId) ?: return LayoutResult.Err(LayoutError.UnknownItem)
    val item = detached.item
    val base = detached.layout
    return when (to) {
        is Target.Grid -> base.place(item, to.page, to.cell)
        is Target.DockSlot -> {
            if (item.isWidget) return LayoutResult.Err(LayoutError.InvalidTarget)
            val slots = base.dock.items
            when {
                to.index !in slots.indices -> LayoutResult.Err(LayoutError.OutOfBounds)
                slots[to.index] != null -> LayoutResult.Err(LayoutError.Occupied)
                else -> LayoutResult.Ok(base.copy(dock = Dock(slots.replaceAt(to.index, item))))
            }
        }
        is Target.IntoFolder -> {
            if (item is FolderItem || item is SmartFolderItem) return LayoutResult.Err(LayoutError.NestedFolder)
            if (item.isWidget) return LayoutResult.Err(LayoutError.InvalidTarget)
            val folder = findItem(to.folderId) ?: return LayoutResult.Err(LayoutError.UnknownItem)
            if (folder !is FolderItem) return LayoutResult.Err(LayoutError.InvalidTarget)
            if (folder.children.any { it.id == itemId }) return LayoutResult.Ok(this)
            val updated = base.mapItems {
                if (it.id == to.folderId && it is FolderItem) it.copy(children = it.children + item) else it
            }
            LayoutResult.Ok(updated)
        }
    }
}

fun Layout.createFolder(draggedId: String, ontoId: String, name: String = "Folder"): LayoutResult {
    val dragged = findItem(draggedId)
    val onto = findItem(ontoId)
    if (dragged == null || onto == null) return LayoutResult.Err(LayoutError.UnknownItem)
    if (draggedId == ontoId) return LayoutResult.Err(LayoutError.InvalidTarget)
    if (dragged is FolderItem || dragged is SmartFolderItem) return LayoutResult.Err(LayoutError.NestedFolder)
    if (onto is FolderItem || onto is SmartFolderItem) return LayoutResult.Err(LayoutError.InvalidTarget)
    if (dragged.isWidget || onto.isWidget) return LayoutResult.Err(LayoutError.InvalidTarget)
    // onto must be top-level (grid or dock), not a folder child
    val topLevel = pages.any { p -> p.placed.any { it.item.id == ontoId } } ||
        dock.items.any { it?.id == ontoId }
    if (!topLevel) return LayoutResult.Err(LayoutError.InvalidTarget)

    val folder = FolderItem(ItemIds.new(), name, listOf(onto, dragged))
    val base = remove(draggedId)
    val result = base.copy(
        pages = base.pages.map { page ->
            page.copy(placed = page.placed.map { if (it.item.id == ontoId) Placed(folder, it.cell) else it })
        },
        dock = Dock(base.dock.items.map { if (it?.id == ontoId) folder else it }),
    )
    return LayoutResult.Ok(result)
}

/** Renames folder [folderId] to [name], trimmed to 1..40 chars (blank becomes "Folder"). */
fun Layout.renameFolder(folderId: String, name: String): LayoutResult {
    val item = findItem(folderId) ?: return LayoutResult.Err(LayoutError.UnknownItem)
    if (item !is FolderItem) return LayoutResult.Err(LayoutError.InvalidTarget)
    val clean = name.trim().take(40).ifBlank { "Folder" }
    return LayoutResult.Ok(mapItems { if (it.id == folderId && it is FolderItem) it.copy(name = clean) else it })
}

/**
 * Takes [itemId] out of the folder that holds it and puts it on the folder's page, or on the first free
 * cell anywhere when that page is full (a dock folder has no page, so the search starts at page 0).
 * The folder keeps its remaining children and only disappears when it ends up empty.
 */
fun Layout.takeOutOfFolder(itemId: String): LayoutResult {
    val item = findItem(itemId) ?: return LayoutResult.Err(LayoutError.UnknownItem)
    val (folderId, folderPage) = folderHolding(itemId) ?: return LayoutResult.Err(LayoutError.UnknownItem)
    val base = removeChildKeepingFolder(folderId, itemId)
    val cell = folderPage?.let { base.firstFreeCellOn(it) }
    if (folderPage != null && cell != null) return base.place(item, folderPage, cell)
    val (page, free) = base.firstFreeCell()
    return base.place(item, page, free)
}

fun Layout.resize(newGrid: GridSize): Layout {
    fun fits(c: Cell) = newGrid.contains(c)
    val all = pages.flatMapIndexed { pi, page -> page.placed.map { pi to it } }
    val (kept, overflow) = all.partition { fits(it.second.cell) }
    val keptPages = pages.indices.map { pi -> pages[pi].copy(placed = kept.filter { it.first == pi }.map { it.second }) }
    var out = copy(grid = newGrid, pages = keptPages)
    val ordered = overflow.sortedWith(
        compareBy({ it.first }, { it.second.cell.y }, { it.second.cell.x }),
    )
    for ((_, p) in ordered) {
        val spanX = minOf(p.cell.spanX, newGrid.cols * SUB)
        val spanY = minOf(p.cell.spanY, newGrid.rows * SUB)
        val (page, cell) = out.firstFreeCell(spanX, spanY)
        val existing = if (page == out.pages.size) emptyList() else out.pages[page].placed
        out = out.withPage(page, existing + Placed(p.item, cell))
    }
    return out
}

/**
 * Changes the dock to [slots] slots (clamped to 0..6). Items keep their slot where it still exists; items in
 * slots beyond the new count go to the first free grid cells, in slot order.
 */
fun Layout.resizeDock(slots: Int): Layout {
    val n = slots.coerceIn(0, 6)
    val kept = dock.items.take(n)
    val overflow = dock.items.drop(n).filterNotNull()
    var out = copy(dock = Dock(kept + List(n - kept.size) { null }))
    for (item in overflow) {
        val (page, cell) = out.firstFreeCell()
        val existing = if (page == out.pages.size) emptyList() else out.pages[page].placed
        out = out.withPage(page, existing + Placed(item, cell))
    }
    return out
}

fun Layout.setSwipeUp(itemId: String, action: ItemAction?): LayoutResult {
    val item = findItem(itemId) ?: return LayoutResult.Err(LayoutError.UnknownItem)
    if (item !is AppItem && item !is ShortcutItem) return LayoutResult.Err(LayoutError.InvalidTarget)
    return LayoutResult.Ok(
        mapItems {
            when {
                it.id != itemId -> it
                it is AppItem -> it.copy(swipeUp = action)
                it is ShortcutItem -> it.copy(swipeUp = action)
                else -> it
            }
        },
    )
}

/**
 * Points items of [stale] at [replacement]. If [replacement] is already placed, the stale item is dropped
 * instead, so one app never appears twice. The hidden set is folded the same way.
 */
fun Layout.remapApp(stale: AppKey, replacement: AppKey): Layout {
    val renamed =
        if (replacement in allAppKeys()) removeApp(stale)
        else mapItems { if (it is AppItem && it.app == stale) it.copy(app = replacement) else it }
    return if (stale in renamed.hidden) renamed.copy(hidden = renamed.hidden - stale + replacement) else renamed
}

/** Appends an empty page the user asked for, marked so empty-page cleanup keeps it. */
fun Layout.addPage(): Layout = copy(pages = pages + Page(addedByUser = true))

/** Removes empty page [index], never the last page so the layout keeps at least one. */
fun Layout.removePage(index: Int): LayoutResult {
    if (index !in pages.indices || pages.size == 1) return LayoutResult.Err(LayoutError.OutOfBounds)
    if (pages[index].placed.isNotEmpty()) return LayoutResult.Err(LayoutError.InvalidTarget)
    return LayoutResult.Ok(copy(pages = pages.filterIndexed { i, _ -> i != index }))
}

/** Drops trailing empty pages, keeping the first page and any page the user added explicitly. */
fun Layout.dropEmptyTrailingPages(): Layout {
    var end = pages.size
    while (end > 1 && pages[end - 1].placed.isEmpty() && !pages[end - 1].addedByUser) end--
    return if (end == pages.size) this else copy(pages = pages.take(end))
}

// ---- widgets --------------------------------------------------------------

private fun Item.stackMembers(): List<Item> = if (this is StackItem) members else listOf(this)

private fun Layout.placedOnGrid(itemId: String): Triple<Int, Int, Placed>? {
    pages.forEachIndexed { pi, page ->
        page.placed.forEachIndexed { i, p -> if (p.item.id == itemId) return Triple(pi, i, p) }
    }
    return null
}

/**
 * Drops widget [draggedId] onto widget [ontoId] (both top-level on the grid). Two widgets become a stack at
 * onto's cell, sized to the larger span when that fits; a stack target gets the widget appended.
 */
fun Layout.createStack(draggedId: String, ontoId: String): LayoutResult {
    val dragged = placedOnGrid(draggedId)
    val onto = placedOnGrid(ontoId)
    if (dragged == null || onto == null) {
        return LayoutResult.Err(if (findItem(draggedId) == null || findItem(ontoId) == null) LayoutError.UnknownItem else LayoutError.InvalidTarget)
    }
    if (draggedId == ontoId) return LayoutResult.Err(LayoutError.InvalidTarget)
    val d = dragged.third
    val o = onto.third
    if (!d.item.isWidget || !o.item.isWidget) return LayoutResult.Err(LayoutError.InvalidTarget)

    val members = o.item.stackMembers() + d.item.stackMembers()
    val stack = if (o.item is StackItem) o.item.copy(members = members) else StackItem(ItemIds.new(), members)
    var cell = o.cell
    if (o.item !is StackItem) {
        val big = Cell(o.cell.x, o.cell.y, maxOf(o.cell.spanX, d.cell.spanX), maxOf(o.cell.spanY, d.cell.spanY))
        val others = pages[onto.first].placed.filter { it.item.id != draggedId && it.item.id != ontoId }
        if (grid.contains(big) && others.none { it.cell.overlaps(big) }) cell = big
    }
    val base = remove(draggedId)
    return LayoutResult.Ok(
        base.copy(
            pages = base.pages.map { page ->
                page.copy(placed = page.placed.map { if (it.item.id == ontoId) Placed(stack, cell) else it })
            },
        ),
    )
}

/** Pulls [memberId] out of [stackId] into the first free cell; a stack left with one member collapses to it. */
fun Layout.unstack(stackId: String, memberId: String): LayoutResult {
    val (pi, _, p) = placedOnGrid(stackId) ?: return LayoutResult.Err(LayoutError.UnknownItem)
    val stack = p.item as? StackItem ?: return LayoutResult.Err(LayoutError.InvalidTarget)
    val member = stack.members.firstOrNull { it.id == memberId } ?: return LayoutResult.Err(LayoutError.UnknownItem)
    if (stack.members.size <= 1) {
        // Degenerate stack (corrupt input): collapse to its member in place instead of throwing.
        return LayoutResult.Ok(
            copy(pages = pages.mapIndexed { i, page ->
                if (i != pi) page else page.copy(placed = page.placed.map { if (it.item.id == stackId) Placed(member, it.cell) else it })
            }),
        )
    }
    val rest = stack.members.filter { it.id != memberId }
    val replacement: Item = if (rest.size == 1) rest[0] else stack.copy(members = rest, shownIndex = stack.shownIndex.coerceIn(0, rest.size - 1))
    var out = copy(
        pages = pages.mapIndexed { i, page ->
            if (i != pi) page else page.copy(placed = page.placed.map { if (it.item.id == stackId) Placed(replacement, it.cell) else it })
        },
    )
    val (page, cell) = out.firstFreeCell(p.cell.spanX, p.cell.spanY)
    val existing = if (page == out.pages.size) emptyList() else out.pages[page].placed
    out = out.withPage(page, existing + Placed(member, cell))
    return LayoutResult.Ok(out)
}

/** Resizes a top-level widget on the grid; bounds and occupancy are checked in sub-units. */
fun Layout.setSpan(itemId: String, spanX: Int, spanY: Int): LayoutResult {
    val (pi, _, p) = placedOnGrid(itemId) ?: return LayoutResult.Err(LayoutError.UnknownItem)
    if (!p.item.isWidget) return LayoutResult.Err(LayoutError.InvalidTarget)
    val cell = p.cell.copy(spanX = spanX, spanY = spanY)
    if (!grid.contains(cell)) return LayoutResult.Err(LayoutError.OutOfBounds)
    if (pages[pi].placed.any { it.item.id != itemId && it.cell.overlaps(cell) }) return LayoutResult.Err(LayoutError.Occupied)
    return LayoutResult.Ok(
        copy(pages = pages.mapIndexed { i, page ->
            if (i != pi) page else page.copy(placed = page.placed.map { if (it.item.id == itemId) Placed(it.item, cell) else it })
        }),
    )
}

fun Layout.setWidgetVisibility(itemId: String, v: WidgetVisibility): LayoutResult {
    val item = findItem(itemId) ?: return LayoutResult.Err(LayoutError.UnknownItem)
    if (item !is AppWidgetItem && item !is TileItem) return LayoutResult.Err(LayoutError.InvalidTarget)
    fun apply(i: Item): Item = when {
        i.id == itemId && i is AppWidgetItem -> i.copy(visibility = v)
        i.id == itemId && i is TileItem -> i.copy(visibility = v)
        i is StackItem -> i.copy(members = i.members.map(::apply))
        else -> i
    }
    return LayoutResult.Ok(
        copy(pages = pages.map { page -> page.copy(placed = page.placed.map { Placed(apply(it.item), it.cell) }) }),
    )
}

/** Maps every top-level grid item and stack member through [f]. */
private fun Layout.mapWidgets(f: (Item) -> Item): Layout = copy(
    pages = pages.map { page ->
        page.copy(placed = page.placed.map { p ->
            val item = f(p.item)
            Placed(if (item is StackItem) item.copy(members = item.members.map(f)) else item, p.cell)
        })
    },
)

/** Saves the text of a quick-note tile, on the grid or inside a stack. */
fun Layout.setTileNote(itemId: String, text: String): LayoutResult {
    val item = findItem(itemId) ?: return LayoutResult.Err(LayoutError.UnknownItem)
    if (item !is TileItem || item.kind != TileKind.QUICK_NOTE) return LayoutResult.Err(LayoutError.InvalidTarget)
    return LayoutResult.Ok(mapWidgets { if (it.id == itemId && it is TileItem) it.copy(note = text) else it })
}

/** Remembers which member a stack shows (clamped to its members). */
fun Layout.setStackShown(stackId: String, index: Int): LayoutResult {
    val item = findItem(stackId) as? StackItem ?: return LayoutResult.Err(LayoutError.UnknownItem)
    val i = index.coerceIn(0, (item.members.size - 1).coerceAtLeast(0))
    return LayoutResult.Ok(mapWidgets { if (it.id == stackId && it is StackItem) it.copy(shownIndex = i) else it })
}
