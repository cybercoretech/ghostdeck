package net.cybercoretech.ghostdeck.decks

import net.cybercoretech.ghostdeck.model.DeckState
import net.cybercoretech.ghostdeck.model.DeckSwitch
import org.junit.Assert.assertEquals
import org.junit.Test

class DeckHistoryTest {
    @Test fun newestFirstCappedAt50() {
        var s = DeckState()
        for (i in 1..60) s = DeckHistory.append(s, DeckSwitch(i.toLong(), "a", "b", "r"))
        assertEquals(50, s.history.size)
        assertEquals(60L, s.history.first().atMillis)
        assertEquals(11L, s.history.last().atMillis)
    }
}
