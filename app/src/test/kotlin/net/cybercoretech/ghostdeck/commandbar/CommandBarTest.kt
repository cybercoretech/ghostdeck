package net.cybercoretech.ghostdeck.commandbar

import android.content.Context
import android.graphics.Rect
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.home.FakeIcons
import net.cybercoretech.ghostdeck.home.FakeLauncher
import net.cybercoretech.ghostdeck.home.TileEnv
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.BadgeStyle
import net.cybercoretech.ghostdeck.model.GridSize
import net.cybercoretech.ghostdeck.search.SearchContext
import net.cybercoretech.ghostdeck.search.SearchEngine
import net.cybercoretech.ghostdeck.search.SearchResult
import net.cybercoretech.ghostdeck.testutil.RobolectricMotion
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckTheme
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
class CommandBarTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Before fun animationsOff() = RobolectricMotion.disableAnimations(ctx)

    private fun entry(label: String) =
        AppEntry(AppKey("com.${label.lowercase().filter { it.isLetterOrDigit() }}", "Main", 0), label, ProfileKind.PERSONAL)

    private fun manyApps(letters: CharRange): List<AppEntry> = letters.flatMap { l -> (0 until 3).map { entry("$l$it") } }

    private val signal = entry("Signal")
    private val sigma = entry("Sigma Notes")

    private fun env(apps: List<AppEntry>) = TileEnv(
        apps = apps.associateBy { it.key }, unavailableUsers = emptySet(), profiles = emptyMap(), swipeMarks = false,
        badges = emptyMap(), badgeStyle = BadgeStyle.OFF, launcher = FakeLauncher(), icons = FakeIcons(),
        openFolder = {}, showShortcuts = {},
    )

    private val ran = mutableListOf<SearchResult>()
    private val ranIndex = mutableListOf<Int>()
    private val longPressed = mutableListOf<AppEntry>()
    private var closes = 0

    private fun bar(
        apps: List<AppEntry> = listOf(signal, sigma),
        recent: List<AppEntry> = emptyList(),
        fontScale: Float? = null,
        recentQueries: List<String> = emptyList(),
    ) {
        val engine = SearchEngine().apply { index(apps, emptyList()) }
        val tileEnv = env(apps)
        rule.setContent {
            GhostdeckTheme(ThemeRepository(ctx).load("ghostdeck")) {
                val scope = rememberCoroutineScope()
                val state = remember { CommandBarState({ q -> engine.search(q, SearchContext(0, webSearchAvailable = false)) }, scope) }
                val content: @Composable () -> Unit = {
                    CommandBar(
                        state, apps, emptySet(), recent, tileEnv, GridSize(),
                        onRun = { r: SearchResult, i: Int, _: Rect? -> ran += r; ranIndex += i },
                        onLongPressApp = { longPressed += it },
                        onClose = { closes++ },
                        recentQueries = recentQueries,
                    )
                }
                if (fontScale == null) content()
                else CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { content() }
            }
        }
    }

    private fun type(text: String) {
        rule.onNodeWithTag("command-input").performTextInput(text)
        rule.waitForIdle()
    }

    private fun key(k: Key) {
        rule.onNodeWithTag("command-input").performKeyInput { pressKey(k) }
        rule.waitForIdle()
    }

    @Test fun blankQueryShowsRecentThenAllApps() {
        val apps = manyApps('A'..'C')
        bar(apps, recent = listOf(apps[4]))
        val recent = rule.onNodeWithTag("command-recent").fetchSemanticsNode().boundsInRoot
        val letterA = rule.onNodeWithTag("drawer-header-A").fetchSemanticsNode().boundsInRoot
        assertTrue(recent.bottom <= letterA.top)
    }

    @Test fun noRecentRowWithoutHistory() {
        bar(manyApps('A'..'C'))
        rule.onAllNodesWithTag("command-recent").assertCountEquals(0)
        rule.onNodeWithTag("drawer-grid").assertIsDisplayed()
    }

    @Test fun typingShowsResultsBestNearestTheInput() {
        bar()
        type("sig")
        rule.onNodeWithTag("command-result-0").assertContentDescriptionEquals("Signal, app")
        val best = rule.onNodeWithTag("command-result-0").fetchSemanticsNode().boundsInRoot
        val next = rule.onNodeWithTag("command-result-1").fetchSemanticsNode().boundsInRoot
        assertTrue("the best result sits below (nearer the input)", best.top > next.top)
    }

    @Test fun enterRunsTheTopResult() {
        bar()
        type("sig")
        key(Key.Enter)
        assertEquals(listOf("Signal"), ran.map { it.title })
    }

    @Test fun arrowUpThenEnterRunsTheSecond() {
        bar()
        type("sig")
        key(Key.DirectionUp)
        key(Key.Enter)
        assertEquals(listOf("Sigma Notes"), ran.map { it.title })
    }

    @Test fun tabAcceptsTheHint() {
        bar()
        type("tim")
        rule.onNodeWithTag("command-hint", useUnmergedTree = true).assertIsDisplayed()
        key(Key.Tab)
        rule.onNodeWithTag("command-input").assertTextEquals("timer ")
    }

    @Test fun escAndBackClose() {
        bar()
        key(Key.Escape)
        assertEquals(1, closes)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals(2, closes)
    }

    @Test fun longPressOnAnAppRowOpensTheAppMenu() {
        bar()
        type("sig")
        rule.onNodeWithTag("command-result-0").performTouchInput { longClick() }
        assertEquals(listOf(signal), longPressed)
    }

    @Test fun rowsSpeakTitleAndKind() {
        bar()
        type("signal")
        rule.onNodeWithTag("command-result-0").assertContentDescriptionEquals("Signal, app")
    }

    @Test fun fontScale200StillShowsTheInput() {
        bar(fontScale = 2f)
        rule.onNodeWithTag("command-input").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    }

    @Test fun appsVerbShowsTheAppsView() {
        bar(manyApps('A'..'C'))
        type("apps")
        rule.onNodeWithTag("drawer-grid").assertIsDisplayed()
        rule.onAllNodesWithTag("command-results").assertCountEquals(0)
    }

    @Test fun theWindowResizesForTheKeyboardOnlyWhileTheBarIsUp() {
        // Home pans for a keyboard (manifest adjustPan); the bar must resize instead, or imePadding counts the
        // keyboard twice and leaves a keyboard-high gap under the input.
        fun mode() = rule.activity.window.attributes.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
        rule.runOnUiThread { rule.activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN) }
        var shown by mutableStateOf(true)
        val engine = SearchEngine().apply { index(emptyList(), emptyList()) }
        val tileEnv = env(emptyList())
        rule.setContent {
            GhostdeckTheme(ThemeRepository(ctx).load("ghostdeck")) {
                val scope = rememberCoroutineScope()
                val state = remember { CommandBarState({ q -> engine.search(q, SearchContext(0)) }, scope) }
                if (shown) CommandBar(state, emptyList(), emptySet(), emptyList(), tileEnv, GridSize(), { _, _, _ -> }, {}, {})
            }
        }
        rule.waitForIdle()
        assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE, mode())
        shown = false
        rule.waitForIdle()
        assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN, mode())
    }

    @Test fun longPressingACalcRowShowsWhyThis() {
        bar()
        type("2*3")
        rule.onNodeWithTag("command-result-0").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag("why-this").assertIsDisplayed()
        rule.onNodeWithText("Command: calculator", substring = true).assertIsDisplayed()
        assertTrue(longPressed.isEmpty())
    }

    @Test fun pickingTheSecondResultReportsItsIndex() {
        bar()
        type("sig")
        key(Key.DirectionUp)
        key(Key.Enter)
        assertEquals(listOf(1), ranIndex)
    }

    @Test fun recentSearchesFillTheInput() {
        bar(recentQueries = listOf("maps", "sig"))
        rule.onNodeWithTag("recent-search-1").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("command-input").assertTextEquals("sig")
        rule.onNodeWithTag("command-result-0").assertContentDescriptionEquals("Signal, app")
    }

    @Test fun noSearchChipsWithoutHistory() {
        bar()
        rule.onAllNodesWithTag("recent-search-0").assertCountEquals(0)
    }
}
