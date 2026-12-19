package net.cybercoretech.ghostdeck.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSignalsTest {
    private fun key(i: Int) = AppKey("com.app$i", "Main", 0)

    @Test fun recordKeepsTheNewest50() {
        var s = SearchSignals()
        repeat(51) { s = s.recordLaunch(key(1), now = it.toLong()) }
        val launches = s.apps.getValue(signalKey(key(1))).launches
        assertEquals(50, launches.size)
        assertEquals(1L, launches.first())
        assertEquals(50L, launches.last())
    }

    @Test fun appsAreCappedAt500() {
        var s = SearchSignals()
        repeat(501) { s = s.recordLaunch(key(it), now = 1_000L + it) }
        assertEquals(500, s.apps.size)
        // The newest launch is always kept; the oldest single launch was the least frecent and went.
        assertTrue(signalKey(key(500)) in s.apps)
        assertTrue(signalKey(key(0)) !in s.apps)
    }

    @Test fun keyIncludesTheProfile() {
        assertEquals("com.a/Main/10", signalKey(AppKey("com.a", "Main", 10)))
    }

    private val day = 24L * 60 * 60 * 1000

    @Test fun correctionWeightHalvesIn30Days() {
        val c = Correction("s", "app:x", listOf(0L))
        assertEquals(1.0, correctionWeight(c, 0L), 1e-9)
        assertEquals(0.5, correctionWeight(c, CORRECTION_HALF_LIFE_MS), 1e-9)
        assertEquals(1.0, correctionWeight(Correction("s", "app:x", listOf(10L)), 0L), 1e-9)
    }

    @Test fun correctionsAreCappedAt500() {
        var s = SearchSignals()
        repeat(501) { s = s.recordCorrection("q$it", "app:$it", now = 1_000L + it * day) }
        assertEquals(500, s.corrections.size)
        assertTrue(s.corrections.none { it.query == "q0" })
        assertTrue(s.corrections.any { it.query == "q500" })
    }

    @Test fun repeatPicksAccumulateOnOneCorrection() {
        val s = SearchSignals().recordCorrection("s", "app:x", 1).recordCorrection("s", "app:x", 2)
        assertEquals(listOf(Correction("s", "app:x", listOf(1L, 2L))), s.corrections)
    }

    @Test fun removeCorrectionRemovesOnlyThatPair() {
        val s = SearchSignals().recordCorrection("s", "app:x", 1).recordCorrection("s", "app:y", 1).recordCorrection("t", "app:x", 1)
        val left = s.removeCorrection("s", "app:x").corrections.map { it.query to it.target }
        assertEquals(listOf("s" to "app:y", "t" to "app:x"), left)
    }

    @Test fun queriesKeepTheLast100AndMoveRepeatsToTheEnd() {
        var s = SearchSignals()
        repeat(101) { s = s.recordQuery("q$it") }
        assertEquals(100, s.queries.size)
        assertEquals("q1", s.queries.first())
        s = s.recordQuery("  q5 ")
        assertEquals("q5", s.queries.last())
        assertEquals(100, s.queries.size)
        assertEquals(1, s.queries.count { it == "q5" })
    }

    @Test fun phraseQueriesAreNeverKept() {
        val s = SearchSignals().recordQuery("signal")
        listOf("call mom", "Text mom I'm late", "   ", "call", "TEXT").forEach { assertEquals(s, s.recordQuery(it)) }
    }

    @Test fun mergeUsageUnitesDaysAndDropsOld() {
        val now = 100 * day
        val s = SearchSignals()
            .mergeUsage(mapOf("p" to listOf(now - 61 * day, now - 2 * day)), now)
            .mergeUsage(mapOf("p" to listOf(now - day, now - 2 * day), "q" to listOf(now)), now)
        assertEquals(listOf(now - 2 * day, now - day), s.usage.getValue("p").days)
        assertEquals(listOf(now), s.usage.getValue("q").days)
    }

    @Test fun dropUsageEmptiesOnlyUsage() {
        val s = SearchSignals().recordLaunch(key(1), 1).recordQuery("a").mergeUsage(mapOf("p" to listOf(5L)), 5L)
        val d = s.dropUsage()
        assertTrue(d.usage.isEmpty())
        assertEquals(s.apps, d.apps)
        assertEquals(s.queries, d.queries)
        assertTrue(s.clearQueries().queries.isEmpty())
    }

    @Test fun handoffQueriesAreNeverKept() {
        val s = SearchSignals().recordQuery("@claude secret plan").recordQuery("  @gpt hi")
        assertEquals(emptyList<String>(), s.queries)
    }
}
