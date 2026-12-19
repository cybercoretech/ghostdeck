package net.cybercoretech.ghostdeck.home

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.AppItem
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.BadgeStyle
import net.cybercoretech.ghostdeck.model.Cell
import net.cybercoretech.ghostdeck.model.Dock
import net.cybercoretech.ghostdeck.model.FolderItem
import net.cybercoretech.ghostdeck.model.ItemAction
import net.cybercoretech.ghostdeck.model.LaunchApp
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.Page
import net.cybercoretech.ghostdeck.model.Placed
import net.cybercoretech.ghostdeck.model.Prefs
import net.cybercoretech.ghostdeck.model.cell
import net.cybercoretech.ghostdeck.testutil.RobolectricMotion
import net.cybercoretech.ghostdeck.ui.theme.ThemeRepository
import androidx.compose.ui.test.performTextReplacement
import kotlinx.coroutines.flow.MutableStateFlow
import net.cybercoretech.ghostdeck.model.AppWidgetItem
import net.cybercoretech.ghostdeck.model.LayoutResult
import net.cybercoretech.ghostdeck.model.Purpose
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.TileKind
import net.cybercoretech.ghostdeck.model.WidgetVisibility
import net.cybercoretech.ghostdeck.model.findItem
import net.cybercoretech.ghostdeck.model.place
import net.cybercoretech.ghostdeck.testutil.FakeTileSources
import net.cybercoretech.ghostdeck.testutil.FakeWidgetSource
import net.cybercoretech.ghostdeck.testutil.TestSignals
import net.cybercoretech.ghostdeck.widgets.Relevance
import net.cybercoretech.ghostdeck.widgets.RelevanceSource
import net.cybercoretech.ghostdeck.widgets.WidgetRegistry
import net.cybercoretech.ghostdeck.widgets.StackRenderer
import net.cybercoretech.ghostdeck.model.StackItem
import net.cybercoretech.ghostdeck.widgets.buildWidgetRegistry
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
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
class HomeScreenTest {
    @get:Rule val rule = createComposeRule()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val launcher = FakeLauncher()
    private var swipedUp = 0
    private var swipedDown = 0

    private fun key(n: String, user: Long = 0) = AppKey("com.$n", "com.$n.Main", user)
    private fun apps(vararg k: AppKey) = k.associateWith { AppEntry(it, it.packageName.removePrefix("com.").replaceFirstChar(Char::uppercase), ProfileKind.PERSONAL) }

    @Before fun animationsOff() = RobolectricMotion.disableAnimations(ctx)

