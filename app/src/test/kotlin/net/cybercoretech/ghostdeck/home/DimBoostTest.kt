package net.cybercoretech.ghostdeck.home

import android.content.Context
import android.graphics.Rect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.emptyFlow
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.commandbar.CommandBar
import net.cybercoretech.ghostdeck.commandbar.CommandBarState
import net.cybercoretech.ghostdeck.model.AppItem
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.BadgeStyle
import net.cybercoretech.ghostdeck.model.FolderItem
import net.cybercoretech.ghostdeck.model.GridSize
import net.cybercoretech.ghostdeck.model.HOME_DECK_ID
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.Page
import net.cybercoretech.ghostdeck.model.Placed
import net.cybercoretech.ghostdeck.model.cell
import net.cybercoretech.ghostdeck.search.AppGroup
import net.cybercoretech.ghostdeck.search.GroupKind
import net.cybercoretech.ghostdeck.search.GroupMember
import net.cybercoretech.ghostdeck.search.SearchContext
import net.cybercoretech.ghostdeck.search.SearchEngine
import net.cybercoretech.ghostdeck.search.SearchResult
import net.cybercoretech.ghostdeck.testutil.RobolectricMotion
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckTheme
import net.cybercoretech.ghostdeck.ui.theme.ThemeRepository
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DimBoostTest {
    @get:Rule val rule = createComposeRule()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val launcher = FakeLauncher()
    private fun key(n: String) = AppKey("com.$n", "com.$n.Main", 0)
    private val maps = key("maps")
    private val apps = listOf("maps", "notes").associate { key(it) to AppEntry(key(it), it.replaceFirstChar(Char::uppercase), ProfileKind.PERSONAL) }
    private val layout = Layout(
        pages = listOf(
            Page(
                listOf(
                    Placed(AppItem("a", maps), cell(0, 0)),
                    Placed(FolderItem("f", "Tools", listOf(AppItem("n", key("notes")))), cell(1, 0)),
                ),
            ),
        ),
    )
    private val decks = listOf(DeckSummary("car", "Car", "🚗", null, false), DeckSummary(HOME_DECK_ID, "Home", "🏠", null, false))
    private var state by mutableStateOf(HomeUiState(layout, apps, emptySet(), decks = decks, activeDeckId = "car"))

    @Before fun animationsOff() = RobolectricMotion.disableAnimations(ctx)

    private val isDimmed = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Dimmed")

    private fun show() {
        val pack = ThemeRepository(ctx).load("ghostdeck")
        rule.setContent {
            HomeScreen(
                state = state, pack = pack, launcher = launcher, icons = FakeIcons(), homePresses = emptyFlow(),
                onPageChanged = {}, onSwipeUp = {}, onSwipeDown = {},
                decks = DeckCallbacks(
                    onToggleDim = { k -> state = state.copy(dimmed = if (k in state.dimmed) state.dimmed - k else state.dimmed + k) },
                    onToggleBoost = { k -> state = state.copy(boosted = if (k in state.boosted) state.boosted - k else state.boosted + k) },
                ),
            )
        }
        rule.waitForIdle()
    }

    private fun menuOn(tag: String) {
        rule.onNodeWithTag(tag).performTouchInput { longClick() }
        rule.waitForIdle()
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
    }

    @Test fun dimRowDimsTheHomeTile() {
        show()
        menuOn("item-a")
        rule.onNodeWithTag("menu-dim").assertTextEquals("Dim in Car")
        tap("menu-dim")
        assertEquals(setOf(maps), state.dimmed)
        rule.onNodeWithTag("item-a").assert(isDimmed)
    }

    @Test fun dimmedAppStillLaunches() {
        state = state.copy(dimmed = setOf(maps))
        show()
        tap("item-a")
        assertEquals(listOf(maps), launcher.launched)
    }

    @Test fun undimRestores() {
        state = state.copy(dimmed = setOf(maps))
        show()
        menuOn("item-a")
        rule.onNodeWithTag("menu-dim").assertTextEquals("Undim")
        tap("menu-dim")
        assertEquals(emptySet<AppKey>(), state.dimmed)
        rule.onNodeWithTag("item-a").assert(!isDimmed)
    }

    @Test fun boostRowTogglesAndLabelFollows() {
        show()
        menuOn("item-a")
        rule.onNodeWithTag("menu-boost").assertTextEquals("Boost in search")
        tap("menu-boost")
        assertEquals(setOf(maps), state.boosted)
        menuOn("item-a")
        rule.onNodeWithTag("menu-boost").assertTextEquals("Remove boost")
    }

    @Test fun rowsAbsentForFoldersAndWidgets() {
        show()
        menuOn("item-f")
        rule.onNodeWithTag("item-menu").assertExists()
        rule.onAllNodesWithTag("menu-dim").assertCountEquals(0)
        rule.onAllNodesWithTag("menu-boost").assertCountEquals(0)
    }

    @Test fun dimmedShowsInAppsViewAndGroups() {
        val entries = apps.values.toList()
        val engine = SearchEngine().apply { index(entries, emptyList()) }
        val env = TileEnv(
            apps = apps, unavailableUsers = emptySet(), profiles = emptyMap(), swipeMarks = false,
            badges = emptyMap(), badgeStyle = BadgeStyle.OFF, launcher = FakeLauncher(), icons = FakeIcons(), openFolder = {}, showShortcuts = {},
            dimmed = setOf(maps),
        )
        val groups = listOf(AppGroup("travel", "Travel", GroupKind.PURPOSE, entries.map { GroupMember(it, auto = true) }))
        rule.setContent {
            GhostdeckTheme(ThemeRepository(ctx).load("ghostdeck")) {
                val scope = rememberCoroutineScope()
                val bar = remember { CommandBarState({ q -> engine.search(q, SearchContext(0, webSearchAvailable = false)) }, scope) }
                CommandBar(
                    bar, entries, emptySet(), emptyList(), env, GridSize(),
                    onRun = { _: SearchResult, _: Int, _: Rect? -> }, onLongPressApp = {}, onClose = {}, groups = groups,
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("drawer-app-com.maps-0").assert(isDimmed)
        rule.onNodeWithTag("drawer-app-com.notes-0").assert(!isDimmed)
        tap("apps-toggle-groups")
        rule.onAllNodesWithTag("group-travel-app-com.maps-0").assertCountEquals(1)
        rule.onNodeWithTag("group-travel-app-com.maps-0").assert(isDimmed)
    }
}
