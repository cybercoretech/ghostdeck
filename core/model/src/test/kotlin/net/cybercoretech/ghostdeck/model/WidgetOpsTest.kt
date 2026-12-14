package net.cybercoretech.ghostdeck.model

import net.cybercoretech.ghostdeck.model.LayoutError.*
import net.cybercoretech.ghostdeck.model.LayoutResult.Err
import net.cybercoretech.ghostdeck.model.LayoutResult.Ok
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetOpsTest {
    private fun app(n: String) = AppItem(n, AppKey("p.$n", "C", 0))
    private fun tile(id: String, kind: TileKind = TileKind.CLOCK) = TileItem(id, kind)
    private fun aw(id: String, wid: Int) = AppWidgetItem(id, wid, "p.$id/.W", 0)
    private fun ok(r: LayoutResult): Layout = (r as? Ok ?: error("expected Ok but was $r")).layout
    private fun placed(l: Layout, id: String) = l.pages.flatMap { it.placed }.firstOrNull { it.item.id == id }

    private fun overlaps(a: Cell, b: Cell) =
        a.x < b.x + b.spanX && b.x < a.x + a.spanX && a.y < b.y + b.spanY && b.y < a.y + a.spanY

    @Test fun createStackFromTwoTiles() {
        var l = ok(Layout().place(tile("t1"), 0, cell(0, 0, 2, 1)))
        l = ok(l.place(tile("t2", TileKind.BATTERY), 0, cell(0, 2, 2, 2)))
        val r = ok(l.createStack("t2", "t1"))
        assertNull(placed(r, "t2"))
        val stack = r.pages[0].placed.single()
        val s = stack.item as StackItem
        assertEquals(listOf("t1", "t2"), s.members.map { it.id })
        assertEquals(Cell(0, 0, 4, 4), stack.cell)
    }

    @Test fun createStackRejectsApps() {
        var l = ok(Layout().place(tile("t1"), 0, cell(0, 0, 2, 1)))
        l = ok(l.place(app("a"), 0, cell(0, 3)))
        assertEquals(Err(InvalidTarget), l.createStack("a", "t1"))
        assertEquals(Err(InvalidTarget), l.createStack("t1", "a"))
    }

    @Test fun stackOntoStackAppends() {
        var l = ok(Layout().place(tile("t1"), 0, cell(0, 0, 2, 1)))
        l = ok(l.place(tile("t2"), 0, cell(0, 2, 2, 1)))
        l = ok(l.place(aw("w", 7), 0, cell(0, 4, 2, 1)))
        l = ok(l.createStack("t2", "t1"))
        val stackId = l.pages[0].placed.first { it.item is StackItem }.item.id
        l = ok(l.createStack("w", stackId))
        val s = l.pages[0].placed.single().item as StackItem
        assertEquals(listOf("t1", "t2", "w"), s.members.map { it.id })
    }

    @Test fun unstackLastMemberCollapses() {
        var l = ok(Layout().place(tile("t1"), 0, cell(0, 0, 2, 1)))
        l = ok(l.place(tile("t2"), 0, cell(0, 2, 2, 1)))
        l = ok(l.createStack("t2", "t1"))
        val stackId = l.pages[0].placed.single().item.id
        val r = ok(l.unstack(stackId, "t2"))
        assertEquals(2, r.pages[0].placed.size)
        assertTrue(r.pages[0].placed.none { it.item is StackItem })
        assertEquals(Cell(0, 0, 4, 2), placed(r, "t1")!!.cell)
        assertTrue(placed(r, "t2") != null)
        assertTrue(!overlaps(placed(r, "t1")!!.cell, placed(r, "t2")!!.cell))
    }

    @Test fun setSpanRejectsOverlap() {
        var l = ok(Layout().place(tile("t"), 0, cell(0, 0, 2, 1)))
        l = ok(l.place(app("a"), 0, cell(2, 0)))
        assertEquals(Err(Occupied), l.setSpan("t", 3 * SUB, SUB))
        assertTrue(l.setSpan("t", 2 * SUB, 2 * SUB) is Ok)
    }

    @Test fun setSpanRejectsOutOfBounds() {
        val l = ok(Layout().place(tile("t"), 0, cell(3, 0, 2, 1)))
        assertEquals(Err(OutOfBounds), l.setSpan("t", 3 * SUB, SUB))
        assertEquals(Err(OutOfBounds), l.setSpan("t", 0, SUB))
    }

    @Test fun setSpanRejectsApps() {
        val l = ok(Layout().place(app("a"), 0, cell(0, 0)))
        assertEquals(Err(InvalidTarget), l.setSpan("a", 4, 4))
        assertEquals(Err(UnknownItem), l.setSpan("nope", 4, 4))
    }

    @Test fun resizeKeepsWidgetsWithoutOverlap() {
        var l = ok(Layout().place(tile("t"), 0, cell(0, 0, 4, 2)))
        var n = 0
        for (r in 2 until 6) for (c in 0 until 5) {
            if (r == 2 && c >= 4) continue
            l = ok(l.place(app("a${n++}"), 0, cell(c, r)))
        }
        val total = l.pages.sumOf { it.placed.size }
        val out = l.resize(GridSize(4, 5))
        assertEquals(total, out.pages.sumOf { it.placed.size })
        out.pages.forEach { page ->
            val cells = page.placed.map { it.cell }
            for (i in cells.indices) for (j in i + 1 until cells.size) assertTrue(!overlaps(cells[i], cells[j]))
        }
    }

    @Test fun allAppWidgetIdsIncludesStackMembers() {
        var l = ok(Layout().place(aw("w1", 11), 0, cell(0, 0, 2, 1)))
        l = ok(l.place(aw("w2", 12), 0, cell(0, 2, 2, 1)))
        l = ok(l.place(aw("w3", 13), 0, cell(0, 4, 2, 1)))
        l = ok(l.place(tile("t"), 0, cell(3, 0, 2, 1)))
        l = ok(l.createStack("w2", "w1"))
        assertEquals(setOf(11, 12, 13), l.allAppWidgetIds())
    }

    @Test fun widgetCannotGoInDockOrFolder() {
        var l = ok(Layout().place(tile("t"), 0, cell(0, 0, 2, 1)))
        l = ok(l.place(FolderItem("f", "F", listOf(app("c1"), app("c2"))), 0, cell(3, 3)))
        assertEquals(Err(InvalidTarget), l.move("t", Target.DockSlot(0)))
        assertEquals(Err(InvalidTarget), l.move("t", Target.IntoFolder("f")))
    }

    @Test fun setWidgetVisibilityOnWidgetsOnly() {
        var l = ok(Layout().place(tile("t"), 0, cell(0, 0, 2, 1)))
        l = ok(l.place(app("a"), 0, cell(0, 2)))
        val r = ok(l.setWidgetVisibility("t", WidgetVisibility.VOID))
        assertEquals(WidgetVisibility.VOID, (r.findItem("t") as TileItem).visibility)
        assertEquals(Err(InvalidTarget), l.setWidgetVisibility("a", WidgetVisibility.VOID))
    }

    @Test fun unstackOnDegenerateStackDoesNotThrow() {
        val l = Layout(pages = listOf(Page(listOf(Placed(StackItem("s", listOf(tile("a"))), cell(0, 0, 2, 1))))))
        val r = ok(l.unstack("s", "a"))
        assertEquals("a", r.pages[0].placed.single().item.id)
    }

    @Test fun setTileNoteUpdatesTopLevelAndStackMembers() {
        val note = TileItem("n", TileKind.QUICK_NOTE)
        val inStack = TileItem("m", TileKind.QUICK_NOTE)
        var l = ok(Layout().place(note, 0, cell(0, 0, 2, 2)))
        l = ok(l.place(StackItem("s", listOf(inStack, tile("c"))), 0, cell(2, 0, 2, 2)))
        l = ok(l.setTileNote("n", "milk"))
        l = ok(l.setTileNote("m", "eggs"))
        assertEquals("milk", (l.findItem("n") as TileItem).note)
        assertEquals("eggs", (l.findItem("m") as TileItem).note)
        assertEquals(Err(InvalidTarget), l.setTileNote("c", "x"))
        assertEquals(Err(UnknownItem), l.setTileNote("nope", "x"))
    }

    @Test fun setStackShownClampsToMembers() {
        val l = Layout(pages = listOf(Page(listOf(Placed(StackItem("s", listOf(tile("a"), tile("b"))), cell(0, 0, 2, 1))))))
        assertEquals(1, (ok(l.setStackShown("s", 1)).findItem("s") as StackItem).shownIndex)
        assertEquals(1, (ok(l.setStackShown("s", 9)).findItem("s") as StackItem).shownIndex)
        assertEquals(Err(UnknownItem), l.setStackShown("x", 0))
    }
}
