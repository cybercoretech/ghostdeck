package net.cybercoretech.ghostdeck.model

import net.cybercoretech.ghostdeck.model.LayoutError.*
import net.cybercoretech.ghostdeck.model.LayoutResult.Err
import net.cybercoretech.ghostdeck.model.LayoutResult.Ok
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutOpsTest {
    private fun key(n: String, user: Long = 0) = AppKey("p.$n", "C", user)
    private fun app(n: String, user: Long = 0) = AppItem(n, key(n, user))
    private fun ok(r: LayoutResult): Layout = (r as? Ok ?: error("expected Ok but was $r")).layout
    private fun cellOf(l: Layout, id: String): Cell? =
        l.pages.flatMap { it.placed }.firstOrNull { it.item.id == id }?.cell

    private fun Cell.overlapsCell(o: Cell) =
        x < o.x + o.spanX && o.x < x + spanX && y < o.y + o.spanY && o.y < y + spanY

    private fun assertNoOverlaps(l: Layout) = l.pages.forEachIndexed { pi, page ->
        val cells = page.placed.map { it.cell }
        for (i in cells.indices) for (j in i + 1 until cells.size) {
            assertTrue("page $pi: ${cells[i]} overlaps ${cells[j]}", !cells[i].overlapsCell(cells[j]))
        }
    }

    @Test fun placeRejectsDuplicateId() {
        val l = ok(Layout().place(app("a"), 0, cell(0, 0)))
        val dup = AppItem("a", key("other"))
        assertEquals(Err(InvalidTarget), l.place(dup, 0, cell(3, 3)))
        assertEquals(1, l.pages.sumOf { it.placed.size })
    }

    @Test fun placeRejectsDuplicateIdOfFolderChildAndDockItem() {
        var l = ok(Layout().place(FolderItem("f", "F", listOf(app("c1"), app("c2"))), 0, cell(0, 0)))
        assertEquals(Err(InvalidTarget), l.place(app("c1"), 0, cell(3, 3)))
        l = l.copy(dock = Dock(listOf(app("d0"), null)))
        assertEquals(Err(InvalidTarget), l.place(app("d0"), 0, cell(3, 3)))
    }

    @Test fun placeRejectsOutOfBounds() { assertEquals(Err(OutOfBounds), Layout().place(app("a"), 0, cell(5, 0))) }
    @Test fun halfStepAtRightEdgeOutOfBounds() { assertEquals(Err(OutOfBounds), Layout().place(app("a"), 0, Cell(9, 0))) }
    @Test fun placeRejectsOccupied() {
        val l = ok(Layout().place(app("a"), 0, cell(0, 0)))
        assertEquals(Err(Occupied), l.place(app("b"), 0, cell(0, 0)))
    }
    @Test fun halfOffsetOverlapIsOccupied() {
        val l = ok(Layout().place(app("a"), 0, cell(0, 0)))
        assertEquals(Err(Occupied), l.place(app("b"), 0, Cell(1, 0)))
    }
    @Test fun halfOffsetBesideIsFree() {
        val l = ok(Layout().place(app("a"), 0, cell(0, 0)))
        assertTrue(l.place(app("b"), 0, Cell(2, 1)) is Ok)
    }
    @Test fun placeOnNextPageAppends() {
        assertEquals(2, ok(Layout().place(app("a"), 1, Cell(0, 0))).pages.size)
    }
    @Test fun placeBeyondNextPageOutOfBounds() {
        assertEquals(Err(OutOfBounds), Layout().place(app("a"), 2, Cell(0, 0)))
    }

    @Test fun resizeKeepsHalfOffsetsInBounds() {
        val l = ok(Layout().place(app("a"), 0, Cell(3, 1)))
        val l2 = ok(l.place(app("b"), 0, Cell(8, 0)))
        val r = l2.resize(GridSize(4, 5))
        assertEquals(Cell(3, 1), cellOf(r, "a"))
        val b = cellOf(r, "b")!!
        assertTrue(b.isWholeAligned)
        assertTrue(b.x + b.spanX <= 8 && b.y + b.spanY <= 10)
        assertEquals(setOf(key("a"), key("b")), r.allAppKeys())
        assertNoOverlaps(r)
    }

    @Test fun resizeClampsSpanToNewGrid() {
        val wide = AppItem("w", key("w"))
        val l = ok(Layout().place(wide, 0, Cell(0, 0, 8, 2)))
        val r = l.resize(GridSize(3, 6))
        val c = cellOf(r, "w")!!
        assertEquals(6, c.spanX)
        assertTrue(c.x >= 0 && c.x + c.spanX <= 6 && c.y + c.spanY <= 12)
        assertEquals(setOf(key("w")), r.allAppKeys())
        assertNoOverlaps(r)
    }

    @Test fun resizeAppendsPageWhenNoFreeCell() {
        var l = Layout()
        for (r in 0 until 4) for (c in 0 until 3) l = ok(l.place(app("a$r$c"), 0, cell(c, r)))
        l = ok(l.place(app("far"), 0, cell(4, 0)))
        val before = l.pages.size
        val out = l.resize(GridSize(3, 4))
        assertEquals(before + 1, out.pages.size)
        assertEquals(1, out.pages.last().placed.size)
        assertEquals(13, out.allAppKeys().size)
        assertNoOverlaps(out)
    }

    @Test fun resizeReflowsOverflowWithoutLoss() {
        var l = Layout()
        for (r in 0 until 6) for (c in 0 until 5) l = ok(l.place(app("a$r$c"), 0, cell(c, r)))
        assertEquals(30, l.allAppKeys().size)
        val out = l.resize(GridSize(4, 5))
        assertEquals(30, out.allAppKeys().size)
        assertTrue(out.pages.size >= 2)
        out.pages.flatMap { it.placed }.forEach {
            assertTrue(it.cell.x + it.cell.spanX <= 8 && it.cell.y + it.cell.spanY <= 10)
        }
        assertNoOverlaps(out)
    }

    @Test fun swipeUpOnlyForAppsAndShortcuts() {
        val folder = FolderItem("f", "F", listOf(app("c1"), app("c2")))
        var l = ok(Layout().place(app("a"), 0, cell(0, 0)))
        l = ok(l.place(folder, 0, cell(1, 0)))
        val act = LaunchApp(key("z"))
        val a = ok(l.setSwipeUp("a", act))
        assertEquals(act, (a.findItem("a") as AppItem).swipeUp)
        assertEquals(Err(InvalidTarget), l.setSwipeUp("f", act))
        val child = ok(l.setSwipeUp("c1", ShowShortcuts))
        assertEquals(ShowShortcuts, (child.findItem("c1") as AppItem).swipeUp)
        assertEquals(Err(UnknownItem), l.setSwipeUp("nope", act))
        val cleared = ok(a.setSwipeUp("a", null))
        assertNull((cleared.findItem("a") as AppItem).swipeUp)
    }

    @Test fun dockSlotMoves() {
        val dock = Dock(listOf(app("d0"), null, app("d2"), null, null))
        var l = Layout(dock = dock)
        l = ok(l.place(app("g"), 0, cell(0, 0)))
        assertEquals(Err(Occupied), l.move("g", Target.DockSlot(2)))
        assertEquals(Err(OutOfBounds), l.move("g", Target.DockSlot(5)))
        val moved = ok(l.move("g", Target.DockSlot(1)))
        assertEquals("g", moved.dock.items[1]?.id)
        assertNull(cellOf(moved, "g"))
        assertThrows(IllegalArgumentException::class.java) { Dock(List(7) { null }) }
    }

    @Test fun moveWithinGridIgnoresSelf() {
        val l = ok(Layout().place(app("a"), 0, cell(0, 0)))
        val moved = ok(l.move("a", Target.Grid(0, Cell(1, 0))))
        assertEquals(Cell(1, 0), cellOf(moved, "a"))
    }

    @Test fun moveIntoFolder() {
        var l = ok(Layout().place(FolderItem("f", "F", listOf(app("c1"), app("c2"))), 0, cell(0, 0)))
        l = ok(l.place(app("a"), 0, cell(1, 0)))
        val m = ok(l.move("a", Target.IntoFolder("f")))
        assertEquals(listOf("c1", "c2", "a"), (m.findItem("f") as FolderItem).children.map { it.id })
        assertNull(cellOf(m, "a"))
        assertEquals(Err(InvalidTarget), l.move("a", Target.IntoFolder("a")))
    }

    @Test fun folderCannotNest() {
        var l = ok(Layout().place(FolderItem("f1", "A", listOf(app("a"), app("b"))), 0, cell(0, 0)))
        l = ok(l.place(FolderItem("f2", "B", listOf(app("c"), app("d"))), 0, cell(1, 0)))
        assertEquals(Err(NestedFolder), l.move("f1", Target.IntoFolder("f2")))
    }

    @Test fun removeAppCollapsesFolder() {
        val l = ok(Layout().place(FolderItem("f", "F", listOf(app("a"), app("b"))), 0, cell(1, 1)))
        val r = l.removeApp(key("a"))
        assertEquals(app("b"), r.pages[0].placed.single().item)
        assertEquals(cell(1, 1), r.pages[0].placed.single().cell)
    }

    @Test fun removeAppRemovesEmptyFolderAndDockEntries() {
        var l = Layout(dock = Dock(listOf(app("a"), null)))
        l = ok(l.place(app("a2"), 0, cell(0, 0)))
        val r = l.removeApp(key("a"))
        assertNull(r.dock.items[0])
        assertEquals(1, r.pages[0].placed.size)
    }

    @Test fun removeAppOnlyMatchesSameUser() {
        var l = ok(Layout().place(AppItem("u0", AppKey("p", "C", 0)), 0, cell(0, 0)))
        l = ok(l.place(AppItem("u10", AppKey("p", "C", 10)), 0, cell(1, 0)))
        val r = l.removeApp(AppKey("p", "C", 10))
        assertNotNull(r.findItem("u0"))
        assertNull(r.findItem("u10"))
    }

    @Test fun gridBoundsValidated() {
        assertThrows(IllegalArgumentException::class.java) { GridSize(9, 6) }
        assertThrows(IllegalArgumentException::class.java) { GridSize(5, 3) }
    }

    @Test fun createFolderFromTwoApps() {
        var l = ok(Layout().place(app("onto"), 0, cell(0, 0)))
        l = ok(l.place(app("dragged"), 0, cell(2, 2)))
        val r = ok(l.createFolder("dragged", "onto", "Games"))
        val placed = r.pages[0].placed
        assertEquals(1, placed.size)
        val f = placed.single().item as FolderItem
        assertEquals("Games", f.name)
        assertEquals(listOf("onto", "dragged"), f.children.map { it.id })
        assertEquals(cell(0, 0), placed.single().cell)
        assertTrue(r.place(app("x"), 0, cell(2, 2)) is Ok)
    }

    @Test fun smartFolderCannotGoIntoAFolder() {
        var l = ok(Layout().place(SmartFolderItem("sf", "social"), 0, cell(0, 0)))
        l = ok(l.place(FolderItem("f", "F", listOf(app("c"), app("d"))), 0, cell(1, 0)))
        assertEquals(Err(NestedFolder), l.move("sf", Target.IntoFolder("f")))
    }

    @Test fun smartFolderCannotMakeAFolder() {
        var l = ok(Layout().place(SmartFolderItem("sf", "social"), 0, cell(0, 0)))
        l = ok(l.place(app("c"), 0, cell(1, 0)))
        assertEquals(Err(NestedFolder), l.createFolder("sf", "c"))
        assertEquals(Err(InvalidTarget), l.createFolder("c", "sf"))
    }

    @Test fun createFolderRejectsFolders() {
        var l = ok(Layout().place(FolderItem("f", "F", listOf(app("a"), app("b"))), 0, cell(0, 0)))
        l = ok(l.place(app("c"), 0, cell(1, 0)))
        assertEquals(Err(NestedFolder), l.createFolder("f", "c"))
        assertEquals(Err(InvalidTarget), l.createFolder("c", "f"))
    }

    @Test fun firstFreeCellSkipsOccupiedAndAppendsPage() {
        var l = ok(Layout().place(app("a"), 0, cell(0, 0)))
        assertEquals(0 to cell(1, 0), l.firstFreeCell())
        l = Layout(grid = GridSize(3, 4))
        for (r in 0 until 4) for (c in 0 until 3) l = ok(l.place(app("a$r$c"), 0, cell(c, r)))
        assertEquals(1 to Cell(0, 0), l.firstFreeCell())
    }

    @Test fun remapAppUpdatesItemsAndHidden() {
        val stale = key("old")
        val fresh = key("new")
        var l = Layout(hidden = setOf(stale))
        l = ok(l.place(AppItem("a", stale), 0, cell(0, 0)))
        val r = l.remapApp(stale, fresh)
        assertEquals(setOf(fresh), r.allAppKeys())
        assertEquals(setOf(fresh), r.hidden)
    }

    @Test fun dropEmptyTrailingPagesKeepsOne() {
        val l = Layout(pages = listOf(Page(), Page(), Page()))
        assertEquals(1, l.dropEmptyTrailingPages().pages.size)
        val l2 = ok(Layout(pages = listOf(Page(), Page())).place(app("a"), 0, cell(0, 0)))
        assertEquals(1, l2.dropEmptyTrailingPages().pages.size)
        val l3 = ok(Layout(pages = listOf(Page(), Page())).place(app("a"), 1, cell(0, 0)))
        assertEquals(2, l3.dropEmptyTrailingPages().pages.size)
    }

    @Test fun removeDeletesAnywhere() {
        var l = ok(Layout().place(app("a"), 0, cell(0, 0)))
        l = ok(l.place(FolderItem("f", "F", listOf(app("c1"), app("c2"), app("c3"))), 0, cell(1, 0)))
        assertNull(l.remove("a").findItem("a"))
        assertEquals(2, (l.remove("c1").findItem("f") as FolderItem).children.size)
    }

    @Test fun configHelpers() {
        val d1 = Deck("d1", "One", "x", layout = Layout())
        val d2 = Deck("d2", "Two", "y", layout = Layout())
        val c = GhostdeckConfig(decks = listOf(d1, d2), activeDeckId = "d2")
        assertEquals(d2, c.activeDeck())
        val c2 = c.updateActiveLayout { ok(it.place(app("a"), 0, cell(0, 0))) }
        assertEquals(setOf(key("a")), c2.activeDeck().layout.allAppKeys())
        assertTrue(c2.decks[0].layout.allAppKeys().isEmpty())
    }

    @Test fun resizeDockMovesOverflowToGrid() {
        var l = Layout(dock = Dock(List(5) { null }))
        l = l.copy(dock = Dock(listOf(app("d0"), app("d1"), null, app("d3"), app("d4"))))
        val shrunk = l.resizeDock(2)
        assertEquals(2, shrunk.dock.items.size)
        assertEquals("d0", shrunk.dock.items[0]?.id)
        assertEquals("d1", shrunk.dock.items[1]?.id)
        // d3 and d4 did not fit and land on the first free cells, in slot order.
        assertEquals(Cell(0, 0), cellOf(shrunk, "d3"))
        assertEquals(Cell(2, 0), cellOf(shrunk, "d4"))
        // Growing pads with empty slots and keeps every item in its slot.
        val grown = shrunk.resizeDock(6)
        assertEquals(6, grown.dock.items.size)
        assertEquals("d1", grown.dock.items[1]?.id)
        assertNull(grown.dock.items[5])
        assertEquals(shrunk.pages, grown.pages)
    }

    @Test fun resizeDockClampsToSpecRange() {
        assertEquals(0, Layout().resizeDock(-3).dock.items.size)
        assertEquals(6, Layout().resizeDock(99).dock.items.size)
    }

    @Test fun remapToAlreadyPlacedKeyDropsStale() {
        var l = ok(Layout().place(AppItem("s", key("old")), 0, cell(0, 0)))
        l = ok(l.place(AppItem("n", key("new")), 0, cell(2, 0)))
        val r = l.remapApp(key("old"), key("new"))
        val items = r.pages.flatMap { it.placed }.map { it.item }
        assertEquals(1, items.size)
        assertEquals(key("new"), (items.single() as AppItem).app)
        assertEquals(setOf(key("new")), r.allAppKeys())
    }

    @Test fun remapToAlreadyPlacedKeyFoldsHidden() {
        val l = ok(Layout().place(AppItem("n", key("new")), 0, cell(0, 0))).copy(hidden = setOf(key("old"), key("new")))
        assertEquals(setOf(key("new")), l.remapApp(key("old"), key("new")).hidden)
    }

    @Test fun renameFolderChangesItsName() {
        val l = ok(Layout().place(FolderItem("f", "Old", listOf(app("a"), app("b"))), 0, cell(0, 0)))
        val r = ok(l.renameFolder("f", "  Games  "))
        assertEquals("Games", (r.findItem("f") as FolderItem).name)
        assertEquals(listOf("a", "b"), (r.findItem("f") as FolderItem).children.map { it.id })
        assertEquals(cell(0, 0), cellOf(r, "f"))
    }

    @Test fun renameFolderTrimsAndFallsBackToFolderWhenBlank() {
        val l = ok(Layout().place(FolderItem("f", "Old", listOf(app("a"), app("b"))), 0, cell(0, 0)))
        assertEquals("Folder", (ok(l.renameFolder("f", "   ")).findItem("f") as FolderItem).name)
        assertEquals(40, (ok(l.renameFolder("f", "x".repeat(50))).findItem("f") as FolderItem).name.length)
    }

    @Test fun renameFolderRejectsAMissingOrNonFolderItem() {
        val l = ok(Layout().place(app("a"), 0, cell(0, 0)))
        assertEquals(Err(UnknownItem), l.renameFolder("nope", "X"))
        assertEquals(Err(InvalidTarget), l.renameFolder("a", "X"))
    }

    @Test fun takeOutOfFolderPlacesTheChildOnTheFolderPage() {
        var l = ok(Layout().place(FolderItem("f", "F", listOf(app("c1"), app("c2"))), 0, cell(0, 0)))
        l = ok(l.place(app("a"), 0, cell(1, 0)))
        val r = ok(l.takeOutOfFolder("c1"))
        assertEquals(cell(2, 0), cellOf(r, "c1"))
        // The folder keeps its place and its remaining child; a one-child folder must not collapse.
        val f = r.findItem("f") as FolderItem
        assertEquals(listOf("c2"), f.children.map { it.id })
        assertEquals(cell(0, 0), cellOf(r, "f"))
        assertNoOverlaps(r)
    }

    @Test fun takeOutOfFolderFallsBackToFirstFreePageWhenTheFolderPageIsFull() {
        var l = ok(Layout().place(FolderItem("f", "F", listOf(app("c1"), app("c2"))), 0, cell(0, 0)))
        var n = 0
        for (r in 0 until 6) for (c in 0 until 5) if (r != 0 || c != 0) l = ok(l.place(app("a${n++}"), 0, cell(c, r)))
        val r = ok(l.takeOutOfFolder("c1"))
        assertEquals(2, r.pages.size)
        assertEquals("c1", r.pages[1].placed.single().item.id)
        assertEquals(Cell(0, 0), r.pages[1].placed.single().cell)
    }

    @Test fun takeOutOfFolderRejectsAMissingItem() {
        assertEquals(Err(UnknownItem), Layout().takeOutOfFolder("nope"))
    }

    @Test fun takeOutOfFolderFromDockStartsAtPageZero() {
        var l = Layout(dock = Dock(listOf(FolderItem("f", "F", listOf(app("c1"), app("c2"))), null, null, null, null)))
        l = ok(l.place(app("a"), 0, cell(0, 0)))
        val r = ok(l.takeOutOfFolder("c1"))
        assertEquals(cell(1, 0), cellOf(r, "c1"))
        assertEquals("f", r.dock.items[0]?.id)
        assertEquals(listOf("c2"), (r.findItem("f") as FolderItem).children.map { it.id })
    }

    @Test fun addPageAppendsAnExplicitPage() {
        val l = Layout().addPage()
        assertEquals(2, l.pages.size)
        assertTrue(l.pages[1].placed.isEmpty())
        assertTrue(l.pages[1].addedByUser)
        assertTrue(!l.pages[0].addedByUser)
    }

    @Test fun removePageDropsAnEmptyPage() {
        val l = Layout(pages = listOf(Page(listOf(Placed(app("a"), cell(0, 0)))), Page(addedByUser = true)))
        val r = ok(l.removePage(1))
        assertEquals(1, r.pages.size)
        assertEquals("a", r.pages[0].placed.single().item.id)
    }

    @Test fun removePageRefusesANonEmptyPage() {
        val l = Layout(pages = listOf(Page(listOf(Placed(app("a"), cell(0, 0)))), Page()))
        assertEquals(Err(InvalidTarget), l.removePage(0))
    }

    @Test fun removePageRefusesTheLastPage() {
        assertEquals(Err(OutOfBounds), Layout().removePage(0))
        assertEquals(Err(OutOfBounds), Layout().removePage(5))
    }

    @Test fun dropEmptyTrailingPagesKeepsAnExplicitPage() {
        val l = Layout(pages = listOf(Page(listOf(Placed(app("a"), cell(0, 0)))), Page(addedByUser = true)))
        assertEquals(2, l.dropEmptyTrailingPages().pages.size)
    }

    @Test fun dropEmptyTrailingPagesStillDropsImplicitOnes() {
        val l = Layout(pages = listOf(Page(), Page(addedByUser = true), Page()))
        val r = l.dropEmptyTrailingPages()
        assertEquals(2, r.pages.size)
        assertTrue(r.pages[1].addedByUser)
    }

    @Test fun movingAnItemKeepsAnExplicitPage() {
        val l = ok(Layout().place(app("a"), 0, cell(0, 0))).addPage()
        val moved = ok(l.move("a", Target.Grid(0, cell(1, 0))))
        assertTrue(moved.pages.last().addedByUser)
        assertEquals(2, moved.dropEmptyTrailingPages().pages.size)
    }

    @Test fun placingAndRemovingOnAnExplicitPageKeepsItExplicit() {
        var l = Layout().addPage()
        l = ok(l.place(app("a"), 1, cell(0, 0)))
        assertTrue(l.pages[1].addedByUser)
        l = l.remove("a")
        assertTrue(l.pages[1].addedByUser)
        assertEquals(2, l.dropEmptyTrailingPages().pages.size)
    }
}
