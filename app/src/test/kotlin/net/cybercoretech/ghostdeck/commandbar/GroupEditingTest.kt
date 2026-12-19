package net.cybercoretech.ghostdeck.commandbar

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.data.ConfigStore
import net.cybercoretech.ghostdeck.data.LoadResult
import net.cybercoretech.ghostdeck.home.FakeIcons
import net.cybercoretech.ghostdeck.home.FakeLauncher
import net.cybercoretech.ghostdeck.home.HomeScreen
import net.cybercoretech.ghostdeck.home.HomeUiState
import net.cybercoretech.ghostdeck.model.AppItem
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.AppSignal
import net.cybercoretech.ghostdeck.model.Deck
import net.cybercoretech.ghostdeck.model.GhostdeckConfig
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.Page
import net.cybercoretech.ghostdeck.model.Placed
import net.cybercoretech.ghostdeck.model.SearchSignals
import net.cybercoretech.ghostdeck.model.SmartGroups
import net.cybercoretech.ghostdeck.model.addRule
import net.cybercoretech.ghostdeck.model.cell
import net.cybercoretech.ghostdeck.model.signalKey
import net.cybercoretech.ghostdeck.search.Grouper
import net.cybercoretech.ghostdeck.search.RuleApp
import net.cybercoretech.ghostdeck.search.SearchContext
import net.cybercoretech.ghostdeck.search.SearchEngine
import net.cybercoretech.ghostdeck.testutil.RobolectricMotion
import net.cybercoretech.ghostdeck.ui.theme.ThemeRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(ExperimentalTestApi::class)
class GroupEditingTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val tmp = TemporaryFolder()
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Before fun animationsOff() = RobolectricMotion.disableAnimations(ctx)

    private val signal = AppKey("org.thoughtcrime.securesms", "Main", 0)
    private val notes = AppKey("com.notes", "Main", 0)
    private val chess = AppKey("org.chess", "Main", 0)
    private val apps = mapOf(
        signal to AppEntry(signal, "Signal", ProfileKind.PERSONAL),
        notes to AppEntry(notes, "Notes", ProfileKind.PERSONAL),
        chess to AppEntry(chess, "Chess", ProfileKind.PERSONAL),
    )
    private val caps = mapOf(signal to setOf("messaging"), chess to setOf("games"))
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 18)
    private val now = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private val signals = SearchSignals(apps = mapOf(
        signalKey(chess) to AppSignal((0L until 14L).map { today.minusDays(it).atTime(9, 0).atZone(zone).toInstant().toEpochMilli() }),
    ))

    private var choices by mutableStateOf(SmartGroups())
    private fun regroup() = Grouper.group(apps.values.toList(), caps, choices, signals, false, now, zone)
    private val groups = MutableStateFlow(regroup())

    private fun show(initial: SmartGroups = SmartGroups()) {
        choices = initial
        groups.value = regroup()
        val pack = ThemeRepository(ctx).load("ghostdeck")
        val layout = Layout(pages = listOf(Page(listOf(Placed(AppItem("n", notes), cell(0, 0))))))
        val deps = CommandBarDeps(
            engine = SearchEngine().apply { index(apps.values.toList(), emptyList()) },
            context = { SearchContext(0, webSearchAvailable = false) },
            run = { _, _ -> true },
            refreshShortcuts = {},
            groups = groups,
            ruleCount = { r ->
                apps.values.count { e -> r.matches(RuleApp(e.label, e.key.packageName, Grouper.purposeOf(caps[e.key].orEmpty()), caps[e.key].orEmpty())) }
            },
        )
        rule.setContent {
            HomeScreen(
                state = HomeUiState(layout, apps, emptySet(), groups = choices),
                commandBar = deps,
                pack = pack, launcher = FakeLauncher(), icons = FakeIcons(), homePresses = MutableSharedFlow(),
                onPageChanged = {}, onSwipeUp = {}, onSwipeDown = {},
                onGroupsChange = { f -> choices = f(choices); groups.value = regroup() },
            )
        }
        rule.onNodeWithTag("page-grid").performTouchInput { swipeUp() }
        rule.onNodeWithTag("command-bar").assertIsDisplayed()
        rule.onNodeWithTag("apps-toggle-groups").performClick()
        rule.waitForIdle()
    }

    private fun scrollTo(tag: String) {
        rule.onNodeWithTag("drawer-grid").performScrollToNode(hasTestTag(tag))
    }

    private fun longPress(tag: String) {
        scrollTo(tag)
        rule.onNodeWithTag(tag).performTouchInput { longClick() }
        rule.waitForIdle()
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
    }

    @Test fun moveToGroupPinsAndTheAppMoves() {
        show()
        longPress("group-social-app-org.thoughtcrime.securesms-0")
        rule.onNodeWithTag("menu-group-line").assertTextContains("In Social (auto)")
        tap("menu-move-group")
        tap("group-pick-work")
        assertTrue(signal in choices.overrides.getValue("work").pinned)
        scrollTo("group-work-app-org.thoughtcrime.securesms-0")
        rule.onNodeWithTag("group-work-app-org.thoughtcrime.securesms-0").assertExists()
        rule.onNodeWithTag("group-social-app-org.thoughtcrime.securesms-0").assertDoesNotExist()
    }

    @Test fun removeFromGroupSendsToOther() {
        show()
        longPress("group-social-app-org.thoughtcrime.securesms-0")
        tap("menu-remove-group")
        assertTrue(signal in choices.overrides.getValue("social").excluded)
        scrollTo("group-other-app-org.thoughtcrime.securesms-0")
        rule.onNodeWithTag("group-other-app-org.thoughtcrime.securesms-0").assertExists()
    }

    @Test fun renameShowsTheNewName() {
        show()
        longPress("group-header-social")
        tap("group-menu-rename")
        rule.onNodeWithTag("group-editor-rule").assertDoesNotExist()
        rule.onNodeWithTag("group-editor-name").performTextReplacement("Chat")
        tap("group-editor-save")
        rule.onNodeWithTag("group-header-social").assertTextContains("CHAT · auto")
    }

    @Test fun moveUpReorders() {
        show()
        // Default order: games, social, other. Social moves above games.
        longPress("group-header-social")
        tap("group-menu-up")
        assertEquals(listOf("social", "games", "other"), choices.order)
    }

    @Test fun newGroupFromRuleAppearsWithItsApps() {
        show()
        scrollTo("group-new")
        tap("group-new")
        rule.onNodeWithTag("group-editor-name").performTextInput("Mine")
        rule.onNodeWithTag("group-editor-rule").performTextInput("package^=org.")
        rule.onNodeWithTag("group-editor-preview").assertTextContains("matches 2 apps")
        tap("group-editor-save")
        val id = choices.rules.single().id
        assertEquals("package^=org.", choices.rules.single().rule)
        scrollTo("group-header-$id")
        rule.onNodeWithTag("group-header-$id").assertTextContains("MINE · auto")
        scrollTo("group-$id-app-org.chess-0")
        rule.onNodeWithTag("group-$id-app-org.chess-0").assertExists()
    }

    @Test fun anUntouchedRuleShowsNoError() {
        // On the tablet a fresh editor said "empty rule" in red before anything was typed.
        show()
        scrollTo("group-new")
        tap("group-new")
        rule.onAllNodesWithText("empty rule", substring = true).assertCountEquals(0)
        rule.onNodeWithTag("group-editor-name").performTextInput("Mine")
        rule.onNodeWithTag("group-editor-save").assertIsNotEnabled()
    }

    @Test fun aBrokenRuleShowsItsErrorAndAnEmptyGroup() {
        show()
        scrollTo("group-new")
        tap("group-new")
        rule.onNodeWithTag("group-editor-name").performTextInput("Bad")
        rule.onNodeWithTag("group-editor-rule").performTextInput("label~/(/")
        rule.onNodeWithTag("group-editor-preview").assertTextContains("bad pattern", substring = true)
        rule.onNodeWithTag("group-editor-save").assertIsNotEnabled()
    }

    @Test fun aBrokenRuleFromTheConfigCanBeEdited() {
        show(SmartGroups().addRule("Old", "label~/(/", "r1"))
        rule.onNodeWithTag("group-header-r1").assertTextContains("rule error")
        longPress("group-header-r1")
        tap("group-menu-edit")
        rule.onNodeWithTag("group-editor-rule").performTextReplacement("label=Notes")
        rule.onNodeWithTag("group-editor-save").assertIsEnabled()
        tap("group-editor-save")
        assertEquals("label=Notes", choices.rules.single().rule)
        rule.onNodeWithTag("group-r1-app-com.notes-0").assertExists()
    }

    @Test fun deleteRuleGroupAsksThenRemoves() {
        show(SmartGroups().addRule("Mine", "label=Notes", "r1"))
        longPress("group-header-r1")
        tap("group-menu-delete")
        assertEquals(1, choices.rules.size)
        rule.onNodeWithText("Delete Mine?").assertExists()
        tap("group-menu-delete-confirm")
        assertTrue(choices.rules.isEmpty())
        rule.onNodeWithTag("group-header-r1").assertDoesNotExist()
    }

    @Test fun purposeGroupsOfferNoEditOrDelete() {
        show()
        longPress("group-header-social")
        rule.onNodeWithTag("group-menu-edit").assertDoesNotExist()
        rule.onNodeWithTag("group-menu-delete").assertDoesNotExist()
        rule.onNodeWithTag("group-menu-home").assertExists()
    }

    @Test fun usageGroupsOfferNoRemove() {
        show()
        scrollTo("group-header-by-use")
        tap("group-header-by-use")
        longPress("group-daily-app-org.chess-0")
        rule.onNodeWithTag("menu-group-line").assertTextContains("In Daily (auto)")
        rule.onNodeWithTag("menu-remove-group").assertDoesNotExist()
        rule.onNodeWithTag("menu-move-group").assertExists()
    }

    @Test fun overridesSurviveAReload() {
        show()
        longPress("group-social-app-org.thoughtcrime.securesms-0")
        tap("menu-move-group")
        tap("group-pick-work")
        val store = ConfigStore(tmp.newFolder())
        val cfg = GhostdeckConfig(decks = listOf(Deck("d", "D", "h", null, Layout())), activeDeckId = "d", groups = choices)
        store.save(cfg)
        val loaded = (store.load() as LoadResult.Loaded).config
        assertEquals(choices, loaded.groups)
    }
}
