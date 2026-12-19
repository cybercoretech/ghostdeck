package net.cybercoretech.ghostdeck.commandbar

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import net.cybercoretech.ghostdeck.search.Reason
import androidx.test.core.app.ApplicationProvider
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.Prefs
import net.cybercoretech.ghostdeck.search.SearchContext
import net.cybercoretech.ghostdeck.search.SearchEngine
import net.cybercoretech.ghostdeck.search.SearchResult
import net.cybercoretech.ghostdeck.search.whyLines
import net.cybercoretech.ghostdeck.settings.SettingsScreen
import net.cybercoretech.ghostdeck.settings.LabsUnlock
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckTheme
import net.cybercoretech.ghostdeck.ui.theme.LocalMotionPolicy
import net.cybercoretech.ghostdeck.ui.theme.MotionPolicy
import net.cybercoretech.ghostdeck.ui.theme.ThemeRepository
import net.cybercoretech.ghostdeck.ui.theme.streamDelayMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TerminalStreamTest {
    @get:Rule val rule = createComposeRule()
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    private class Policy(override val reduceMotion: Boolean, override val powerSave: Boolean = false) : MotionPolicy

    private fun result(): SearchResult {
        val key = AppKey("org.signal", "Main", 0)
        val engine = SearchEngine().apply { index(listOf(AppEntry(key, "Signal", ProfileKind.PERSONAL)), emptyList()) }
        val r = engine.search("sig", SearchContext(0, webSearchAvailable = false)).first()
        // Two more ranking reasons, so there are enough lines to watch them stream.
        return r.copy(reasons = r.reasons + Reason("recent", "used recently", 1.2) + Reason("time", "often used now", 1.1))
    }

    private fun show(r: SearchResult, policy: MotionPolicy) = rule.setContent {
        GhostdeckTheme(ThemeRepository(ctx).load("ghostdeck")) {
            CompositionLocalProvider(LocalMotionPolicy provides policy) { WhyThisSheet(r) {} }
        }
    }

    private fun shownLines(n: Int) = (0 until n).count { i ->
        rule.onAllNodes(androidx.compose.ui.test.hasTestTag("why-line-$i"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    @Test fun linesStreamInWithMotionOn() {
        val r = result()
        val n = whyLines(r).size
        assertTrue("needs at least 3 lines, has $n", n >= 3)
        rule.mainClock.autoAdvance = false
        show(r, Policy(reduceMotion = false))
        rule.mainClock.advanceTimeByFrame()
        assertEquals(1, shownLines(n))
        rule.mainClock.advanceTimeBy(streamDelayMs(n) * 2)
        assertEquals(3, shownLines(n))
    }

    @Test fun reduceMotionShowsAllAtOnce() {
        val r = result()
        val n = whyLines(r).size
        rule.mainClock.autoAdvance = false
        show(r, Policy(reduceMotion = true))
        rule.mainClock.advanceTimeByFrame()
        assertEquals(n, shownLines(n))
    }

    @Test fun powerSaveShowsAllAtOnce() {
        val r = result()
        val n = whyLines(r).size
        rule.mainClock.autoAdvance = false
        show(r, Policy(reduceMotion = false, powerSave = true))
        rule.mainClock.advanceTimeByFrame()
        assertEquals(n, shownLines(n))
    }

    @Test fun texturesRowCyclesThePref() {
        var prefs by mutableStateOf(Prefs())
        val themes = ThemeRepository(ctx)
        rule.setContent {
            SettingsScreen(
                pack = themes.load(prefs.themePack), themes = themes.available(), iconPacks = emptyList(),
                prefs = prefs, layout = Layout(), apps = emptyMap(), versionName = "1", notificationAccessGranted = false,
                labsUnlock = LabsUnlock { 0L }, onPrefs = { f -> prefs = f(prefs) }, onGrid = {}, onDockSlots = {},
                onUnhide = {}, onOpenNotificationAccess = {}, onWallpaper = {}, onLabsUnlocked = {},
                onExportDiagnostics = {}, onClose = {},
            )
        }
        assertEquals("subtle", prefs.textures)
        val seen = mutableListOf<String>()
        repeat(3) {
            rule.onNodeWithTag("settings-textures").performScrollTo().performClick()
            rule.waitForIdle()
            seen += prefs.textures
        }
        assertEquals(listOf("off", "on", "subtle"), seen)
    }
}
