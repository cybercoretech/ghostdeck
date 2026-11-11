package net.cybercoretech.ghostdeck.widgets

import net.cybercoretech.ghostdeck.model.GridSize
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.SUB
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.TileKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TilePlacementTest {
    private val added = mutableListOf<Triple<Item, Int, Int>>()
    private var requests = 0
    private var granted = false
    private var saved = true

    private fun add(kind: TileKind) = placeTile(
        kind, GridSize(5, 6), newId = { "id-$kind" },
        addWidget = { item, sx, sy, done -> added += Triple(item, sx, sy); done(saved) },
        calendarGranted = { granted },
        requestCalendar = { requests++ },
    )

    @Test fun addingEventTileRequestsCalendarOnlyThen() {
        TileKind.entries.filter { it != TileKind.NEXT_EVENT }.forEach { add(it) }
        assertEquals("no other tile asks for the calendar", 0, requests)
        add(TileKind.NEXT_EVENT)
        assertEquals(1, requests)
    }

    @Test fun noRequestWhenAlreadyGrantedOrNotSaved() {
        granted = true
        add(TileKind.NEXT_EVENT)
        assertEquals(0, requests)
        granted = false
        saved = false
        add(TileKind.NEXT_EVENT)
        assertEquals("a tile that was not added gives no reason to ask", 0, requests)
    }

    @Test fun tilesGetTheirDefaultSpanClampedToTheGrid() {
        add(TileKind.CLOCK)
        val (item, sx, sy) = added.single()
        assertEquals(TileItem("id-CLOCK", TileKind.CLOCK), item)
        assertEquals(2 * SUB to 1 * SUB, sx to sy)
        added.clear()
        placeTile(TileKind.SYSTEM, GridSize(3, 4), { "s" }, { _, x, y, d -> added += Triple(TileItem("s", TileKind.SYSTEM), x, y); d(true) }, { true }, {})
        assertTrue(added.single().second <= 3 * SUB)
    }
}
