package net.cybercoretech.ghostdeck.commandbar

import net.cybercoretech.ghostdeck.search.ResultKind
import net.cybercoretech.ghostdeck.search.SearchResult
import org.junit.Assert.assertEquals
import org.junit.Test

class ResultSpokenTest {
    @Test fun handoffRowReadsAsHandoff() {
        val row = SearchResult("handoff:p", "Ask Claude", "hello there", ResultKind.HANDOFF, null, null, 1.0, emptyList())
        assertEquals("Ask Claude, hand off, hello there", row.talkBack())
    }
}