    private fun show(
        layout: Layout,
        apps: Map<AppKey, AppEntry>,
        unavailable: Set<Long> = emptySet(),
        prefs: Prefs = Prefs(),
        badges: Map<String, Int> = emptyMap(),
        profiles: Map<Long, ProfileKind> = (apps.keys.map { it.userSerial } + unavailable).associateWith { ProfileKind.PERSONAL },
        onLayoutChange: ((Layout) -> Layout) -> Unit = {},
        fontScale: Float = 1f,
    ) {
        val pack = ThemeRepository(ctx).load(prefs.themePack)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                HomeScreen(
                    state = HomeUiState(layout, apps, unavailable, badges = badges, prefs = prefs, profiles = profiles),
                    pack = pack,
                    launcher = launcher,
                    icons = FakeIcons(),
                    homePresses = emptyFlow(),
                    onPageChanged = {},
                    onSwipeUp = { swipedUp++ },
                    onSwipeDown = { swipedDown++ },
                    onLayoutChange = onLayoutChange,
                )
            }
        }
    }

    private fun page(vararg p: Placed) = Layout(pages = listOf(Page(p.toList())))

    @Test fun noPackageNameLabelsBeforeFirstSnapshot() {
        // Right after an install the tablet showed "vending", "authenticator2" until the catalog arrived.
        val maps = key("maps")
        show(page(Placed(AppItem("maps", maps), cell(0, 0))), apps = emptyMap(), profiles = emptyMap())
        rule.onAllNodesWithText("maps", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun rendersAppAtCell() {
        val maps = key("maps")
        show(page(Placed(AppItem("maps", maps), cell(2, 3))), apps(maps))
        rule.onNodeWithText("Maps").assertIsDisplayed()
        val grid = rule.onNodeWithTag("page-grid").getBoundsInRoot()
        val item = rule.onNodeWithTag("item-maps").getBoundsInRoot()
        val cellW = grid.width / 5
        val cellH = grid.height / 6
        assertEquals((grid.left + cellW * 2).value, item.left.value, 0.6f)
        assertEquals((grid.top + cellH * 3).value, item.top.value, 0.6f)
    }

    @Test fun tapLaunches() {
        val maps = key("maps")
        show(page(Placed(AppItem("maps", maps), cell(0, 0))), apps(maps))
        rule.onNodeWithText("Maps").performClick()
        assertEquals(listOf(maps), launcher.launched)
    }

    @Test fun pausedWorkItemsRenderDimmed() {
        val vault = key("vault", user = 10)
        val layout = Layout(
            pages = listOf(Page(listOf(Placed(AppItem("home-v", vault), cell(0, 0))))),
            dock = Dock(listOf(AppItem("dock-v", vault), null, null)),
        )
        show(layout, apps(vault), unavailable = setOf(10L), profiles = mapOf(0L to ProfileKind.PERSONAL, 10L to ProfileKind.WORK))
        rule.onNodeWithText("Vault").assertIsDisplayed().assertIsNotEnabled()
        rule.onNodeWithTag("item-home-v").performClick()
        rule.onNodeWithTag("item-dock-v").assertIsNotEnabled().performClick()
        assertTrue(launcher.launched.isEmpty())
    }

    @Test fun lockedPrivateItemsAreNotRendered() {
        val vault = key("vault", user = 11)
        val bank = key("bank", user = 11)
        val maps = key("maps")
        val folder = FolderItem("f", "Mixed", listOf(AppItem("fm", maps), AppItem("fb", bank)))
        val layout = Layout(
            pages = listOf(Page(listOf(Placed(AppItem("home-v", vault), cell(0, 0)), Placed(folder, cell(1, 0))))),
            dock = Dock(listOf(AppItem("dock-v", vault), null, null)),
        )
        val entries = apps(maps) + listOf(vault, bank).associateWith {
            AppEntry(it, it.packageName.removePrefix("com.").replaceFirstChar(Char::uppercase), ProfileKind.PRIVATE)
        }
        show(layout, entries, unavailable = setOf(11L), profiles = mapOf(0L to ProfileKind.PERSONAL, 11L to ProfileKind.PRIVATE))
        rule.onAllNodesWithText("Vault").assertCountEquals(0)
        rule.onAllNodesWithTag("item-home-v").assertCountEquals(0)
        rule.onAllNodesWithTag("item-dock-v").assertCountEquals(0)
        // Folders keep their other children but never show the private one.
        rule.onNodeWithText("Mixed").performClick()
        rule.onNodeWithText("Maps").assertIsDisplayed()
        rule.onAllNodesWithText("Bank").assertCountEquals(0)
        rule.onAllNodesWithTag("item-fb").assertCountEquals(0)
    }

    @Test fun itemsRenderNormallyBeforeFirstSnapshot() {
        val maps = key("maps")
        show(page(Placed(AppItem("maps", maps), cell(0, 0))), apps = emptyMap(), profiles = emptyMap())
        rule.onNodeWithTag("item-maps").assertIsEnabled().performClick()
        assertEquals(listOf(maps), launcher.launched)
    }

    @Test fun folderTapOpensSheetWithChildren() {
        val a = key("alpha"); val b = key("beta")
        val folder = FolderItem("f", "Stuff", listOf(AppItem("a", a), AppItem("b", b)))
        show(page(Placed(folder, cell(0, 0))), apps(a, b))
        rule.onNodeWithText("Stuff").performClick()
        rule.onNodeWithTag("folder-sheet").assertIsDisplayed()
        rule.onNodeWithText("Alpha").assertIsDisplayed()
        rule.onNodeWithText("Beta").assertIsDisplayed()
        rule.onNodeWithText("Beta").performClick()
        assertEquals(listOf(b), launcher.launched)
    }

    @Test fun folderChildLongPressOpensTheChildMenuNotTheHomeMenu() {
        val a = key("alpha"); val b = key("beta"); val h = key("home")
        val folder = FolderItem("f", "Stuff", listOf(AppItem("a", a), AppItem("b", b)))
        // A home tile sits under the centred sheet: if the root gesture handled the press it would resolve an item.
        val layout = page(Placed(folder, cell(0, 0)), Placed(AppItem("h", h), cell(2, 3)))
        show(layout, apps(a, b, h))
        rule.onNodeWithText("Stuff").performClick()
        rule.onNodeWithTag("item-a").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(800)
        rule.onNodeWithTag("item-a").performTouchInput { up() }
        rule.onAllNodesWithTag("item-menu").assertCountEquals(0)
        rule.onNodeWithTag("folder-child-menu").assertIsDisplayed()
        rule.onNodeWithTag("folder-move-out-a").assertIsDisplayed()
    }

    @Test fun folderSheetMovesAChildOut() {
        val a = key("alpha"); val b = key("beta")
        val folder = FolderItem("f", "Stuff", listOf(AppItem("a", a), AppItem("b", b)))
        val layout = page(Placed(folder, cell(0, 0)))
        val changes = mutableListOf<(Layout) -> Layout>()
        show(layout, apps(a, b), onLayoutChange = { changes += it })
        rule.onNodeWithText("Stuff").performClick()
        // Down / advance / up in separate injections: each performTouchInput flushes its events, so the
        // clock moves between them and the long press opens the child menu.
        rule.onNodeWithTag("item-a").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(800)
        rule.onNodeWithTag("item-a").performTouchInput { up() }
        // Activated through its click semantics: a touch click right after a long press is not dispatched by the harness.
        rule.onNodeWithTag("folder-move-out-a").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals("one layout transform", 1, changes.size)
        val after = changes.fold(layout) { l, f -> f(l) }
        assertEquals(listOf("b"), (after.findItem("f") as FolderItem).children.map { it.id })
        assertTrue("alpha is placed on the page", after.pages.any { p -> p.placed.any { it.item.id == "a" } })
        rule.onNodeWithTag("folder-sheet").assertIsDisplayed()
    }

    @Test fun halfOffsetItemRendersBetweenCells() {
        val a = key("alpha"); val b = key("beta")
        show(page(Placed(AppItem("a", a), cell(0, 0)), Placed(AppItem("b", b), Cell(1, 0))), apps(a, b))
        val grid = rule.onNodeWithTag("page-grid").getBoundsInRoot()
        val ax = rule.onNodeWithTag("item-a").getBoundsInRoot().left
        val bx = rule.onNodeWithTag("item-b").getBoundsInRoot().left
        assertEquals((grid.width / 5 / 2).value, (bx - ax).value, 0.6f)
    }

    @Test fun iconSwipeUpRunsSwipeAction() {
        val a = key("alpha"); val b = key("beta"); val c = key("gamma")
        val withAction: ItemAction = LaunchApp(b)
        show(
            page(Placed(AppItem("a", a, swipeUp = withAction), cell(0, 0)), Placed(AppItem("c", c), cell(2, 0))),
            apps(a, b, c),
        )
        rule.onNodeWithTag("item-a").performTouchInput { swipeUp() }
        assertEquals(listOf(b), launcher.launched)
        assertTrue("the swipe did not also tap the icon", a !in launcher.launched)
        assertEquals("handled by the icon, not the page", 0, swipedUp)

        rule.onNodeWithTag("item-c").performTouchInput { swipeUp() }
        assertEquals("no swipe action: nothing launched", listOf(b), launcher.launched)
        assertEquals("the page gets the swipe", 1, swipedUp)
    }

    @Test fun swipeDownOnIconWithSwipeActionOpensShade() {
        val a = key("alpha"); val b = key("beta")
        show(page(Placed(AppItem("a", a, swipeUp = LaunchApp(b)), cell(0, 0))), apps(a, b))
        rule.onNodeWithTag("item-a").performTouchInput { swipeDown() }
        assertEquals("the page gets the downward swipe", 1, swipedDown)
        assertTrue("the icon's swipe-up action did not run", launcher.launched.isEmpty())
        assertEquals(0, swipedUp)
    }

    @Test fun loadIssueShowsBannerAndDismissClears() {
        var state by mutableStateOf(HomeUiState(Layout(), emptyMap(), emptySet(), loadIssue = "Your layout file couldn't be read. The old file was kept as config.corrupt-1.json."))
        val pack = ThemeRepository(ctx).load("ghostdeck")
        rule.setContent {
            HomeScreen(
                state = state, pack = pack, launcher = launcher, icons = FakeIcons(), homePresses = emptyFlow(),
                onPageChanged = {}, onSwipeUp = {}, onSwipeDown = {},
                onDismissIssue = { state = state.copy(loadIssue = null) },
            )
        }
        rule.onNodeWithTag("load-issue-banner").assertIsDisplayed()
        rule.onNodeWithText("config.corrupt-1.json", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("load-issue-dismiss").performClick()
        rule.onAllNodesWithTag("load-issue-banner").assertCountEquals(0)
    }

    @Test fun swipeMarkShownOnlyWhenEnabled() {
        val a = key("alpha"); val b = key("beta")
        val layout = page(Placed(AppItem("a", a, swipeUp = LaunchApp(b)), cell(0, 0)))
        show(layout, apps(a, b), prefs = Prefs(swipeMarks = true))
        rule.onNodeWithTag("swipe-mark-a", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun swipeMarkHiddenWhenDisabled() {
        val a = key("alpha"); val b = key("beta")
        val layout = page(Placed(AppItem("a", a, swipeUp = LaunchApp(b)), cell(0, 0)))
        show(layout, apps(a, b), prefs = Prefs(swipeMarks = false))
        rule.onNodeWithText("Alpha").assertIsDisplayed()
        rule.onAllNodesWithTag("swipe-mark-a", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun dotShownWhenCountPositive() {
        val a = key("a")
        show(Layout(pages = listOf(Page(listOf(Placed(AppItem("ia", a), cell(2, 3)))))), apps(a), prefs = Prefs(badgeStyle = BadgeStyle.DOT), badges = mapOf("com.a/0" to 3))
        rule.onNodeWithTag("badge-ia", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun noDotWithoutCount() {
        val a = key("a")
        show(Layout(pages = listOf(Page(listOf(Placed(AppItem("ia", a), cell(2, 3)))))), apps(a), prefs = Prefs(badgeStyle = BadgeStyle.DOT), badges = mapOf("com.a/10" to 3))
        rule.onAllNodesWithTag("badge-ia", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun badgedIconAnnouncesNotifications() {
        val a = key("a"); val b = key("b")
        val layout = Layout(pages = listOf(Page(listOf(Placed(AppItem("ia", a), cell(0, 0)), Placed(AppItem("ib", b), cell(1, 0))))))
        show(layout, apps(a, b), prefs = Prefs(badgeStyle = BadgeStyle.DOT), badges = mapOf("com.a/0" to 3))
        rule.onNodeWithContentDescription("A, has notifications").assertIsDisplayed()
        // An icon without a badge keeps announcing just its label.
        rule.onAllNodesWithContentDescription("B, has notifications").assertCountEquals(0)
        rule.onNodeWithText("B").assertIsDisplayed()
    }

    @Test fun numericBadgeShowsTheCount() {
        val a = key("a")
        show(page(Placed(AppItem("ia", a), cell(2, 3))), apps(a), prefs = Prefs(badgeStyle = BadgeStyle.NUMERIC), badges = mapOf("com.a/0" to 3))
        rule.onNodeWithTag("badge-ia", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("badge-count-ia", useUnmergedTree = true).assertTextEquals("3")
        rule.onNodeWithContentDescription("A, 3 notifications").assertIsDisplayed()
    }

    @Test fun numericBadgeCapsAt99Plus() {
        val a = key("a")
        show(page(Placed(AppItem("ia", a), cell(2, 3))), apps(a), prefs = Prefs(badgeStyle = BadgeStyle.NUMERIC), badges = mapOf("com.a/0" to 150))
        rule.onNodeWithTag("badge-count-ia", useUnmergedTree = true).assertTextEquals("99+")
    }

    @Test fun dotStyleDrawsNoNumber() {
        val a = key("a")
        show(page(Placed(AppItem("ia", a), cell(2, 3))), apps(a), prefs = Prefs(badgeStyle = BadgeStyle.DOT), badges = mapOf("com.a/0" to 3))
        rule.onNodeWithTag("badge-ia", useUnmergedTree = true).assertIsDisplayed()
        rule.onAllNodesWithTag("badge-count-ia", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun noBadgeWhenStyleIsOff() {
        val a = key("a")
        show(page(Placed(AppItem("ia", a), cell(2, 3))), apps(a), prefs = Prefs(badgeStyle = BadgeStyle.OFF), badges = mapOf("com.a/0" to 3))
        rule.onAllNodesWithTag("badge-ia", useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithTag("badge-count-ia", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun folderBadgeSumsItsVisibleChildren() {
        val a = key("alpha"); val b = key("beta"); val v = key("vault", user = 11)
        val folder = FolderItem("f", "Stuff", listOf(AppItem("fa", a), AppItem("fb", b), AppItem("fv", v)))
        val entries = apps(a, b) + (v to AppEntry(v, "Vault", ProfileKind.PRIVATE))
        show(
            page(Placed(folder, cell(0, 0))), entries, unavailable = setOf(11L), prefs = Prefs(badgeStyle = BadgeStyle.NUMERIC),
            badges = mapOf("com.alpha/0" to 2, "com.beta/0" to 4, "com.vault/11" to 7),
            profiles = mapOf(0L to ProfileKind.PERSONAL, 11L to ProfileKind.PRIVATE),
        )
        // The private child is locked away, so its 7 never reach the folder's pill.
        rule.onNodeWithTag("badge-count-f", useUnmergedTree = true).assertTextEquals("6")
    }

    @Test fun numericBadgeFitsAtDoubleFontScale() {
        val a = key("a")
        show(
            page(Placed(AppItem("ia", a), cell(2, 3))), apps(a),
            prefs = Prefs(badgeStyle = BadgeStyle.NUMERIC), badges = mapOf("com.a/0" to 123), fontScale = 2f,
        )
        val tile = rule.onNodeWithTag("item-ia").getBoundsInRoot()
        val pill = rule.onNodeWithTag("badge-ia", useUnmergedTree = true).getBoundsInRoot()
        val text = rule.onNodeWithTag("badge-count-ia", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("pill $pill stays inside $tile", pill.left >= tile.left && pill.top >= tile.top && pill.right <= tile.right && pill.bottom <= tile.bottom)
        assertTrue("text $text stays inside $pill", text.left >= pill.left && text.top >= pill.top && text.right <= pill.right && text.bottom <= pill.bottom)
    }

    private fun showWithHomePresses(initial: HomeUiState, presses: MutableSharedFlow<Unit>, pages: MutableList<Int>, onDone: () -> Unit): (HomeUiState) -> Unit {
        var state by mutableStateOf(initial)
        val pack = ThemeRepository(ctx).load("ghostdeck")
        rule.setContent {
            HomeScreen(
                state = state, pack = pack, launcher = launcher, icons = FakeIcons(), homePresses = presses,
                onPageChanged = { pages += it }, onSwipeUp = {}, onSwipeDown = {},
                onEmptyLongPress = { state = state.copy(editing = true) },
                onDoneEditing = { onDone(); state = state.copy(editing = false) },
            )
        }
        return { state = it }
    }

    @Test fun homePressExitsEditMode() {
        val a = key("alpha")
        val presses = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        var done = 0
        val initial = HomeUiState(page(Placed(AppItem("a", a), cell(0, 0))), apps(a), emptySet())
        val set = showWithHomePresses(initial, presses, mutableListOf()) { done++ }
        // Edit mode starts after HomeScreen entered composition, as it does on a real long-press.
        set(initial.copy(editing = true))
        rule.waitForIdle()
        presses.tryEmit(Unit)
        rule.waitForIdle()
        assertEquals(1, done)
    }

    @Test fun homePressScrollsToFirstPage() {
        val a = key("alpha"); val b = key("beta")
        val layout = Layout(pages = listOf(Page(listOf(Placed(AppItem("a", a), cell(0, 0)))), Page(listOf(Placed(AppItem("b", b), cell(0, 0))))))
        val presses = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val pages = mutableListOf<Int>()
        showWithHomePresses(HomeUiState(layout, apps(a, b), emptySet(), currentPage = 1), presses, pages) {}
        rule.onNodeWithText("Beta").assertIsDisplayed()
        presses.tryEmit(Unit)
        rule.waitForIdle()
        rule.onNodeWithText("Alpha").assertIsDisplayed()
        assertEquals(0, pages.last())
    }

    // ---- Lane B minors ----

    private fun setContentWith(
        state: () -> HomeUiState,
        pack: () -> net.cybercoretech.ghostdeck.theme.ThemePack = { ThemeRepository(ctx).load("ghostdeck") },
        icons: FakeIcons = FakeIcons(),
        wallpaperOffsets: WallpaperOffsets? = null,
        onTileComposed: ((String) -> Unit)? = null,
    ) {
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(net.cybercoretech.ghostdeck.ui.theme.LocalMotionProbe provides true) {
                HomeScreen(
                    state = state(), pack = pack(), launcher = launcher, icons = icons, homePresses = emptyFlow(),
                    onPageChanged = {}, onSwipeUp = { swipedUp++ }, onSwipeDown = { swipedDown++ },
                    wallpaperOffsets = wallpaperOffsets, onTileComposed = onTileComposed,
                )
            }
        }
    }

    private fun twoPageLayout(a: AppKey, b: AppKey, dock: Dock = Dock(listOf(null, null, null))) = Layout(
        pages = listOf(Page(listOf(Placed(AppItem("a", a), cell(0, 0)))), Page(listOf(Placed(AppItem("b", b), cell(0, 0))))),
        dock = dock,
    )

    private fun materialized(tag: String) =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config[net.cybercoretech.ghostdeck.ui.theme.MaterializedProgressKey]

    @Test fun itemDoesNotReMaterializeWhenPageIsRevisited() {
        // Motion on (the class default is off) and a paused clock, so a re-materializing tile would be caught mid-fade.
        android.provider.Settings.Global.putFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val a = key("alpha"); val b = key("beta")
        rule.mainClock.autoAdvance = false
        val layout = twoPageLayout(a, b)
        setContentWith({ HomeUiState(layout, apps(a, b), emptySet()) })
        rule.mainClock.advanceTimeBy(2_000)
        assertEquals(1f, materialized("item-a"), 0f)

        rule.onNodeWithTag("page-grid").performTouchInput { swipeLeft() }
        rule.mainClock.advanceTimeBy(2_000)
        rule.onNodeWithTag("item-b").assertIsDisplayed()
        rule.onNodeWithTag("page-grid").performTouchInput { swipeRight() }
        // The page-0 tile is composed again at the first frame of the swipe back: it must already be settled.
        var frames = 0
        while (rule.onAllNodesWithTag("item-a").fetchSemanticsNodes().isEmpty() && frames++ < 60) rule.mainClock.advanceTimeByFrame()
        assertEquals(1f, materialized("item-a"), 0f)
    }

    @Test fun reorderKeepsTileStateWithItem() {
        val a = key("alpha"); val b = key("beta")
        val icons = FakeIcons()
        var layout by mutableStateOf(page(Placed(AppItem("a", a), cell(0, 0)), Placed(AppItem("b", b), cell(1, 0))))
        setContentWith({ HomeUiState(layout, apps(a, b), emptySet()) }, icons = icons)
        rule.waitUntil(5_000) { icons.requests.map { it.first }.toSet() == setOf(a, b) }
        rule.waitForIdle()
        val before = icons.requests.size
        // Same items, swapped order: with item keys each tile keeps its icon; by slot, both would ask again.
        layout = page(Placed(AppItem("b", b), cell(1, 0)), Placed(AppItem("a", a), cell(0, 0)))
        rule.waitForIdle()
        Thread.sleep(200)
        rule.waitForIdle()
        assertEquals("no icon was requested again", before, icons.requests.size)
        rule.onNodeWithTag("item-a").assertIsDisplayed()
        rule.onNodeWithTag("item-b").assertIsDisplayed()
    }

    @Test fun pageSwipeDoesNotRecomposeTiles() {
        val a = key("alpha"); val b = key("beta"); val d = key("dock")
        val composed = java.util.Collections.synchronizedMap(HashMap<String, Int>())
        val layout = twoPageLayout(a, b, Dock(listOf(AppItem("d", d), null, null)))
        setContentWith({ HomeUiState(layout, apps(a, b, d), emptySet()) }, onTileComposed = { composed.merge(it, 1, Int::plus) })
        rule.waitForIdle()
        val before = composed.getValue("d")
        rule.onNodeWithTag("page-grid").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        rule.onNodeWithTag("item-b").assertIsDisplayed()
        assertEquals("a tile that stays visible is not recomposed by a page change", before, composed.getValue("d"))
    }

    @Test fun tapPassesCurrentBoundsToLauncher() {
        val maps = key("maps")
        show(page(Placed(AppItem("maps", maps), cell(2, 3))), apps(maps))
        rule.onNodeWithTag("item-maps").performClick()
        val bounds = launcher.launchBounds.single()!!
        val node = rule.onNodeWithTag("item-maps").fetchSemanticsNode().boundsInWindow
        assertTrue("bounds are not empty: $bounds", bounds.width() > 0 && bounds.height() > 0)
        assertEquals(node.left.toInt(), bounds.left)
        assertEquals(node.top.toInt(), bounds.top)
        assertEquals(node.right.toInt(), bounds.right)
        assertEquals(node.bottom.toInt(), bounds.bottom)
    }

    @Test fun wallpaperOffsetIsSentAfterWindowAttach() {
        val a = key("alpha")
        val sent = java.util.Collections.synchronizedList(mutableListOf<Pair<Float, Int>>())
        setContentWith(
            { HomeUiState(page(Placed(AppItem("a", a), cell(0, 0))), apps(a), emptySet()) },
            wallpaperOffsets = WallpaperOffsets { _, position, count -> sent += position to count },
        )
        rule.waitUntil(5_000) { sent.isNotEmpty() }
        assertEquals(0f to 1, sent.first())
    }

    @Test fun swipeUpUsesLatestActionAfterRecomposition() {
        val a = key("alpha"); val b = key("beta"); val c = key("gamma")
        var action by mutableStateOf<ItemAction>(LaunchApp(b))
        setContentWith({ HomeUiState(page(Placed(AppItem("a", a, swipeUp = action), cell(0, 0))), apps(a, b, c), emptySet()) })
        action = LaunchApp(c)
        rule.waitForIdle()
        rule.onNodeWithTag("item-a").performTouchInput { swipeUp() }
        assertEquals(listOf(c), launcher.launched)
    }

    @Test fun pageSwipeDownCallsOnSwipeDown() {
        val a = key("alpha")
        show(page(Placed(AppItem("a", a), cell(0, 0))), apps(a))
        rule.onNodeWithTag("page-grid").performTouchInput { swipeDown(startY = height * 0.6f, endY = height * 0.95f) }
        assertEquals(1, swipedDown)
        assertEquals(0, swipedUp)
    }

    @Test fun profileUnlockRestoresEnabledItems() {
        val vault = key("vault", user = 10)
        val profiles = mapOf(0L to ProfileKind.PERSONAL, 10L to ProfileKind.WORK)
        var unavailable by mutableStateOf(emptySet<Long>())
        setContentWith({
            HomeUiState(page(Placed(AppItem("v", vault), cell(0, 0))), apps(vault), unavailable, profiles = profiles)
        })
        unavailable = setOf(10L) // ProfileAvailability(10, false)
        rule.waitForIdle()
        rule.onNodeWithTag("item-v").assertIsNotEnabled()
        unavailable = emptySet() // ProfileAvailability(10, true)
        rule.waitForIdle()
        rule.onNodeWithTag("item-v").assertIsEnabled().performClick()
        assertEquals(listOf(vault), launcher.launched)
    }

    @Test fun workProfileTileIsAnnouncedAsWork() {
        val slack = key("slack", user = 10)
        val e = mapOf(slack to AppEntry(slack, "Slack", ProfileKind.WORK))
        show(page(Placed(AppItem("w", slack), cell(0, 0))), e, profiles = mapOf(0L to ProfileKind.PERSONAL, 10L to ProfileKind.WORK))
        rule.onNodeWithTag("item-w").assert(androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "work"))
        rule.onNodeWithText("Slack").assertIsDisplayed()
    }

    @Test fun folderTileIsAnnouncedAsFolder() {
        val a = key("alpha"); val b = key("beta")
        val folder = FolderItem("f", "Stuff", listOf(AppItem("fa", a), AppItem("fb", b)))
        show(page(Placed(folder, cell(0, 0))), apps(a, b))
        rule.onNodeWithTag("item-f").assert(androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "folder, 2 items"))
    }

    @Test fun accentChangeReRequestsIcons() {
        val a = key("alpha")
        val icons = FakeIcons()
        val repo = ThemeRepository(ctx)
        var pack by mutableStateOf(repo.load("ghostdeck"))
        setContentWith({ HomeUiState(page(Placed(AppItem("a", a), cell(0, 0))), apps(a), emptySet()) }, pack = { pack }, icons = icons)
        rule.waitUntil(5_000) { icons.requests.isNotEmpty() }
        val before = icons.requests.size
        pack = repo.bundled().first { it.roles["accent_hot"] != repo.load("ghostdeck").roles["accent_hot"] }
        // The request runs on Dispatchers.Default: give it real time, then let the UI settle.
        rule.waitForIdle(); Thread.sleep(500); rule.waitForIdle()
        rule.waitUntil(5_000) { icons.requests.size > before }
    }

    @Test fun folderShowsDotWhenAnyVisibleChildHasNotifications() {
        val a = key("alpha"); val b = key("beta")
        val folder = FolderItem("f", "Stuff", listOf(AppItem("fa", a), AppItem("fb", b)))
        show(page(Placed(folder, cell(0, 0))), apps(a, b), prefs = Prefs(badgeStyle = BadgeStyle.DOT), badges = mapOf("com.beta/0" to 2))
        rule.onNodeWithTag("badge-f", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun folderShowsNoDotWhenOnlyAHiddenPrivateChildHasOne() {
        val a = key("alpha"); val v = key("vault", user = 11)
        val folder = FolderItem("f", "Stuff", listOf(AppItem("fa", a), AppItem("fv", v)))
        val entries = apps(a) + (v to AppEntry(v, "Vault", ProfileKind.PRIVATE))
        show(
            page(Placed(folder, cell(0, 0))), entries, unavailable = setOf(11L),
            prefs = Prefs(badgeStyle = BadgeStyle.DOT),
            badges = mapOf("com.vault/11" to 4), profiles = mapOf(0L to ProfileKind.PERSONAL, 11L to ProfileKind.PRIVATE),
        )
        rule.onNodeWithTag("item-f").assertIsDisplayed()
        rule.onAllNodesWithTag("badge-f", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun shortcutTileShowsDotForItsPackage() {
        val a = key("alpha")
        val shortcut = net.cybercoretech.ghostdeck.model.ShortcutItem("s", "com.alpha", "new", 0, "New thing")
        show(page(Placed(shortcut, cell(0, 0))), apps(a), prefs = Prefs(badgeStyle = BadgeStyle.DOT), badges = mapOf("com.alpha/0" to 1))
        rule.onNodeWithTag("badge-s", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun folderSheetClosesWhenAllChildrenBecomeHidden() {
        val v = key("vault", user = 11); val w = key("bank", user = 11)
        val folder = FolderItem("f", "Private", listOf(AppItem("fv", v), AppItem("fb", w)))
        val entries = listOf(v, w).associateWith { AppEntry(it, it.packageName.removePrefix("com.").replaceFirstChar(Char::uppercase), ProfileKind.PRIVATE) }
        val profiles = mapOf(0L to ProfileKind.PERSONAL, 11L to ProfileKind.PRIVATE)
        var unavailable by mutableStateOf(emptySet<Long>())
        setContentWith({ HomeUiState(page(Placed(folder, cell(0, 0))), entries, unavailable, profiles = profiles) })
        rule.onNodeWithText("Private").performClick()
        rule.onNodeWithTag("folder-sheet").assertIsDisplayed()
        unavailable = setOf(11L) // the Private Space locks
        rule.waitForIdle()
        rule.onAllNodesWithTag("folder-sheet").assertCountEquals(0)
    }

    // ---- M2 widgets -------------------------------------------------------

    private val tagRenderer = net.cybercoretech.ghostdeck.widgets.WidgetRenderer { item, _, modifier ->
        androidx.compose.foundation.layout.Box(modifier.testTag("content-${item.id}")) { androidx.compose.material3.Text("tile ${item.id}") }
    }

    private fun showWidgets(
        layout: Layout,
        registry: WidgetRegistry,
        prefs: Prefs = Prefs(),
        unavailable: Set<Long> = emptySet(),
        profiles: Map<Long, ProfileKind> = mapOf(0L to ProfileKind.PERSONAL),
        onLayoutChange: ((Layout) -> Layout) -> Unit = {},
    ) {
        val pack = ThemeRepository(ctx).load(prefs.themePack)
        rule.setContent {
            HomeScreen(
                state = HomeUiState(layout, emptyMap(), unavailable, prefs = prefs, profiles = profiles),
                pack = pack, launcher = launcher, icons = FakeIcons(), homePresses = emptyFlow(),
                onPageChanged = {}, onSwipeUp = { swipedUp++ }, onSwipeDown = { swipedDown++ },
                onLayoutChange = onLayoutChange, widgets = registry,
            )
        }
    }

    private fun registry(relevance: RelevanceSource? = null) = WidgetRegistry().also { r ->
        r.register(TileItem::class, tagRenderer)
        r.register(AppWidgetItem::class, tagRenderer)
        relevance?.let { r.relevance = it }
    }

    @Test fun widgetRendersAtItsSpan() {
        showWidgets(page(Placed(TileItem("t", TileKind.CLOCK), cell(1, 2, 2, 2))), registry())
        rule.onNodeWithText("tile t").assertIsDisplayed()
        val grid = rule.onNodeWithTag("page-grid").getBoundsInRoot()
        val w = rule.onNodeWithTag("widget-t").getBoundsInRoot()
        val cellW = grid.width / 5
        val cellH = grid.height / 6
        assertEquals((grid.left + cellW * 1).value, w.left.value, 0.6f)
        assertEquals((grid.top + cellH * 2).value, w.top.value, 0.6f)
        assertEquals((cellW * 2).value, w.width.value, 0.6f)
        assertEquals((cellH * 2).value, w.height.value, 0.6f)
    }

    @Test fun voidWidgetSurfacesWithReason() {
        val relevant = MutableStateFlow(Relevance(false, null))
        val reg = registry(RelevanceSource { relevant })
        val void = TileItem("v", TileKind.NEXT_ALARM, visibility = WidgetVisibility.VOID)
        showWidgets(page(Placed(void, cell(0, 0, 2, 2)), Placed(TileItem("a", TileKind.CLOCK), cell(2, 0, 2, 2))), reg)
        rule.onAllNodesWithText("tile v").assertCountEquals(0)
        rule.onNodeWithText("tile a").assertIsDisplayed()
        val before = rule.onNodeWithTag("widget-a").getBoundsInRoot()

        relevant.value = Relevance(true, "surfaced because an alarm is within the hour")
        rule.onNodeWithText("tile v").assertIsDisplayed()
        rule.onNodeWithText("surfaced because an alarm is within the hour").assertIsDisplayed()
        assertEquals("nothing else moves when it surfaces", before, rule.onNodeWithTag("widget-a").getBoundsInRoot())

        relevant.value = Relevance(false, null)
        rule.onAllNodesWithText("tile v").assertCountEquals(0)
        rule.onAllNodesWithText("surfaced because an alarm is within the hour").assertCountEquals(0)
    }

    @Test fun lockedPrivateWidgetIsNotRendered() {
        val aw = AppWidgetItem("w", 4, "com.bank/.W", userSerial = 11)
        showWidgets(
            page(Placed(aw, cell(0, 0, 2, 2))), registry(),
            unavailable = setOf(11L), profiles = mapOf(0L to ProfileKind.PERSONAL, 11L to ProfileKind.PRIVATE),
        )
        rule.onAllNodesWithText("tile w").assertCountEquals(0)
    }

    @Test fun swipeRightFromFirstPageOpensLeftPanelWhenEnabled() {
        showWidgets(page(Placed(TileItem("t", TileKind.CLOCK), cell(0, 0, 2, 2))), registry(), prefs = Prefs(leftPanel = true))
        rule.onAllNodesWithTag("left-panel").assertCountEquals(0)
        rule.onNodeWithTag("page-grid").performTouchInput { swipeRight() }
        rule.onNodeWithTag("left-panel").assertIsDisplayed()
    }

    @Test fun leftPanelOffByDefault() {
        showWidgets(page(Placed(TileItem("t", TileKind.CLOCK), cell(0, 0, 2, 2))), registry())
        rule.onNodeWithTag("page-grid").performTouchInput { swipeRight() }
        rule.onAllNodesWithTag("left-panel").assertCountEquals(0)
    }

    @Test fun leftPanelSwipeIsIgnoredWhileTheBarIsOpen() {
        showWidgets(page(Placed(TileItem("t", TileKind.CLOCK), cell(0, 0, 2, 2))), registry(), prefs = Prefs(leftPanel = true))
        rule.onNodeWithTag("page-grid").performTouchInput { swipeUp() }
        rule.onNodeWithTag("command-bar").assertIsDisplayed()
        rule.onNodeWithTag("command-bar").performTouchInput { swipeRight() }
        rule.onAllNodesWithTag("left-panel").assertCountEquals(0)
    }

    @Test fun quickNoteEditPersists() {
        val changes = mutableListOf<(Layout) -> Layout>()
        val reg = buildWidgetRegistry(
            source = FakeWidgetSource(), tiles = FakeTileSources(), signals = TestSignals(),
            purposeOf = { Purpose.TOOLS }, clock = { 0L }, onLayoutChange = { changes += it },
        )
        val note = TileItem("n", TileKind.QUICK_NOTE)
        val layout = page(Placed(note, cell(0, 0, 4, 2)))
        showWidgets(layout, reg, onLayoutChange = { changes += it })
        rule.onNodeWithContentDescription("Quick note").performTextReplacement("buy milk")
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        // Applied to a layout that changed meanwhile: the note lands on the current layout, nothing else is undone.
        val current = (layout.place(AppItem("x", key("x")), 0, cell(4, 5)) as LayoutResult.Ok).layout
        val after = changes.fold(current) { l, f -> f(l) }
        assertEquals("buy milk", (after.findItem("n") as TileItem).note)
        assertTrue(after.findItem("x") != null)
    }

    @Test fun lockedPrivateStackMemberIsNotRendered() {
        val r = registry()
        r.register(StackItem::class, StackRenderer(r) { _, _ -> })
        val bank = AppWidgetItem("bank", 4, "com.bank/.W", userSerial = 11)
        val stack = StackItem("s", listOf(bank, TileItem("clock", TileKind.CLOCK), TileItem("bat", TileKind.BATTERY)), shownIndex = 0)
        val allHidden = StackItem("h", listOf(bank.copy(id = "b1", appWidgetId = 5), bank.copy(id = "b2", appWidgetId = 6)))
        showWidgets(
            page(Placed(stack, cell(0, 0, 2, 2)), Placed(allHidden, cell(2, 0, 2, 2))), r,
            unavailable = setOf(11L), profiles = mapOf(0L to ProfileKind.PERSONAL, 11L to ProfileKind.PRIVATE),
        )
        rule.onAllNodesWithText("tile bank").assertCountEquals(0)
        rule.onNodeWithText("tile clock").assertIsDisplayed()
        repeat(3) {
            rule.onNodeWithTag("widget-s").performTouchInput { swipeUp() }
            rule.onAllNodesWithText("tile bank").assertCountEquals(0)
        }
        rule.onAllNodesWithText("tile b1").assertCountEquals(0)
        rule.onAllNodesWithText("tile b2").assertCountEquals(0)
    }
}
