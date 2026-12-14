package net.cybercoretech.ghostdeck.widgets

import net.cybercoretech.ghostdeck.model.GridSize
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.SUB
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.TileKind

/** The size a new tile starts at, in whole cells (spec 9.1 sizes); the user resizes it in edit mode. */
internal fun defaultTileCells(kind: TileKind): Pair<Int, Int> = when (kind) {
    TileKind.CLOCK, TileKind.NEXT_ALARM, TileKind.NEXT_EVENT -> 2 to 1
    TileKind.BATTERY -> 1 to 1
    TileKind.QUICK_NOTE, TileKind.SYSTEM -> 2 to 2
}

/**
 * Adds a built-in tile. READ_CALENDAR is requested here and nowhere else: only when the user has just added a
 * Next event tile that was saved and the grant is still missing. Everything else never asks.
 */
internal fun placeTile(
    kind: TileKind,
    grid: GridSize,
    newId: () -> String,
    addWidget: (item: Item, spanX: Int, spanY: Int, onCommitted: (Boolean) -> Unit) -> Unit,
    calendarGranted: () -> Boolean,
    requestCalendar: () -> Unit,
) {
    val (cols, rows) = defaultTileCells(kind)
    addWidget(TileItem(newId(), kind), cols.coerceAtMost(grid.cols) * SUB, rows.coerceAtMost(grid.rows) * SUB) { saved ->
        if (saved && kind == TileKind.NEXT_EVENT && !calendarGranted()) requestCalendar()
    }
}
