package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.search.ParsedQuery.Alarm
import net.cybercoretech.ghostdeck.search.ParsedQuery.Calc
import net.cybercoretech.ghostdeck.search.ParsedQuery.FreeText
import net.cybercoretech.ghostdeck.search.ParsedQuery.Reserved
import net.cybercoretech.ghostdeck.search.ParsedQuery.Timer
import net.cybercoretech.ghostdeck.search.ParsedQuery.Web
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueryParserTest {
    private fun parse(s: String) = QueryParser.parse(s)
    private fun seconds(s: String) = (parse(s) as Timer).seconds
    private fun hm(s: String) = (parse(s) as Alarm).let { it.hour to it.minute }

    @Test fun timers() {
        assertEquals(600, seconds("timer 10m"))
        assertEquals(5400, seconds("timer 1h30m"))
        assertEquals(90, seconds("timer 90s"))
        assertEquals(600, seconds("timer 10"))
        assertEquals(600, seconds("Timer 10 min"))
        assertEquals(FreeText("timer"), parse("timer"))
        assertEquals(FreeText("timer 0"), parse("timer 0"))
    }

    @Test fun alarms() {
        assertEquals(6 to 30, hm("alarm 6:30"))
        assertEquals(18 to 5, hm("alarm 18:05"))
        assertEquals(18 to 30, hm("alarm 6:30pm"))
        assertEquals(0 to 0, hm("alarm 12am"))
        assertEquals(12 to 0, hm("alarm 12pm"))
        assertEquals(FreeText("alarm 25:00"), parse("alarm 25:00"))
        assertEquals(FreeText("alarm 6:61"), parse("alarm 6:61"))
    }

    @Test fun webAndCalc() {
        assertEquals(Web("best ramen"), parse("?best ramen"))
        assertEquals(FreeText("?"), parse("?"))
        assertEquals(Calc("2+2"), parse("= 2+2"))
    }

    @Test fun reservedVerbs() {
        assertEquals(Reserved("deck", "M4"), parse("deck car"))
        assertEquals(Reserved("pin", "M4"), parse("pin gym 1h"))
        assertEquals(Reserved("unpin", "M4"), parse("unpin"))
        assertEquals(Reserved("why", "M4"), parse("why"))
    }

    @Test fun appsVerb() {
        assertEquals(ParsedQuery.AppsView, parse("apps"))
        assertEquals(ParsedQuery.AppsView, parse(" Apps "))
    }

    @Test fun everythingElseIsFreeText() {
        assertEquals(FreeText("Signal"), parse("  Signal "))
        assertEquals(FreeText("pinball"), parse("pinball"))
    }

    @Test fun hints() {
        assertEquals("er ", QueryParser.hint("tim"))
        assertEquals("arm ", QueryParser.hint("al"))
        assertNull(QueryParser.hint("a"))
        assertNull(QueryParser.hint("de"))
        assertNull(QueryParser.hint("timer 5"))
        assertNull(QueryParser.hint(""))
        assertNull(QueryParser.hint("timer"))
    }

    @Test fun callAndTextParse() {
        assertEquals(ParsedQuery.Call("Mom", "call Mom"), QueryParser.parse("call Mom"))
        assertEquals(ParsedQuery.Text("mom I'm late", "text mom I'm late"), QueryParser.parse("text mom I'm late"))
        assertEquals(ParsedQuery.FreeText("call"), QueryParser.parse("call"))
        assertEquals(ParsedQuery.FreeText("text"), QueryParser.parse("text "))
    }

    @Test fun wakeMeAtIsAnAlarm() {
        val p = QueryParser.parse("wake me at 7:15") as ParsedQuery.Alarm
        assertEquals(7 to 15, p.hour to p.minute)
    }

    @Test fun remindMeInIsALabelledTimer() {
        val p = QueryParser.parse("remind me in 10m to Call Bob") as ParsedQuery.Timer
        assertEquals(600, p.seconds)
        assertEquals("Call Bob", p.label)
        assertEquals(null, (QueryParser.parse("remind me in 5m") as ParsedQuery.Timer).label)
    }

    @Test fun timerForParses() {
        assertEquals(90, (QueryParser.parse("timer for 90s") as ParsedQuery.Timer).seconds)
    }

    @Test fun phraseHints() {
        assertEquals("ll ", QueryParser.hint("ca"))
        assertEquals("ind me in ", QueryParser.hint("rem"))
        assertEquals("e me at ", QueryParser.hint("wak"))
        assertEquals("xt ", QueryParser.hint("te"))
        assertNull(QueryParser.hint("t"))
    }
}
