package net.cybercoretech.ghostdeck.data

import java.io.File
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.SearchSignals
import net.cybercoretech.ghostdeck.model.mergeUsage
import net.cybercoretech.ghostdeck.model.recordCorrection
import net.cybercoretech.ghostdeck.model.recordLaunch
import net.cybercoretech.ghostdeck.model.recordQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SignalsStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun store() = SignalsStore(File(tmp.root, "signals"), clock = { 42L })

    @Test fun roundTrip() {
        val s = SearchSignals().recordLaunch(AppKey("com.a", "Main", 0), now = 7)
        store().save(s)
        assertEquals(s, store().load())
    }

    @Test fun missingFileLoadsEmpty() {
        assertEquals(SearchSignals(), store().load())
    }

    @Test fun corruptSignalsFileLoadsEmptyAndMovesAside() {
        val st = store()
        st.file.parentFile.mkdirs()
        st.file.writeText("{not json")
        assertEquals(SearchSignals(), st.load())
        assertFalse(st.file.exists())
        assertTrue(st.file.parentFile.listFiles()!!.any { it.name.startsWith("search-signals.corrupt-") })
    }

    @Test fun unknownSchemaLoadsEmpty() {
        val st = store()
        st.file.parentFile.mkdirs()
        st.file.writeText("""{"schema":2,"apps":{}}""")
        assertEquals(SearchSignals(), st.load())
    }

    @Test fun clearDeletesTheFile() {
        val st = store()
        st.save(SearchSignals().recordLaunch(AppKey("com.a", "Main", 0), now = 1))
        st.clear()
        assertFalse(st.file.exists())
        assertEquals(SearchSignals(), st.load())
    }

    @Test fun m3aSignalsFileKeepsItsLaunches() {
        val st = store()
        st.file.parentFile.mkdirs()
        st.file.writeText("""{"schema":1,"apps":{"p/c/0":{"launches":[1,2]}}}""")
        val s = st.load()
        assertEquals(listOf(1L, 2L), s.apps.getValue("p/c/0").launches)
        assertTrue(s.corrections.isEmpty() && s.queries.isEmpty() && s.usage.isEmpty())
        assertTrue(st.file.parentFile.listFiles()!!.none { it.name.startsWith("search-signals.corrupt") })
    }

    @Test fun newFieldsRoundTrip() {
        val s = SearchSignals()
            .recordCorrection("s", "app:x", 3)
            .recordQuery("maps")
            .mergeUsage(mapOf("p" to listOf(4L)), 4L)
        store().save(s)
        assertEquals(s, store().load())
    }
}
