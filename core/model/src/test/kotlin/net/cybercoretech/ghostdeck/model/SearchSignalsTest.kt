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
}
