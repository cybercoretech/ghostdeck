package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.OpenApp
import net.cybercoretech.ghostdeck.model.OpenShortcut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchEngineTest {
    private val ctx = SearchContext(nowMillis = 0)
    private fun app(label: String, pkg: String = "com.${label.lowercase().filter { it.isLetter() }}", user: Long = 0,
                    profile: ProfileKind = ProfileKind.PERSONAL) = AppEntry(AppKey(pkg, "$pkg.Main", user), label, profile)

    private val signal = app("Signal")
    private val maps = app("Google Maps")
    private val spotify = app("Spotify")

    private fun engine(apps: List<AppEntry>, shortcuts: List<SearchShortcut> = emptyList(), scorers: List<ResultScorer> = emptyList()) =
        SearchEngine(scorers).apply { index(apps, shortcuts) }

    @Test fun findsAppsByPrefixInitialsAndTypo() {
        val e = engine(listOf(signal, maps, spotify))
        val first = e.search("sig", ctx).first()
        assertEquals("Signal", first.title)
        assertEquals(ResultKind.APP, first.kind)
        assertEquals(OpenApp(signal.key), first.action)
        assertEquals("Google Maps", e.search("gm", ctx).first().title)
        assertEquals("Spotify", e.search("spotfiy", ctx).first().title)
    }

    @Test fun selfAppRanksBelowItsSettings() {
        val self = app("Ghostdeck", pkg = "net.cybercoretech.ghostdeck")
        val e = SearchEngine().apply { index(listOf(self, signal), emptyList(), selfPackage = self.key.packageName) }
        val kinds = e.search("ghostdeck", ctx).map { it.kind }
        assertTrue(kinds.toString(), kinds.indexOf(ResultKind.SETTING) in 0 until kinds.indexOf(ResultKind.APP))
    }

    @Test fun selfAppStaysBelowSettingsWhenUsed() {
        // On the tablet: x0.50 for self, then "used 2x recently" x2.08 put the app back above its settings.
        val self = app("Ghostdeck", pkg = "net.cybercoretech.ghostdeck")
        val usage = ResultScorer { r, _ -> if (r.kind == ResultKind.APP) Reason("frecency", "used 2× recently", 2.08) else null }
        val e = SearchEngine(listOf(usage)).apply { index(listOf(self, signal), emptyList(), selfPackage = self.key.packageName) }
        val results = e.search("ghostdeck", ctx)
        val kinds = results.map { it.kind }
        assertTrue(kinds.toString(), kinds.indexOf(ResultKind.SETTING) in 0 until kinds.indexOf(ResultKind.APP))
        assertTrue(results.first { it.kind == ResultKind.APP }.reasons.none { it.label == "frecency" })
    }

    @Test fun packageSegmentsAreAliases() {
        val camera = app("Camera", pkg = "com.google.android.GoogleCamera")
        assertEquals("Camera", engine(listOf(camera, signal)).search("googlecamera", ctx).first().title)
    }

    @Test fun shortcutsAreFoundAndLabelledWithTheirApp() {
        val e = engine(listOf(signal), listOf(SearchShortcut(signal.key.packageName, "compose", "New message", 0)))
        val r = e.search("new mes", ctx).first { it.kind == ResultKind.SHORTCUT }
        assertEquals("Signal", r.subtitle)
        assertEquals(OpenShortcut(signal.key.packageName, "compose", 0, "New message"), r.action)
    }

    @Test fun hiddenAndUnavailableAppsAndTheirShortcutsStayOut() {
        val hiddenApp = app("Secret Diary")
        val e = engine(listOf(signal), listOf(SearchShortcut(hiddenApp.key.packageName, "new", "New entry", 0)))
        assertTrue(e.search("secret", ctx).none { it.kind == ResultKind.APP || it.kind == ResultKind.SHORTCUT })
        assertTrue(e.search("new entry", ctx).none { it.kind == ResultKind.SHORTCUT })
        // A shortcut of the same package in another profile does not ride on the personal app.
        val other = engine(listOf(signal), listOf(SearchShortcut(signal.key.packageName, "c", "Compose", 10)))
        assertTrue(other.search("compose", ctx).none { it.kind == ResultKind.SHORTCUT })
    }

    @Test fun profilesAreSaidInTheSubtitle() {
        val personal = app("Gmail")
        val work = app("Gmail", user = 10, profile = ProfileKind.WORK)
        val results = engine(listOf(personal, work)).search("gmail", ctx).filter { it.kind == ResultKind.APP }
        assertEquals(2, results.size)
        assertEquals("Work", results.single { it.app == work }.subtitle)
        assertEquals(null, results.single { it.app == personal }.subtitle)
    }

    @Test fun scorersMultiplyAndExplain() {
        val spot = app("Spot")
        val spotted = app("Spotted")
        val boost = ResultScorer { r, _ -> if (r.app == spotted) Reason("test", "", 2.0) else null }
        val e = engine(listOf(spot, spotted), scorers = listOf(boost))
        val boosted = e.search("spot", ctx)
        assertEquals("Spotted", boosted.first().title)
        assertTrue(boosted.first().reasons.any { it.label == "test" })
        assertEquals("Spot", e.search("spot", ctx.copy(learning = false)).first().title)
    }

    @Test fun resultsAreCapped() {
        val many = (1..40).map { app("A app $it", pkg = "com.a$it") }
        assertEquals(MAX_RESULTS, engine(many).search("a", ctx).size)
    }

    @Test fun weakSubsequenceMatchesDropWhenAStrongMatchExists() {
        val messaging = app("Messaging", pkg = "a.b.one")
        val sig = app("Signal", pkg = "a.b.two")
        fun apps(e: SearchEngine) = e.search("sig", ctx.copy(webSearchAvailable = false)).filter { it.kind == ResultKind.APP }.map { it.title }
        assertEquals(listOf("Signal"), apps(engine(listOf(sig, messaging))))
        assertEquals(listOf("Messaging"), apps(engine(listOf(messaging))))
    }

    @Test fun typosDropWhenAStrongMatchExists() {
        // "spotfiy" is a transposition of Spotify (TYPO) and a prefix of "Spotfiy Radio" (strong).
        val e = engine(listOf(app("Spotify", pkg = "a.b.one"), app("Spotfiy Radio", pkg = "a.b.two")))
        assertEquals(listOf("Spotfiy Radio"), e.search("spotfiy", ctx.copy(webSearchAvailable = false)).map { it.title })
        assertEquals(listOf("Spotify"), engine(listOf(app("Spotify", pkg = "a.b.one"))).search("spotfiy", ctx.copy(webSearchAvailable = false)).map { it.title })
    }

    @Test fun learningOffIgnoresEveryScorer() {
        val boost = ResultScorer { r, _ -> if (r.title == "Spotify") Reason("test", "", 10.0) else null }
        val e = engine(listOf(signal, spotify), scorers = listOf(boost))
        val off = e.search("s", ctx.copy(learning = false, webSearchAvailable = false)).filter { it.kind == ResultKind.APP }
        assertEquals(listOf("Signal", "Spotify"), off.map { it.title })
        assertTrue(off.all { r -> r.reasons.all { it.label == "match" } })
    }
}
