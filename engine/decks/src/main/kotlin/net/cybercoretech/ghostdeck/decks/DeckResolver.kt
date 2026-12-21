package net.cybercoretech.ghostdeck.decks

import net.cybercoretech.ghostdeck.model.Deck
import net.cybercoretech.ghostdeck.model.DeckPin
import net.cybercoretech.ghostdeck.model.HOME_DECK_ID
import net.cybercoretech.ghostdeck.model.PinAt
import net.cybercoretech.ghostdeck.model.PinForever
import net.cybercoretech.ghostdeck.model.PinNextChange
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Which deck is active and why, in words the deck sheet shows. [pinEnded]: the pin passed in is over and should be dropped. */
data class Resolution(val deckId: String, val reason: String, val pinEnded: Boolean)

/** Design M4 §5.2, as a pure function: pin, then the first matching deck in priority order, then Home. */
object DeckResolver {
    private val HHMM = DateTimeFormatter.ofPattern("HH:mm")

    /** [matching]: deck id → reason words, for decks whose rules hold now (M4b fills it; M4a passes none). */
    fun resolve(decks: List<Deck>, matching: Map<String, String>, pin: DeckPin?, nowMillis: Long, zone: ZoneId): Resolution {
        var ended = false
        var fallbackReason = "Home is the default"
        if (pin != null) {
            val live = when (val u = pin.until) {
                is PinAt -> u.millis > nowMillis
                is PinNextChange -> u.matchingAtPin == matching.keys
                PinForever -> true
            }
            when {
                decks.none { it.id == pin.deckId } -> { ended = true; fallbackReason = "Pinned deck was deleted" }
                live -> return Resolution(pin.deckId, reasonFor(pin, zone), false)
                else -> ended = true
            }
        }
        decks.firstOrNull { it.id in matching }?.let { return Resolution(it.id, matching.getValue(it.id), ended) }
        return Resolution(HOME_DECK_ID, fallbackReason, ended)
    }

    private fun reasonFor(pin: DeckPin, zone: ZoneId): String = when (val u = pin.until) {
        is PinAt -> "Pinned until " + HHMM.format(Instant.ofEpochMilli(u.millis).atZone(zone))
        is PinNextChange -> "Picked by you"
        PinForever -> "Pinned until you unpin"
    }
}
