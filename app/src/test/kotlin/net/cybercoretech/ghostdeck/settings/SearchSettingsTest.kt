package net.cybercoretech.ghostdeck.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import net.cybercoretech.ghostdeck.model.Correction
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.Prefs
import net.cybercoretech.ghostdeck.search.DayPart
import net.cybercoretech.ghostdeck.search.KnownApp
import net.cybercoretech.ghostdeck.search.SearchKnowledge
import net.cybercoretech.ghostdeck.testutil.RobolectricMotion
import net.cybercoretech.ghostdeck.ui.theme.ThemeRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SearchSettingsTest {
    @get:Rule val rule = createComposeRule()
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    private var prefs by mutableStateOf(Prefs())
    private var contactsGranted = false
    private var usageGranted = false
    private var contactsRequested = 0
    private var usageOpened = 0
    private var historyCleared = 0
    private var forgot = 0
    private val removed = mutableListOf<Correction>()
    private val correction = Correction("sig", "app:org.signal/Main/0", listOf(1L))
    private val knowledge = SearchKnowledge(
        byDayPart = mapOf(DayPart.MORNING to listOf(KnownApp("k", "Signal", 3.0))),
        frecent = listOf(KnownApp("k", "Signal", 2.5)),
        corrections = listOf(correction),
        queries = listOf("maps"),
        usagePackages = 4,
        targetLabels = mapOf("app:org.signal/Main/0" to "Signal"),
    )

    @Before fun setUp() = RobolectricMotion.disableAnimations(ctx)

    private fun show() {
        val themes = ThemeRepository(ctx)
        rule.setContent {
            SettingsScreen(
                pack = themes.load(prefs.themePack), themes = themes.available(), iconPacks = emptyList(),
                prefs = prefs, layout = Layout(), apps = emptyMap(), versionName = "1", notificationAccessGranted = false,
                labsUnlock = LabsUnlock { 0L },
                onPrefs = { f -> prefs = f(prefs) }, onGrid = {}, onDockSlots = {}, onUnhide = {}, onOpenNotificationAccess = {},
                onWallpaper = {}, onLabsUnlocked = {}, onExportDiagnostics = {}, onClose = {},
                contactsGranted = contactsGranted, usageAccessGranted = usageGranted, searchKnowledge = knowledge,
                onRequestContacts = { contactsRequested++ }, onOpenUsageAccess = { usageOpened++ },
                onClearSearchHistory = { historyCleared++ }, onRemoveCorrection = { removed += it }, onForgetSearch = { forgot++ },
            )
        }
    }

    private fun click(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo().performClick()
        rule.waitForIdle()
    }

    @Test fun searchSectionTogglesWriteThePrefs() {
        show()
        rule.onNodeWithTag("section-search & suggestions").performScrollTo().assertIsDisplayed()
        click("setting-search-learning")
        assertFalse(prefs.searchLearning)
        click("setting-search-history")
        assertTrue(prefs.searchKeepHistory)
        click("setting-dock-pill")
        assertTrue(prefs.dockSearchPill)
    }

    @Test fun keepHistoryOffClearsHistory() {
        prefs = Prefs(searchKeepHistory = true)
        show()
        click("setting-search-history")
        assertFalse(prefs.searchKeepHistory)
        assertEquals(1, historyCleared)
        click("search-clear-history")
        assertEquals(2, historyCleared)
    }

    @Test fun searchContactsAsksWhenNotGranted() {
        show()
        click("setting-search-contacts")
        assertEquals(1, contactsRequested)
        assertFalse(prefs.searchContacts)
    }

    @Test fun searchContactsOnWhenGranted() {
        contactsGranted = true
        show()
        click("setting-search-contacts")
        assertEquals(0, contactsRequested)
        assertTrue(prefs.searchContacts)
        click("setting-search-contacts")
        assertFalse(prefs.searchContacts)
    }

    @Test fun usageAccessOpensTheSystemScreenWhenNotGranted() {
        show()
        click("setting-search-usage")
        assertTrue(prefs.searchUsageAccess)
        assertEquals(1, usageOpened)
        rule.onNodeWithText("Not allowed yet", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun usageAccessOnButNotAllowedCanBeSwitchedOff() {
        // On the tablet the switch could never be turned off while Usage Access was not allowed.
        prefs = prefs.copy(searchUsageAccess = true)
        show()
        click("setting-search-usage")
        assertFalse(prefs.searchUsageAccess)
        assertEquals(0, usageOpened)
    }

    @Test fun usageAccessOnButNotAllowedHasAnOpenButton() {
        prefs = prefs.copy(searchUsageAccess = true)
        show()
        click("setting-search-usage-open")
        assertTrue(prefs.searchUsageAccess)
        assertEquals(1, usageOpened)
    }

    @Test fun usageAccessOpenButtonOnlyWhileNotAllowed() {
        usageGranted = true
        prefs = prefs.copy(searchUsageAccess = true)
        show()
        rule.onNodeWithTag("setting-search-usage-open").assertDoesNotExist()
    }

    @Test fun whatGhostdeckKnowsListsAndRemovesCorrections() {
        show()
        click("search-knows")
        rule.onNodeWithText("Usage Access data for 4 apps", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("maps", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("\"sig\" → Signal").performScrollTo().assertIsDisplayed()
        click("remove-correction-0")
        assertEquals(listOf(correction), removed)
    }

    @Test fun resetNeedsASecondTap() {
        show()
        click("search-knows")
        click("search-reset")
        assertEquals(0, forgot)
        click("search-reset")
        assertEquals(1, forgot)
    }
}
