package net.cybercoretech.ghostdeck.widgets

import net.cybercoretech.ghostdeck.model.AppWidgetItem
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.LayoutResult
import net.cybercoretech.ghostdeck.model.Purpose
import net.cybercoretech.ghostdeck.model.StackItem
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.remove
import net.cybercoretech.ghostdeck.model.setStackShown
import net.cybercoretech.ghostdeck.model.setTileNote
import net.cybercoretech.ghostdeck.tiles.TileRenderer
import net.cybercoretech.ghostdeck.tiles.TileSources
import net.cybercoretech.ghostdeck.void.LocalRelevance
import net.cybercoretech.ghostdeck.void.SignalInputs
import net.cybercoretech.ghostdeck.widgets.host.AppWidgetRenderer
import net.cybercoretech.ghostdeck.widgets.host.WidgetViewSource

private fun Layout.orSame(r: LayoutResult): Layout = (r as? LayoutResult.Ok)?.layout ?: this

/**
 * The one registry for every widget source (spec 9.0): AppWidgets, built-in tiles and stacks, plus local Void
 * relevance. Everything a renderer changes reaches [onLayoutChange] as a transform on the layout that is current
 * when it runs, never as a snapshot, so a note typed during a catalog change can't undo it.
 */
fun buildWidgetRegistry(
    source: WidgetViewSource,
    tiles: TileSources,
    signals: SignalInputs,
    purposeOf: (provider: String) -> Purpose,
    clock: () -> Long,
    onLayoutChange: ((Layout) -> Layout) -> Unit,
    /** Task 8 starts the READ_CALENDAR request from here. */
    onRequestCalendar: () -> Unit = {},
): WidgetRegistry {
    val registry = WidgetRegistry()
    registry.register(AppWidgetItem::class, AppWidgetRenderer(source) { id -> onLayoutChange { it.remove(id) } })
    registry.register(
        TileItem::class,
        TileRenderer(tiles, onRequestCalendar) { id, text -> onLayoutChange { it.orSame(it.setTileNote(id, text)) } },
    )
    registry.register(StackItem::class, StackRenderer(registry) { id, i -> onLayoutChange { it.orSame(it.setStackShown(id, i)) } })
    registry.relevance = LocalRelevance(signals, purposeOf, clock)
    return registry
}
