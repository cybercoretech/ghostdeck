package net.cybercoretech.ghostdeck.commandbar

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import net.cybercoretech.ghostdeck.data.SignalsStore
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.OpenApp
import net.cybercoretech.ghostdeck.model.SearchSignals
import net.cybercoretech.ghostdeck.model.recordLaunch
import net.cybercoretech.ghostdeck.search.ResultKind
import net.cybercoretech.ghostdeck.search.SearchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SignalsRecorderTest {
    @get:Rule val tmp = TemporaryFolder()
    private val key = AppKey("org.signal", "org.signal.Main", 0)
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private fun store() = SignalsStore(File(tmp.root, "signals"))
    private fun recorder(learning: Boolean = true, keepHistory: Boolean = false, store: SignalsStore = store()) =
        SignalsRecorder(store, Dispatchers.Unconfined, scope, clock = { 1_000L }, learning = { learning }, keepHistory = { keepHistory })
    private fun row(kind: ResultKind, id: String = "app:org.signal/org.signal.Main/0") =
        SearchResult(id, "Signal", null, kind, OpenApp(key), null, 1.0, emptyList())

    @Test fun learningOffRecordsNothing() {
        val seeded = SearchSignals().recordLaunch(key, 5)
        store().save(seeded)
        val r = recorder(learning = false, keepHistory = true)
        r.record(key)
        r.recordPick("Sig", 2, row(ResultKind.APP))
        assertEquals(seeded, r.signals.value)
        assertEquals(seeded, store().load())
    }

    @Test fun pickBelowTheTopRecordsACorrection() {
        val r = recorder()
        r.recordPick("  Sig ", 1, row(ResultKind.APP))
        assertEquals(listOf("sig" to "app:org.signal/org.signal.Main/0"), r.signals.value.corrections.map { it.query to it.target })
        assertEquals(r.signals.value, store().load())
    }

    @Test fun topPickRecordsNoCorrection() {
        val r = recorder()
        r.recordPick("sig", 0, row(ResultKind.APP))
        assertTrue(r.signals.value.corrections.isEmpty())
    }

    @Test fun contactPicksRecordNoCorrection() {
        val r = recorder(keepHistory = true)
        listOf(ResultKind.CONTACT, ResultKind.CALL, ResultKind.SMS).forEach { r.recordPick("mom", 1, row(it, id = "contact:1:0")) }
        assertTrue(r.signals.value.corrections.isEmpty())
        r.recordPick("sett", 1, row(ResultKind.SETTING, id = "setting:WIFI_PANEL"))
        r.recordPick("new", 1, row(ResultKind.SHORTCUT, id = "shortcut:x"))
        assertEquals(2, r.signals.value.corrections.size)
    }

    /** "Searches for people are never kept" (Settings): free text that ran a person's row is not kept either. */
    @Test fun searchesThatRanAPersonAreNeverKept() {
        val r = recorder(keepHistory = true)
        listOf(ResultKind.CONTACT, ResultKind.CALL, ResultKind.SMS).forEach { r.recordPick("mom", 0, row(it, id = "contact:1:0")) }
        assertTrue(r.signals.value.queries.isEmpty())
    }

    @Test fun queriesAreKeptOnlyWithKeepHistory() {
        val off = recorder()
        off.recordPick("maps", 0, row(ResultKind.APP))
        assertTrue(off.signals.value.queries.isEmpty())
        val on = recorder(keepHistory = true)
        on.recordPick("maps", 0, row(ResultKind.APP))
        on.recordPick("call mom", 0, row(ResultKind.CALL))
        assertEquals(listOf("maps"), on.signals.value.queries)
    }

    @Test fun forgetEverythingDeletesTheFile() {
        val st = store()
        val r = recorder(store = st)
        r.record(key)
        assertTrue(st.file.exists())
        r.forgetEverything()
        assertFalse(st.file.exists())
        assertEquals(SearchSignals(), r.signals.value)
    }

    @Test fun usageMergeDropAndCorrectionRemoval() {
        val r = recorder(keepHistory = true)
        r.mergeUsage(mapOf("p" to listOf(1_000L)))
        assertEquals(listOf(1_000L), r.signals.value.usage.getValue("p").days)
        r.dropUsage()
        assertTrue(r.signals.value.usage.isEmpty())
        r.recordPick("sig", 1, row(ResultKind.APP))
        r.removeCorrection("sig", "app:org.signal/org.signal.Main/0")
        assertTrue(r.signals.value.corrections.isEmpty())
        r.clearQueries()
        assertTrue(r.signals.value.queries.isEmpty())
        assertEquals(r.signals.value, store().load())
    }
}
