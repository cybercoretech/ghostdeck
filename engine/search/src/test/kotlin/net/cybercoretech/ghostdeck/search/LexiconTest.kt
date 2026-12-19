package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.Lexicon
import net.cybercoretech.ghostdeck.model.LexiconEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LexiconTest {
    private val ctx = SearchContext(nowMillis = 0, webSearchAvailable = false)
    private fun app(label: String, pkg: String) = AppEntry(AppKey(pkg, "$pkg.Main", 0), label, ProfileKind.PERSONAL)
    private val cam = app("Open Camera", "net.sourceforge.opencamera")
    private val photos = app("Photos", "x.y.pics")
    private val notes = app("Notes", "x.y.jot")
    private val lexicon = Lexicon(entries = listOf(
        LexiconEntry("camera", listOf("photo", "selfie")),
        LexiconEntry("gallery", listOf("album")),
    ))
    private val caps = mapOf(cam.key to setOf("camera"), photos.key to setOf("gallery"))

    private fun engine(apps: List<AppEntry> = listOf(cam, photos, notes), capabilities: Map<AppKey, Set<String>> = caps) =
        SearchEngine().apply { index(apps, emptyList(), lexicon, capabilities) }

    @Test fun synonymFindsTheCapableApp() {
        val rows = engine().search("selfie", ctx)
        assertEquals(listOf("Open Camera"), rows.map { it.title })
        assertEquals(ResultKind.APP, rows[0].kind)
        assertTrue(rows[0].reasons.any { it.label == "lexicon" && it.detail == "\"selfie\" means camera" })
    }

    @Test fun prefixOfASynonymMatches() {
        assertTrue(engine().search("pho", ctx).any { it.title == "Open Camera" })
    }

    @Test fun twoLettersDoNotUseTheLexicon() {
        assertTrue(engine().search("se", ctx).none { r -> r.reasons.any { it.label == "lexicon" } })
    }

    @Test fun ownLabelBeatsLexicon() {
        val rows = engine().search("photo", ctx)
        assertEquals("Photos", rows.first().title)
        assertTrue(rows.any { it.title == "Open Camera" })
    }

    @Test fun appsWithoutTheCapabilityStayOut() {
        assertTrue(engine().search("selfie", ctx).none { it.title == "Notes" })
    }

    @Test fun unindexedAppsNeverMatch() {
        assertTrue(engine(apps = listOf(photos, notes)).search("selfie", ctx).isEmpty())
    }
}
