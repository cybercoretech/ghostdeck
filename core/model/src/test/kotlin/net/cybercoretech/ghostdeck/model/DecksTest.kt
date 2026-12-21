package net.cybercoretech.ghostdeck.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DecksTest {
    private val app = AppKey("p.a", "C", 0)
    private fun deck(id: String) = Deck(id, id.replaceFirstChar(Char::uppercase), "x", layout = Layout())
    private val home = Deck(HOME_DECK_ID, "Home", "home", layout = Layout())
    private fun cfg(vararg ids: String, active: String = HOME_DECK_ID) =
        GhostdeckConfig(decks = ids.map(::deck) + home, activeDeckId = active)

    private fun GhostdeckConfig.ids() = decks.map { it.id }

    @Test fun addDeckGoesBeforeHome() {
        assertEquals(listOf("a", "b", HOME_DECK_ID), cfg("a").addDeck(deck("b")).ids())
    }

    @Test fun homeCannotMoveOrBeDeleted() {
        val c = cfg("a")
        assertEquals(c, c.moveDeck(HOME_DECK_ID, -1))
        assertEquals(c, c.deleteDeck(HOME_DECK_ID))
    }

    @Test fun moveDeckClampsAboveHome() {
        val c = cfg("a", "b")
        assertEquals(listOf("a", "b", HOME_DECK_ID), c.moveDeck("b", 1).ids())
        assertEquals(listOf("b", "a", HOME_DECK_ID), c.moveDeck("b", -1).ids())
        assertEquals(listOf("b", "a", HOME_DECK_ID), c.moveDeck("b", -5).ids())
    }

    @Test fun deletingActiveDeckActivatesHome() {
        val c = cfg("a", active = "a").deleteDeck("a")
        assertEquals(listOf(HOME_DECK_ID), c.ids())
        assertEquals(HOME_DECK_ID, c.activeDeckId)
    }

    @Test fun editDeckKeepsLayout() {
        val layout = Layout(hidden = setOf(app))
        val c = GhostdeckConfig(decks = listOf(deck("a").copy(layout = layout), home), activeDeckId = HOME_DECK_ID).editDeck("a", "Car", "🚗", 0xFFFF4FD8L)
        val a = c.decks.first()
        assertEquals("Car", a.name); assertEquals("🚗", a.icon); assertEquals(0xFFFF4FD8L, a.accentArgb); assertEquals(layout, a.layout)
    }

    @Test fun toggleDimmedAndBoostFlip() {
        val d = deck("a").toggleDimmed(app).toggleBoost(app)
        assertTrue(app in d.dimmed); assertTrue(app in d.searchBoost)
        val e = d.toggleDimmed(app).toggleBoost(app)
        assertFalse(app in e.dimmed); assertFalse(app in e.searchBoost)
    }

    @Test fun legacyHomeIconReadsAsHouse() {
        assertEquals("🏠", home.iconGlyph())
        assertEquals("🚗", deck("a").copy(icon = "🚗").iconGlyph())
    }
}
