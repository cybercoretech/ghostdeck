package net.cybercoretech.ghostdeck.search

import java.time.ZoneOffset
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.AppSignal
import net.cybercoretech.ghostdeck.model.OpenApp
import net.cybercoretech.ghostdeck.model.SearchSignals
import net.cybercoretech.ghostdeck.model.UsageSignal
import net.cybercoretech.ghostdeck.model.recordCorrection
import net.cybercoretech.ghostdeck.model.signalKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ScorersTest {
    private val hour = 60L * 60 * 1000
    private val day = 24 * hour
    private val base = 100 * day // midnight UTC
    private val app = AppEntry(AppKey("org.signal", "org.signal.Main", 0), "Signal", ProfileKind.PERSONAL)
    private val result = SearchResult("app:org.signal/org.signal.Main/0", "Signal", null, ResultKind.APP, OpenApp(app.key), app, 0.9, emptyList())

    private fun launchesAt(hourOfDay: Int, count: Int) = (0 until count).map { base - (it + 1) * day + hourOfDay * hour + 5 * 60_000 }
    private fun ctx(now: Long, signals: SearchSignals = SearchSignals(), query: String = "") =
        SearchContext(nowMillis = now, signals = signals, zone = ZoneOffset.UTC, query = query)
    private fun withLaunches(l: List<Long>) = SearchSignals(apps = mapOf(signalKey(app.key) to AppSignal(l)))

    @Test fun morningAppIsBoostedInTheMorning() {
        val s = withLaunches(launchesAt(8, 6))
        val r = TimeOfDayScorer().factor(result, ctx(base + 8 * hour + 30 * 60_000, s))!!
        assertEquals(2.0, r.factor, 1e-9)
        assertEquals("opened 6 of 6 times around 08:00", r.detail)
        assertNull(TimeOfDayScorer().factor(result, ctx(base + 20 * hour + 30 * 60_000, s)))
    }

    @Test fun fewLaunchesGiveNoTimeBoost() {
        assertNull(TimeOfDayScorer().factor(result, ctx(base + 8 * hour, withLaunches(launchesAt(8, 4)))))
    }

    @Test fun aWrappedHourCountsAroundMidnight() {
        assertNotNull(TimeOfDayScorer().factor(result, ctx(base + 10 * 60_000, withLaunches(launchesAt(23, 6)))))
    }

    @Test fun correctionBoostsThePickedRow() {
        val s = SearchSignals().recordCorrection("s", result.id, base)
        assertEquals(2.0, CorrectionScorer().factor(result, ctx(base, s, query = "S "))!!.factor, 1e-9)
        assertEquals("picked for \"s\" before", CorrectionScorer().factor(result, ctx(base, s, query = "s"))!!.detail)
        assertNull(CorrectionScorer().factor(result, ctx(base, s, query = "si")))
    }

    @Test fun correctionCapsAtThree() {
        var s = SearchSignals()
        repeat(5) { s = s.recordCorrection("s", result.id, base) }
        assertEquals(3.0, CorrectionScorer().factor(result, ctx(base, s, query = "s"))!!.factor, 1e-9)
    }

    @Test fun usageAccessBoostsPersonalAppsOnly() {
        val s = SearchSignals(usage = mapOf("org.signal" to UsageSignal(listOf(base - day, base))))
        val r = UsageAccessScorer().factor(result, ctx(base, s))!!
        assertEquals("used on 2 days lately (Usage Access)", r.detail)
        assertEquals(1 + 0.5 * Math.log(1 + 1.0 + Math.pow(0.5, 1.0 / 7)), r.factor, 1e-9)
        val work = app.copy(key = app.key.copy(userSerial = 10), profile = ProfileKind.WORK)
        assertNull(UsageAccessScorer().factor(result.copy(app = work), ctx(base, s)))
        assertNull(UsageAccessScorer().factor(result, ctx(base)))
    }
}
