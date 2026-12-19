package net.cybercoretech.ghostdeck.model

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ConfigValidationTest {
    private fun app(n: String) = AppItem(n, AppKey("p.$n", "C", 0))
    private fun tile(id: String) = TileItem(id, TileKind.CLOCK)
    private fun aw(id: String, w: Int) = AppWidgetItem(id, w, "p/.W", 0)
    private fun cfg(placed: List<Item> = emptyList(), dock: List<Item?> = listOf(null)): GhostdeckConfig {
        val page = Page(placed.mapIndexed { i, it -> Placed(it, cell(0, i)) })
        return GhostdeckConfig(decks = listOf(Deck("d", "D", "h", null, Layout(pages = listOf(page), dock = Dock(dock)))), activeDeckId = "d")
    }

    @Test fun validStackIsValid() = assertNull(cfg(listOf(StackItem("s", listOf(tile("a"), aw("b", 1))))).validationError())
    @Test fun duplicateIdInsideStackIsInvalid() =
        assertNotNull(cfg(listOf(StackItem("s", listOf(tile("a"), tile("a"))))).validationError())
    @Test fun oneMemberStackIsInvalid() = assertNotNull(cfg(listOf(StackItem("s", listOf(tile("a"))))).validationError())
    @Test fun appStackMemberIsInvalid() =
        assertNotNull(cfg(listOf(StackItem("s", listOf(tile("a"), app("x"))))).validationError())
    @Test fun widgetInDockIsInvalid() = assertNotNull(cfg(dock = listOf(tile("t"))).validationError())
    @Test fun widgetInFolderIsInvalid() =
        assertNotNull(cfg(listOf(FolderItem("f", "F", listOf(app("a"), tile("t"))))).validationError())
    @Test fun duplicateAppWidgetIdIsInvalid() =
        assertNotNull(cfg(listOf(aw("a", 5), StackItem("s", listOf(aw("b", 5), tile("t"))))).validationError())
    @Test fun smartFolderOnAPageIsValid() = assertNull(cfg(listOf(SmartFolderItem("sf", "social"))).validationError())
    @Test fun smartFolderInsideAFolderIsInvalid() {
        val err = cfg(listOf(FolderItem("f", "F", listOf(app("a"), SmartFolderItem("sf", "social"))))).validationError()
        org.junit.Assert.assertTrue(err.orEmpty(), err.orEmpty().contains("smart folder inside folder"))
    }
    @Test fun smartFolderInAStackIsInvalid() =
        assertNotNull(cfg(listOf(StackItem("s", listOf(tile("a"), SmartFolderItem("sf", "social"))))).validationError())
}
