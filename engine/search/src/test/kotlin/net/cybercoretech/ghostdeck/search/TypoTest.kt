package net.cybercoretech.ghostdeck.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TypoTest {
    @Test fun keyCostAdjacentIsHalf() {
        assertEquals(0.5, keyCost('s', 'd'), 0.0)
        assertEquals(1.0, keyCost('q', 'p'), 0.0)
    }

    @Test fun damerauCountsTransposition() {
        assertEquals(1.0, damerau("sigal", "signal"), 0.0)
        assertEquals(1.0, damerau("singal", "signal"), 0.0)
    }

    @Test fun typosFindTheApp() {
        // Missing letters ("spotfy", "whtsapp", the spec's examples) are subsequences: found, and ranked higher.
        listOf("spotfy" to "Spotify", "whtsapp" to "WhatsApp", "sptfy" to "Spotify").forEach { (q, label) ->
            assertEquals(MatchKind.SUBSEQUENCE, Matcher.match(q, label)!!.kind)
        }
        // Wrong or swapped letters are what the typo layer adds.
        assertEquals(MatchKind.TYPO, Matcher.match("spotfiy", "Spotify")!!.kind)
        assertEquals(MatchKind.TYPO, Matcher.match("signsl", "Signal")!!.kind)
        assertEquals(MatchKind.TYPO, Matcher.match("whatdapp", "WhatsApp")!!.kind)
        val q = Matcher.match("spotfiy", "Spotify")!!.quality
        assertTrue("$q", q in 0.20..0.39)
    }

    @Test fun shortTokensAllowOnlyOneEdit() {
        assertNull(Matcher.match("cxt", "Calendar"))
        assertEquals(MatchKind.TYPO, Matcher.match("cst", "Cat")?.kind)
    }

    @Test fun typoNeverOutranksARealMatch() {
        assertTrue(Matcher.match("map", "Maps")!!.quality > Matcher.match("mapz", "Maps")!!.quality)
    }
}
