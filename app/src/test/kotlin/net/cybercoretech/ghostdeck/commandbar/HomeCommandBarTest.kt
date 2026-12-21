package net.cybercoretech.ghostdeck.commandbar

import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertTextContains
import net.cybercoretech.ghostdeck.model.HOME_DECK_ID
import net.cybercoretech.ghostdeck.home.DeckSummary
import net.cybercoretech.ghostdeck.home.DeckCallbacks
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.MutableSharedFlow
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.home.FakeIcons
import net.cybercoretech.ghostdeck.home.FakeLauncher
import net.cybercoretech.ghostdeck.home.HomeScreen
import net.cybercoretech.ghostdeck.home.HomeUiState
import net.cybercoretech.ghostdeck.model.AppItem
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.OpenApp
import net.cybercoretech.ghostdeck.model.Page
import net.cybercoretech.ghostdeck.model.Prefs
import net.cybercoretech.ghostdeck.model.SearchSignals
import net.cybercoretech.ghostdeck.model.recordLaunch
import net.cybercoretech.ghostdeck.search.SearchContext
import net.cybercoretech.ghostdeck.search.SearchEngine
import net.cybercoretech.ghostdeck.search.SearchContact
import net.cybercoretech.ghostdeck.search.ContactNumber
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assert
import net.cybercoretech.ghostdeck.model.Placed
import net.cybercoretech.ghostdeck.model.cell
import net.cybercoretech.ghostdeck.testutil.RobolectricMotion
import net.cybercoretech.ghostdeck.ui.theme.ThemeRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(ExperimentalTestApi::class)
class HomeCommandBarTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val launcher = FakeLauncher()
    private val typed = MutableSharedFlow<Char>(extraBufferCapacity = 4)
    private val homePresses = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var settingsOpened = 0
    private var editing by mutableStateOf(false)

    @Before fun animationsOff() = RobolectricMotion.disableAnimations(ctx)

    private val signal = AppKey("org.thoughtcrime.securesms", "Main", 0)
    private val notes = AppKey("com.notes", "Main", 0)
    private val apps = mapOf(
        signal to AppEntry(signal, "Signal", ProfileKind.PERSONAL),
        notes to AppEntry(notes, "Notes", ProfileKind.PERSONAL),
    )

    private val picked = mutableListOf<Triple<String, Int, String>>()
    private var allowed = 0

    private fun deps(context: () -> SearchContext = { SearchContext(0, webSearchAvailable = false) }) = CommandBarDeps(
        engine = SearchEngine().apply { index(apps.values.toList(), emptyList()) },
        context = context,
        run = { a, b -> if (a is OpenApp) launcher.launch(a.app, b); true },
        refreshShortcuts = {},
        onPicked = { q, i, r -> picked += Triple(q, i, r.title) },
        allowContacts = { allowed++ },
    )

    private val switched = mutableListOf<String>()
    private val carDecks = listOf(
        DeckSummary("car", "Car", "🚗", null, false),
        DeckSummary(HOME_DECK_ID, "Home", "🏠", null, false),
    )

    private fun show(prefs: Prefs = Prefs(), commandBar: CommandBarDeps? = null, decks: List<DeckSummary> = emptyList()) {
        val pack = ThemeRepository(ctx).load("ghostdeck")
        val layout = Layout(pages = listOf(Page(listOf(Placed(AppItem("n", notes), cell(0, 0))))))
        rule.setContent {
            HomeScreen(
                decks = DeckCallbacks(onSwitch = { switched += it }),
                state = HomeUiState(layout, apps, emptySet(), editing = editing, prefs = prefs, decks = decks, deckReason = "Home is the default"),
                commandBar = commandBar,
                pack = pack, launcher = launcher, icons = FakeIcons(), homePresses = homePresses,
                onPageChanged = {}, onSwipeUp = {}, onSwipeDown = {},
                onOpenSettings = { settingsOpened++ },
                typedKeys = typed,
            )
        }
    }

    private fun openBar() {
        rule.onNodeWithTag("page-grid").performTouchInput { swipeUp() }
        rule.onNodeWithTag("command-bar").assertIsDisplayed()
    }

    /** Types [text] and waits for the search (off the main thread) to show a first row. */
    private fun type(text: String) {
        rule.onNodeWithTag("command-input").performTextInput(text)
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("command-result-0").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun enter() {
        rule.onNodeWithTag("command-input").performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
    }

    @Test fun swipeUpOpensTheBar() {
        show()
        openBar()
        rule.onAllNodesWithTag("app-drawer").assertCountEquals(0)
    }

    @Test fun runningAnAppLaunchesAndCloses() {
        show()
        openBar()
        type("sig")
        enter()
        assertEquals(listOf(signal), launcher.launched)
        rule.onAllNodesWithTag("command-bar").assertCountEquals(0)
    }

    @Test fun typedKeyOpensTheBarPrefilled() {
        show()
        rule.runOnUiThread { typed.tryEmit('s') }
        rule.waitForIdle()
        rule.onNodeWithTag("command-input").assertTextEquals("s")
    }

    @Test fun typedKeyIgnoredWhileEditing() {
        editing = true
        show()
        rule.runOnUiThread { typed.tryEmit('s') }
        rule.waitForIdle()
        rule.onAllNodesWithTag("command-bar").assertCountEquals(0)
    }

    @Test fun homePressClosesTheBar() {
        show()
        openBar()
        rule.runOnUiThread { homePresses.tryEmit(Unit) }
        rule.waitForIdle()
        rule.onAllNodesWithTag("command-bar").assertCountEquals(0)
    }

    @Test fun noticeRowsKeepTheBarOpen() {
        show()
        openBar()
        type("deck car")
        enter()
        rule.onNodeWithTag("command-bar").assertIsDisplayed()
    }

    @Test fun deckVerbSwitchesFromTheBar() {
        show(decks = carDecks)
        openBar()
        type("deck car")
        rule.onNodeWithTag("command-result-0").assertContentDescriptionContains("Switch to 🚗 Car", substring = true)
        enter()
        assertEquals(listOf("car"), switched)
        rule.onAllNodesWithTag("command-bar").assertCountEquals(0)
    }

    @Test fun whyOpensTheDeckSheet() {
        show(decks = carDecks)
        openBar()
        type("why")
        enter()
        rule.onAllNodesWithTag("command-bar").assertCountEquals(0)
        rule.onNodeWithTag("deck-sheet").assertExists()
        rule.onNodeWithTag("deck-reason", useUnmergedTree = true).assertTextContains("Home is the default")
    }

    @Test fun ghostdeckSettingsRowOpensOurSettings() {
        show()
        openBar()
        type("ghostdeck")
        enter()
        assertEquals(1, settingsOpened)
        rule.onAllNodesWithTag("command-bar").assertCountEquals(0)
    }

    @Test fun appResultMenuOffersWhyThis() {
        show(commandBar = deps())
        openBar()
        type("sig")
        rule.onNodeWithTag("command-result-0").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag("menu-why").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("why-this").assertIsDisplayed()
    }

    @Test fun itemMenuOverTheBarIsOpaque() {
        show(commandBar = deps())
        openBar()
        type("sig")
        rule.onNodeWithTag("command-result-0").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag("menu-opaque", useUnmergedTree = true).assertExists()
    }

    @Test fun homePressClosesWhyThisToo() {
        show(commandBar = deps())
        openBar()
        type("sig")
        rule.onNodeWithTag("command-result-0").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag("menu-why").performClick()
        rule.waitForIdle()
        rule.runOnUiThread { homePresses.tryEmit(Unit) }
        rule.waitForIdle()
        rule.onAllNodesWithTag("why-this").assertCountEquals(0)
        rule.onAllNodesWithTag("command-bar").assertCountEquals(0)
    }

    @Test fun allowContactsRowAsksForAccessAndKeepsTheBar() {
        show(commandBar = deps())
        openBar()
        type("call mom")
        enter()
        assertEquals(1, allowed)
        rule.onNodeWithTag("command-bar").assertIsDisplayed()
    }

    @Test fun pickIsReportedBeforeTheBarCloses() {
        show(commandBar = deps())
        openBar()
        type("sig")
        enter()
        assertEquals(listOf(Triple("sig", 0, "Signal")), picked)
        assertEquals(listOf(signal), launcher.launched)
    }

    @Test fun dockPillOpensTheBarOnlyWhenOn() {
        show(prefs = Prefs(dockSearchPill = true))
        rule.onNodeWithTag("dock-search-pill").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("command-bar").assertIsDisplayed()
    }

    @Test fun noDockPillByDefault() {
        show()
        rule.onAllNodesWithTag("dock-search-pill").assertCountEquals(0)
    }

    @Test fun learningOffHidesRecent() {
        val s = SearchSignals().recordLaunch(signal, 0)
        show(commandBar = deps { SearchContext(0, signals = s, learning = false, webSearchAvailable = false) })
        openBar()
        rule.onAllNodesWithTag("command-recent").assertCountEquals(0)
    }

    @Test fun aGrantRefreshesTheOpenBar() {
        var access = false
        val refreshes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val engine = SearchEngine().apply { index(apps.values.toList(), emptyList()) }
        show(
            commandBar = CommandBarDeps(
                engine = engine,
                context = { SearchContext(0, contactsAccess = access, webSearchAvailable = false) },
                run = { _, _ -> true },
                refreshShortcuts = {},
                refreshes = refreshes,
            ),
        )
        openBar()
        type("call mom")
        assertTrue(firstRowSays("Allow contacts search"))
        engine.indexContacts(listOf(SearchContact(1, "Mom", listOf(ContactNumber("555 0100", "Mobile")))))
        access = true
        rule.runOnUiThread { refreshes.tryEmit(Unit) }
        rule.waitUntil(5_000) { firstRowSays("Call Mom") }
    }

    private fun firstRowSays(start: String) = rule.onAllNodesWithTag("command-result-0").fetchSemanticsNodes()
        .any { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.startsWith(start) } }

    @Test fun theBarPanelFollowsTheTexturesPref() {
        show(prefs = Prefs(textures = "off"))
        openBar()
        rule.onNodeWithTag("command-bar").assert(
            androidx.compose.ui.test.SemanticsMatcher.expectValue(net.cybercoretech.ghostdeck.ui.theme.TextureModeKey, net.cybercoretech.ghostdeck.ui.theme.TextureMode.NONE),
        )
    }

    @Test fun theBarPanelKeepsStaticLinesWhenOn() {
        // These tests run with animations off (reduced motion): "on" still gets static lines, "subtle" gets none.
        show(prefs = Prefs(textures = "on"))
        openBar()
        rule.onNodeWithTag("command-bar").assert(
            androidx.compose.ui.test.SemanticsMatcher("has a texture") { n ->
                n.config.getOrElseNullable(net.cybercoretech.ghostdeck.ui.theme.TextureModeKey) { null }.let { it != null && it != net.cybercoretech.ghostdeck.ui.theme.TextureMode.NONE }
            },
        )
    }

    @Test fun groupsFromDepsShowInTheBar() {
        val entry = apps.values.first()
        val groups = kotlinx.coroutines.flow.MutableStateFlow(listOf(
            net.cybercoretech.ghostdeck.search.AppGroup(
                "social", "Social", net.cybercoretech.ghostdeck.search.GroupKind.PURPOSE,
                listOf(net.cybercoretech.ghostdeck.search.GroupMember(entry, auto = true)),
            ),
        ))
        show(
            commandBar = CommandBarDeps(
                engine = SearchEngine().apply { index(apps.values.toList(), emptyList()) },
                context = { SearchContext(0, webSearchAvailable = false) },
                run = { _, _ -> true },
                refreshShortcuts = {},
                groups = groups,
                usageAccessOn = { true },
            ),
        )
        openBar()
        rule.onNodeWithTag("apps-toggle-groups").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("group-header-social").assertExists()
        rule.runOnUiThread { groups.value = emptyList() }
        rule.waitForIdle()
        rule.onNodeWithTag("group-header-social").assertDoesNotExist()
    }

    @Test fun groupsModeStaysWhenTheBarReopens() {
        // On the tablet GROUPS reset to A-Z every time the bar opened.
        show(commandBar = deps())
        openBar()
        rule.onNodeWithTag("apps-toggle-groups").performClick()
        rule.waitForIdle()
        rule.runOnUiThread { homePresses.tryEmit(Unit) }
        rule.waitForIdle()
        rule.onNodeWithTag("command-bar").assertDoesNotExist()
        openBar()
        rule.onNodeWithTag("apps-toggle-groups").assertIsSelected()
    }

    @Test fun typingClosesWhyThisForAnApp() {
        // On the tablet the sheet stayed up, about the old result, while a new query was typed.
        show(commandBar = deps())
        openBar()
        type("sig")
        rule.onNodeWithTag("command-result-0").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag("menu-why").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("why-this").assertIsDisplayed()
        rule.onNodeWithTag("command-input").performTextInput("n")
        rule.waitForIdle()
        rule.onAllNodesWithTag("why-this").assertCountEquals(0)
    }

    @Test fun typingClosesWhyThisForASetting() {
        show(commandBar = deps())
        openBar()
        type("bluetooth")
        rule.onNodeWithTag("command-result-0").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag("why-this").assertIsDisplayed()
        rule.onNodeWithTag("command-input").performTextInput(" x")
        rule.waitForIdle()
        rule.onAllNodesWithTag("why-this").assertCountEquals(0)
    }
}
