package net.cybercoretech.ghostdeck.search

import kotlin.math.ln
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.FRECENCY_HALF_LIFE_MS
import net.cybercoretech.ghostdeck.model.SearchSignals
import net.cybercoretech.ghostdeck.model.frecency
import net.cybercoretech.ghostdeck.model.recordLaunch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FrecencyTest {
    private val now = 1_000_000_000_000L
    private fun app(label: String) = AppEntry(AppKey("com.${label.lowercase()}", "Main", 0), label, ProfileKind.PERSONAL)
    private fun appResult(a: AppEntry) = SearchResult("app", a.label, null, ResultKind.APP, null, a, 1.0, emptyList())

    @Test fun halfLifeHalvesTheWeight() {
        assertEquals(0.5, frecency(listOf(now - FRECENCY_HALF_LIFE_MS), now), 1e-12)
        assertEquals(1.0, frecency(listOf(now), now), 0.0)
        assertEquals(1.0, frecency(listOf(now + 5_000), now), 0.0)
    }

    @Test fun scorerExplainsAndIgnoresUnused() {
        val used = app("Signal")
        val unused = app("Maps")
        var signals = SearchSignals()
        repeat(3) { signals = signals.recordLaunch(used.key, now - it * 60_000L) }
        val ctx = SearchContext(nowMillis = now, signals = signals)
        val reason = FrecencyScorer().factor(appResult(used), ctx)!!
        val f = frecency(signals.apps.values.single().launches, now)
        assertEquals(1 + ln(1 + f), reason.factor, 1e-12)
        assertEquals("used 3× recently", reason.detail)
        assertNull(FrecencyScorer().factor(appResult(unused), ctx))
    }

    @Test fun recentIsOrderedByFrecency() {
        val a = app("Alpha")
        val b = app("Beta")
        val c = app("Gamma")
        val signals = SearchSignals().recordLaunch(a.key, now - FRECENCY_HALF_LIFE_MS * 3)
            .recordLaunch(b.key, now).recordLaunch(b.key, now)
            .recordLaunch(c.key, now)
        val engine = SearchEngine().apply { index(listOf(a, b, c, app("Delta")), emptyList()) }
        assertEquals(listOf(b, c, a), engine.recent(SearchContext(now, signals), limit = 5))
        assertEquals(listOf(b, c), engine.recent(SearchContext(now, signals), limit = 2))
    }

    @Test fun recentSkipsAppsNotInTheIndex() {
        val kept = app("Signal")
        val gone = app("Uninstalled")
        val signals = SearchSignals().recordLaunch(gone.key, now).recordLaunch(kept.key, now - 1000)
        val engine = SearchEngine().apply { index(listOf(kept), emptyList()) }
        assertEquals(listOf(kept), engine.recent(SearchContext(now, signals), limit = 5))
    }

    @Test fun recentIsEmptyWithLearningOff() {
        val a = AppEntry(AppKey("com.a", "com.a.Main", 0), "A", net.cybercoretech.ghostdeck.catalog.ProfileKind.PERSONAL)
        val e = SearchEngine().apply { index(listOf(a), emptyList()) }
        val s = net.cybercoretech.ghostdeck.model.SearchSignals().recordLaunch(a.key, 0)
        assertTrue(e.recent(SearchContext(nowMillis = 0, signals = s), 5).isNotEmpty())
        assertTrue(e.recent(SearchContext(nowMillis = 0, signals = s, learning = false), 5).isEmpty())
    }
}
