package net.cybercoretech.ghostdeck.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatcherTest {
    @Test fun normalizeFoldsCaseAccentsAndSpace() {
        assertEquals("emile zola", normalize("  Émile  Zola "))
    }

    @Test fun exactBeatsPrefixBeatsWordPrefix() {
        val exact = Matcher.match("signal", "Signal")!!
        val prefix = Matcher.match("sig", "Signal")!!
        val word = Matcher.match("maps", "Google Maps")!!
        assertEquals(MatchKind.EXACT, exact.kind)
        assertEquals(MatchKind.PREFIX, prefix.kind)
        assertEquals(MatchKind.WORD_PREFIX, word.kind)
        assertEquals(1.0, exact.quality, 0.0)
        assertTrue(prefix.quality in 0.90..0.99)
        assertTrue(word.quality in 0.80..0.89)
        assertTrue(exact.quality > prefix.quality && prefix.quality > word.quality)
    }

    @Test fun initialsMatch() {
        val m = Matcher.match("gm", "Google Maps")!!
        assertEquals(MatchKind.INITIALS, m.kind)
        assertEquals(0.75, m.quality, 0.0)
    }

    @Test fun subsequenceMatchScoresInBand() {
        val m = Matcher.match("sgnl", "Signal")!!
        assertEquals(MatchKind.SUBSEQUENCE, m.kind)
        assertTrue("${m.quality}", m.quality in 0.40..0.74)
    }

    @Test fun accentBlind() {
        assertEquals(MatchKind.EXACT, Matcher.match("emile", "Émile")!!.kind)
    }

    @Test fun aliasMatchesAreDiscounted() {
        val onLabel = Matcher.match("camera", "Pixel Camera X", aliases = listOf("googlecamera"))!!
        assertEquals(MatchKind.WORD_PREFIX, onLabel.kind)
        assertEquals("Pixel Camera X", onLabel.matched)
        val onAlias = Matcher.match("googlecam", "Cam", aliases = listOf("googlecamera"))!!
        assertEquals("googlecamera", onAlias.matched)
        assertTrue(onAlias.quality <= 0.99 * 0.9)
    }

    @Test fun noMatchIsNull() {
        assertNull(Matcher.match("zzz", "Signal"))
        assertNull(Matcher.match("", "Signal"))
    }

    @Test fun oddQueriesNeverThrow() {
        listOf("   ", "🙂🙂", "*", "שלום", "a".repeat(300)).forEach { q -> Matcher.match(q, "Signal") }
    }
}
