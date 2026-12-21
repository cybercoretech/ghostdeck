package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.model.PinAt
import net.cybercoretech.ghostdeck.model.PinDeck
import net.cybercoretech.ghostdeck.model.PinForever
import net.cybercoretech.ghostdeck.model.PinNextChange
import net.cybercoretech.ghostdeck.model.ShowDeckWhy
import net.cybercoretech.ghostdeck.model.SwitchDeck
import net.cybercoretech.ghostdeck.model.Unpin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class DeckCommandsTest {
    private val zone = ZoneId.of("Europe/London")
    private fun at(h: Int, m: Int, day: Int = 20) = ZonedDateTime.of(2026, 12, day, h, m, 0, 0, zone).toInstant().toEpochMilli()
    private val now = at(12, 0)
    private val decks = listOf(DeckRef("car", "Car", "🚗"), DeckRef("cafe", "Café", "☕"), DeckRef("home", "Home", "🏠"))
    private val ctx = SearchContext(nowMillis = now, zone = zone, decks = decks, activeDeckName = "Home")
    private val engine = SearchEngine()
    private fun search(q: String) = engine.search(q, ctx)

    @Test fun deckVerbSwitchesByPrefix() {
        val r = search("deck ca")
        assertEquals(listOf(SwitchDeck("car"), SwitchDeck("cafe")), r.map { it.action })
        assertEquals("Switch to 🚗 Car", r.first().title)
        assertTrue(r.all { it.kind == ResultKind.DECK })
    }

    @Test fun deckVerbIsAccentBlind() {
        assertEquals(listOf(SwitchDeck("cafe")), search("deck CAFE").map { it.action })
    }

    @Test fun unknownDeckSaysSo() {
        val r = search("deck boat").single()
        assertEquals(ResultKind.NOTICE, r.kind); assertEquals("No deck called boat", r.title); assertEquals(null, r.action)
    }

    @Test fun pinWithoutDurationListsThree() {
        val r = search("pin car")
        assertEquals(
            listOf(PinDeck("car", PinAt(now + 3_600_000)), PinDeck("car", PinNextChange(emptySet())), PinDeck("car", PinForever)),
            r.map { it.action },
        )
        assertEquals(listOf("Pin 🚗 Car for 1 h", "Pin 🚗 Car until next change", "Pin 🚗 Car until you unpin"), r.map { it.title })
    }

    @Test fun pinDurationsParse() {
        fun until(q: String) = (search(q).single().action as PinDeck).until
        assertEquals(PinAt(now + 30 * 60_000), until("pin car 30m"))
        assertEquals(PinAt(now + 2 * 3_600_000), until("pin car 2h"))
        assertEquals(PinAt(now + 90 * 60_000), until("pin car 1h30m"))
        assertEquals(PinAt(at(18, 0)), until("pin car until 18:00"))
        assertEquals(PinAt(at(18, 0)), until("pin car until 6pm"))
        assertEquals(PinAt(at(9, 0, 21)), until("pin car until 9:00"))
        assertEquals(PinForever, until("pin car forever"))
        assertEquals("Pin 🚗 Car until 18:00", search("pin car until 6pm").single().title)
    }

    @Test fun unpinAndWhyRows() {
        assertEquals(Unpin, search("unpin").single().action)
        assertEquals("Unpin deck", search("unpin").single().title)
        val why = search("why").single()
        assertEquals(ShowDeckWhy, why.action); assertEquals("Why Home?", why.title)
    }

    @Test fun noReservedNoticeForDeckVerbs() {
        listOf("deck car", "pin car", "unpin", "why").forEach { q ->
            assertTrue(q, search(q).none { it.title.contains("Comes with") })
        }
    }
}
