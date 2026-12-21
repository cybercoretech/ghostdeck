package net.cybercoretech.ghostdeck.decks

import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.AppWidgetItem
import net.cybercoretech.ghostdeck.model.BluetoothDevice
import net.cybercoretech.ghostdeck.model.Deck
import net.cybercoretech.ghostdeck.model.DeckRule
import net.cybercoretech.ghostdeck.model.Headphones
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.Page
import net.cybercoretech.ghostdeck.model.Placed
import net.cybercoretech.ghostdeck.model.TimeWindow
import net.cybercoretech.ghostdeck.model.WifiSsid
import net.cybercoretech.ghostdeck.model.cell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckTemplatesTest {
    private val layout = Layout(hidden = setOf(AppKey("p", "C", 0)))

    @Test fun everyTemplateHasIconAccentAndLabel() {
        assertEquals(7, DeckTemplate.entries.size)
        DeckTemplate.entries.forEach { assertTrue(it.label.isNotBlank() && it.icon.isNotBlank() && it.accentArgb != 0L) }
    }

    @Test fun templateRulesMatchSpec() {
        fun rules(t: DeckTemplate) = DeckTemplates.create(t, "x", layout).rules
        assertEquals(listOf(DeckRule(listOf(TimeWindow(540, 1020, (1..5).toSet()), WifiSsid(null)))), rules(DeckTemplate.WORK))
        assertEquals(listOf(DeckRule(listOf(BluetoothDevice(null, null)))), rules(DeckTemplate.CAR))
        assertEquals(listOf(DeckRule(listOf(TimeWindow(1320, 420, (1..7).toSet())))), rules(DeckTemplate.NIGHT))
        assertEquals(listOf(DeckRule(listOf(Headphones))), rules(DeckTemplate.GYM))
        listOf(DeckTemplate.PERSONAL, DeckTemplate.GAMING, DeckTemplate.TRAVEL).forEach { assertTrue(rules(it).isEmpty()) }
    }

    @Test fun createCopiesTheLayout() {
        val d = DeckTemplates.create(DeckTemplate.CAR, "car1", layout)
        assertEquals("car1", d.id); assertEquals("Car", d.name); assertEquals("🚗", d.icon); assertEquals(layout, d.layout)
    }

    @Test fun cloneKeepsWidgetIdsAndNewId() {
        val w = Layout(pages = listOf(Page(listOf(Placed(AppWidgetItem("w", 42, "p/.P", 0), cell(0, 0))))))
        val src = Deck("a", "A", "🎮", 0xFF00FF00L, w, dimmed = setOf(AppKey("p", "C", 0)))
        val c = DeckTemplates.clone(src, "b", "A copy")
        assertNotEquals(src.id, c.id); assertEquals("A copy", c.name); assertEquals(src.layout, c.layout); assertEquals(src.dimmed, c.dimmed)
    }
}
