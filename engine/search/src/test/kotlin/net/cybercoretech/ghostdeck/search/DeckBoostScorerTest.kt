package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.OpenApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckBoostScorerTest {
    private fun app(label: String, pkg: String) = AppEntry(AppKey(pkg, "$pkg.Main", 0), label, ProfileKind.PERSONAL)
    private val maps = app("Maps", "com.maps")
    private val mail = app("Mail", "com.mail")
    private fun row(e: AppEntry) = SearchResult("app:${e.key}", e.label, null, ResultKind.APP, OpenApp(e.key), e, 1.0, emptyList())
    private val ctx = SearchContext(nowMillis = 0, activeDeckName = "Car", boosted = setOf(maps.key))

    @Test fun boostsOnlyBoostedApps() {
        assertEquals(1.5, DeckBoostScorer().factor(row(maps), ctx)!!.factor, 0.0)
        assertNull(DeckBoostScorer().factor(row(mail), ctx))
    }

    @Test fun reasonNamesTheDeck() {
        assertEquals("Boosted in Car deck", DeckBoostScorer().factor(row(maps), ctx)!!.detail)
    }

    @Test fun boostedAppRanksFirst() {
        val e = SearchEngine(listOf(DeckBoostScorer())).apply { index(listOf(mail, maps), emptyList()) }
        assertEquals("Maps", e.search("ma", ctx).first().title)
    }

    @Test fun selfRowStaysExempt() {
        val self = app("Ghostdeck", "net.cybercoretech.ghostdeck")
        val e = SearchEngine(listOf(DeckBoostScorer())).apply { index(listOf(self), emptyList(), selfPackage = self.key.packageName) }
        val r = e.search("ghostdeck", ctx.copy(boosted = setOf(self.key))).first { it.kind == ResultKind.APP }
        assertTrue(r.reasons.none { it.label == "deck" })
    }
}
