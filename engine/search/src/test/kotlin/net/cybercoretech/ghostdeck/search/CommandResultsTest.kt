package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.CopyText
import net.cybercoretech.ghostdeck.model.OpenSettings
import net.cybercoretech.ghostdeck.model.SetAlarm
import net.cybercoretech.ghostdeck.model.SetTimer
import net.cybercoretech.ghostdeck.model.SettingsTarget
import net.cybercoretech.ghostdeck.model.WebSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandResultsTest {
    private val ctx = SearchContext(nowMillis = 0)
    private fun app(label: String) = AppEntry(AppKey("com.${label.lowercase().filter { it.isLetter() }}", "Main", 0), label, ProfileKind.PERSONAL)
    private val engine = SearchEngine().apply { index(listOf(app("Signal"), app("Timer Pro")), emptyList()) }
    private fun search(s: String, c: SearchContext = ctx) = engine.search(s, c)

    @Test fun expressionGivesACalcRowFirst() {
        val r = search("14*23")[0]
        assertEquals(ResultKind.CALC, r.kind)
        assertEquals("= 322", r.title)
        assertEquals(CopyText("322"), r.action)
    }

    @Test fun unitsGiveAUnitRow() {
        val r = search("5 mi in km")[0]
        assertEquals(ResultKind.UNIT, r.kind)
        assertEquals("8.04672 km", r.title)
        assertEquals(CopyText("8.04672"), r.action)
    }

    @Test fun timerAndAlarmRows() {
        val t = search("timer 10m")[0]
        assertEquals(SetTimer(600), t.action)
        assertEquals("Timer 10 min", t.title)
        val a = search("alarm 6:30")[0]
        assertEquals(SetAlarm(6, 30), a.action)
        assertEquals("Alarm 06:30", a.title)
    }

    @Test fun settingsByKeyword() {
        assertTrue(search("bluet").any { it.kind == ResultKind.SETTING && it.action == OpenSettings(SettingsTarget.BLUETOOTH) })
    }

    @Test fun webRowIsLastAndOptional() {
        val r = search("ramen")
        assertEquals(ResultKind.WEB, r.last().kind)
        assertEquals(WebSearch("ramen"), r.last().action)
        assertTrue(search("ramen", ctx.copy(webSearchAvailable = false)).none { it.kind == ResultKind.WEB })
        assertTrue(search("   ").none { it.kind == ResultKind.WEB })
    }

    @Test fun questionMarkIsOnlyWeb() {
        val r = search("?ramen")
        assertEquals(1, r.size)
        assertEquals(WebSearch("ramen"), r.single().action)
    }

    @Test fun reservedVerbsShowANotice() {
        val r = search("deck car")
        assertEquals(1, r.size)
        assertEquals(ResultKind.NOTICE, r.single().kind)
        assertTrue(r.single().title.contains("M4"))
        assertEquals(null, r.single().action)
    }

    @Test fun appsStillShowUnderACommand() {
        val r = search("timer 10m")
        assertEquals(ResultKind.TIMER, r[0].kind)
        assertTrue(r.drop(1).any { it.title == "Timer Pro" })
    }

    @Test fun webRowSurvivesTheCap() {
        val many = SearchEngine().apply { index((1..40).map { app("Ramen $it") }, emptyList()) }
        val r = many.search("ramen", ctx)
        assertEquals(MAX_RESULTS, r.size)
        assertEquals(ResultKind.WEB, r.last().kind)
    }
}
