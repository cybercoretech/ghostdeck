package net.cybercoretech.ghostdeck.search

import java.time.ZoneOffset
import java.util.Locale
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.CopyText
import net.cybercoretech.ghostdeck.model.SearchSignals
import net.cybercoretech.ghostdeck.model.recordCorrection
import net.cybercoretech.ghostdeck.model.recordLaunch
import net.cybercoretech.ghostdeck.model.recordQuery
import net.cybercoretech.ghostdeck.model.signalKey
import org.junit.Assert.assertEquals
import org.junit.Test

class ExplainTest {
    private val hour = 3_600_000L
    private val base = 100L * 24 * hour
    private val a = AppKey("com.a", "com.a.Main", 0)
    private val b = AppKey("com.b", "com.b.Main", 0)

    private val signalRow = SearchResult(
        "app:x", "Signal", null, ResultKind.APP, null, null, 2.27,
        listOf(Reason("match", "prefix on \"Signal\"", 0.95), Reason("frecency", "used 3× recently", 2.39)),
    )

    @Test fun whyLinesReadInOrder() {
        assertEquals(listOf("Match: prefix on \"Signal\" · 0.95", "Used 3× recently · ×2.39", "Score 2.27"), whyLines(signalRow))
    }

    @Test fun commandRowsSayWhatCommand() {
        val calc = SearchResult("calc:1", "= 2", null, ResultKind.CALC, CopyText("2"), null, 2.0, listOf(Reason("command", "calculator", 2.0)))
        assertEquals(listOf("Command: calculator", "Score 2.00"), whyLines(calc))
    }

    @Test fun whyLinesIgnoreTheLocale() {
        val old = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("Match: prefix on \"Signal\" · 0.95", whyLines(signalRow).first())
        } finally {
            Locale.setDefault(old)
        }
    }

    @Test fun knowledgeGroupsByDayPart() {
        var s = SearchSignals()
        repeat(3) { s = s.recordLaunch(a, base + 8 * hour + it) }
        repeat(2) { s = s.recordLaunch(b, base + 19 * hour + it) }
        val k = searchKnowledge(s, mapOf(signalKey(a) to "Alpha", signalKey(b) to "Beta"), base + 20 * hour, ZoneOffset.UTC)
        assertEquals(listOf(KnownApp(signalKey(a), "Alpha", 3.0)), k.byDayPart[DayPart.MORNING])
        assertEquals(listOf(KnownApp(signalKey(b), "Beta", 2.0)), k.byDayPart[DayPart.EVENING])
        assertEquals(emptyList<KnownApp>(), k.byDayPart[DayPart.NIGHT].orEmpty())
        assertEquals(listOf("Alpha", "Beta"), k.frecent.map { it.label })
    }

    @Test fun knowledgeSkipsUninstalledApps() {
        val s = SearchSignals().recordLaunch(a, base).recordLaunch(b, base)
        val k = searchKnowledge(s, mapOf(signalKey(a) to "Alpha"), base, ZoneOffset.UTC)
        assertEquals(listOf("Alpha"), k.frecent.map { it.label })
        assertEquals(listOf("Alpha"), k.byDayPart.values.flatten().map { it.label })
    }

    @Test fun knowledgeListsCorrectionsHeaviestFirstAndQueriesNewestFirst() {
        val s = SearchSignals()
            .recordCorrection("x", "app:1", base - 40L * 24 * hour)
            .recordCorrection("y", "app:2", base)
            .recordQuery("one").recordQuery("two")
        val k = searchKnowledge(s, emptyMap(), base, ZoneOffset.UTC)
        assertEquals(listOf("y", "x"), k.corrections.map { it.query })
        assertEquals(listOf("two", "one"), k.queries)
    }

    /** The page shows names, never ids: "sig" → Signal, not org.thoughtcrime.securesms. */
    @Test fun correctionTargetsReadAsNames() {
        val s = SearchSignals()
            .recordCorrection("al", "app:${signalKey(a)}", base)
            .recordCorrection("deck", "setting:GHOSTDECK", base)
            .recordCorrection("cut", "shortcut:com.a/compose/0", base)
            .recordCorrection("gone", "app:com.gone/Main/0", base)
        val k = searchKnowledge(s, mapOf(signalKey(a) to "Alpha"), base, ZoneOffset.UTC)
        assertEquals("Alpha", k.targetLabels["app:${signalKey(a)}"])
        assertEquals("Ghostdeck settings", k.targetLabels["setting:GHOSTDECK"])
        assertEquals("Alpha shortcut", k.targetLabels["shortcut:com.a/compose/0"])
        assertEquals("com.gone", k.targetLabels["app:com.gone/Main/0"])
    }
}
