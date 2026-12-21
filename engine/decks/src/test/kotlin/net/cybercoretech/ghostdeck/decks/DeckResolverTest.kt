package net.cybercoretech.ghostdeck.decks

import net.cybercoretech.ghostdeck.model.Deck
import net.cybercoretech.ghostdeck.model.DeckPin
import net.cybercoretech.ghostdeck.model.HOME_DECK_ID
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.PinAt
import net.cybercoretech.ghostdeck.model.PinForever
import net.cybercoretech.ghostdeck.model.PinNextChange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class DeckResolverTest {
    private val zone = ZoneId.of("Europe/London")
    private val now = ZonedDateTime.of(2026, 12, 20, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
    private fun d(id: String) = Deck(id, id, "x", layout = Layout())
    private val decks = listOf(d("work"), d("car"), d(HOME_DECK_ID))
    private fun resolve(matching: Map<String, String> = emptyMap(), pin: DeckPin? = null) =
        DeckResolver.resolve(decks, matching, pin, now, zone)

    @Test fun noPinNoMatchIsHome() {
        assertEquals(Resolution(HOME_DECK_ID, "Home is the default", false), resolve())
    }

    @Test fun pinAtFutureWins() {
        val r = resolve(pin = DeckPin("car", PinAt(now + 3_600_000), now))
        assertEquals("car", r.deckId); assertFalse(r.pinEnded)
    }

    @Test fun pinAtPastEndsAndFallsBack() {
        val r = resolve(pin = DeckPin("car", PinAt(now - 1), now - 10))
        assertEquals(HOME_DECK_ID, r.deckId); assertTrue(r.pinEnded)
    }

    @Test fun nextChangeHoldsWhileMatchingSame() {
        val r = resolve(mapOf("work" to "weekday"), DeckPin("car", PinNextChange(setOf("work")), now))
        assertEquals("car", r.deckId); assertFalse(r.pinEnded)
    }

    @Test fun nextChangeEndsWhenMatchingChanges() {
        val r = resolve(mapOf("work" to "weekday"), DeckPin("car", PinNextChange(emptySet()), now))
        assertEquals("work", r.deckId); assertTrue(r.pinEnded)
    }

    @Test fun foreverHolds() {
        assertEquals("car", resolve(mapOf("work" to "w"), DeckPin("car", PinForever, now)).deckId)
    }

    @Test fun pinToDeletedDeckFallsBackToHome() {
        assertEquals(Resolution(HOME_DECK_ID, "Pinned deck was deleted", true), resolve(pin = DeckPin("gone", PinForever, now)))
    }

    @Test fun firstMatchingDeckInPriorityWins() {
        assertEquals(Resolution("work", "weekday", false), resolve(mapOf("car" to "bt", "work" to "weekday")))
    }

    @Test fun pinBeatsMatching() {
        assertEquals("car", resolve(mapOf("work" to "w"), DeckPin("car", PinAt(now + 1), now)).deckId)
    }

    @Test fun reasonTextsAreExact() {
        val at = ZonedDateTime.of(2026, 12, 20, 18, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("Pinned until 18:00", resolve(pin = DeckPin("car", PinAt(at), now)).reason)
        assertEquals("Picked by you", resolve(pin = DeckPin("car", PinNextChange(emptySet()), now)).reason)
        assertEquals("Pinned until you unpin", resolve(pin = DeckPin("car", PinForever, now)).reason)
        assertEquals("Home is the default", resolve().reason)
        assertEquals("Pinned deck was deleted", resolve(pin = DeckPin("gone", PinForever, now)).reason)
        assertEquals("bt", resolve(mapOf("car" to "bt")).reason)
    }
}
