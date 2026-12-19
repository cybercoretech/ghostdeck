package net.cybercoretech.ghostdeck.commandbar

import android.content.Context
import android.graphics.Rect
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.test.core.app.ApplicationProvider
import net.cybercoretech.ghostdeck.badges.BadgeCounts
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.home.FakeIcons
import net.cybercoretech.ghostdeck.home.FakeLauncher
import net.cybercoretech.ghostdeck.home.TileEnv
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.BadgeStyle
import net.cybercoretech.ghostdeck.model.GridSize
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
class AppsViewTest {
    @get:Rule val rule = createComposeRule()
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Before fun animationsOff() = RobolectricMotion.disableAnimations(ctx)

    private fun key(slug: String, user: Long = 0) = AppKey("com.$slug", "com.$slug.Main", user)
    private fun entry(label: String, profile: ProfileKind = ProfileKind.PERSONAL, user: Long = 0) =
        AppEntry(key(label.lowercase().filter { it.isLetterOrDigit() }.ifEmpty { "app" }, user), label, profile)

    private fun env(
        apps: List<AppEntry>,
        badges: Map<String, Int> = emptyMap(),
        badgeStyle: BadgeStyle = BadgeStyle.OFF,
        profiles: Map<Long, ProfileKind> = emptyMap(),
    ) = TileEnv(
        apps = apps.associateBy { it.key },
        unavailableUsers = emptySet(),
        profiles = profiles,
        swipeMarks = false,
        badges = badges,
        badgeStyle = badgeStyle,
        launcher = FakeLauncher(),
        icons = FakeIcons(),
        openFolder = {},
        showShortcuts = {},
    )

    private fun appsView(
        apps: List<AppEntry>,
        hidden: Set<AppKey> = emptySet(),
        badges: Map<String, Int> = emptyMap(),
        badgeStyle: BadgeStyle = BadgeStyle.OFF,
        grid: GridSize = GridSize(),
        onLaunch: (AppEntry, Rect?) -> Unit = { _, _ -> },
        onLongPress: (AppEntry) -> Unit = {},
        onPullDown: () -> Unit = {},
        header: LazyGridScope.() -> Unit = {},
    ) {
        val tileEnv = env(apps, badges, badgeStyle)
        rule.setContent {
            GhostdeckTheme(ThemeRepository(ctx).load("ghostdeck")) {
                AppsView(apps, hidden, tileEnv, grid, onLaunch, onLongPress, onPullDown, header = header)
            }
        }
    }

    /** Enough apps to fill several screens, three per letter. */
    private fun manyApps(letters: CharRange = 'A'..'Z'): List<AppEntry> =
        letters.flatMap { letter -> (0 until 3).map { i -> entry("$letter$i") } }

    @Test fun rowsAreAlphabeticalWithOneHeaderPerLetter() {
        val apps = listOf(entry("Alpha"), entry("Apple"), entry("Banana"), entry("Berry"))
        val rows = drawerRows(apps, "")
        assertEquals(
            listOf(
                DrawerRow.Header("A"), DrawerRow.App(apps[0]), DrawerRow.App(apps[1]),
                DrawerRow.Header("B"), DrawerRow.App(apps[2]), DrawerRow.App(apps[3]),
            ),
            rows,
        )
        assertEquals(listOf("A", "B"), rows.filterIsInstance<DrawerRow.Header>().map { it.letter })
    }

    @Test fun blankOrDigitLabelsGoToTheOtherBucket() {
        assertEquals("…", sectionLetter(""))
        assertEquals("…", sectionLetter("8 Ball"))
        assertEquals("E", sectionLetter("Émile"))
        assertEquals("A", sectionLetter("alpha"))

        val blank = AppEntry(AppKey("com.blank", "com.blank.Main", 0), "", ProfileKind.PERSONAL)
        val digits = AppEntry(AppKey("com.ball", "com.ball.Main", 0), "8 Ball", ProfileKind.PERSONAL)
        val rows = drawerRows(listOf(blank, digits), "")
        assertEquals(DrawerRow.Header("…"), rows.first())
        assertEquals(1, rows.count { it is DrawerRow.Header })
    }

    @Test fun scrubMapsVerticalPositionToALetter() {
        assertEquals("A", letterAt(0f, 260f))
        assertEquals("N", letterAt(130f, 260f))
        assertEquals("Z", letterAt(259f, 260f))
        // Outside the strip clamps to its ends; a zero height still yields a letter.
        assertEquals("A", letterAt(-10f, 260f))
        assertEquals("Z", letterAt(400f, 260f))
        assertEquals("A", letterAt(10f, 0f))
    }

    @Test fun searchFiltersAndDropsHeaders() {
        val apps = listOf(entry("Alpha"), entry("Banana"), entry("Bandana"))
        val rows = drawerRows(apps, "BAN")
        assertTrue(rows.all { it is DrawerRow.App })
        assertEquals(listOf("Banana", "Bandana"), rows.map { (it as DrawerRow.App).entry.label })
        // A blank query (even spaces) keeps the A-Z headers.
        assertTrue(drawerRows(apps, "  ").any { it is DrawerRow.Header })
    }

    @Test fun hiddenAppsAreExcluded() {
        val alpha = entry("Alpha")
        val beta = entry("Beta")
        appsView(listOf(alpha, beta), hidden = setOf(beta.key))
        rule.onNodeWithTag("drawer-app-com.alpha-0").assertIsDisplayed()
        rule.onAllNodesWithTag("drawer-app-com.beta-0").assertCountEquals(0)
    }

    @Test fun tappingALetterScrollsToItsSection() {
        val apps = manyApps()
        var closes = 0
        appsView(apps, onPullDown = { closes++ })
        rule.onNodeWithTag("drawer-letter-Z").performClick()
        rule.onNodeWithTag("drawer-header-Z").assertIsDisplayed()
        rule.onNodeWithTag("drawer-app-com.z0-0").assertIsDisplayed()
        assertEquals(0, closes)
    }

    @Test fun tappingAnEmptyLetterDoesNothing() {
        // N and O have no apps, so the strip's N has no section to jump to.
        appsView(manyApps('A'..'M') + manyApps('P'..'Z'))
        rule.onNodeWithTag("drawer-letter-N").performClick()
        rule.onNodeWithTag("drawer-app-com.a0-0").assertIsDisplayed()
    }

    @Test fun aWorkAppShowsItsProfileBadgeAndCount() {
        val slack = entry("Slack", ProfileKind.WORK, user = 10)
        val notes = entry("Notes")
        appsView(
            listOf(slack, notes),
            badges = mapOf(BadgeCounts.key("com.slack", 10) to 3),
            badgeStyle = BadgeStyle.NUMERIC,
        )
        rule.onNodeWithTag("drawer-app-com.slack-10").assertIsDisplayed()
        rule.onNodeWithTag("drawer-profile-com.slack-10", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("drawer-badge-com.slack-10", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("drawer-badge-com.slack-10-count", useUnmergedTree = true).assertTextEquals("3")
        rule.onAllNodesWithTag("drawer-profile-com.notes-0", useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithTag("drawer-badge-com.notes-0", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun offDrawsNoBadgeInTheDrawer() {
        appsView(
            listOf(entry("Alpha")),
            badges = mapOf(BadgeCounts.key("com.alpha", 0) to 5),
            badgeStyle = BadgeStyle.OFF,
        )
        rule.onAllNodesWithTag("drawer-badge-com.alpha-0", useUnmergedTree = true).assertCountEquals(0)
        rule.onNodeWithTag("drawer-app-com.alpha-0").assertContentDescriptionEquals("Alpha")
    }

    @Test fun aWorkAppIsDescribedOnce() {
        val slack = entry("Slack", ProfileKind.WORK, user = 10)
        appsView(
            listOf(slack),
            badges = mapOf(BadgeCounts.key("com.slack", 10) to 3),
            badgeStyle = BadgeStyle.NUMERIC,
        )
        // One merged description, and the mark and count are not announced again on their own.
        rule.onNodeWithTag("drawer-app-com.slack-10")
            .assertContentDescriptionEquals("Slack, 3 notifications, work")
        rule.onAllNodesWithContentDescription("Work").assertCountEquals(0)
        rule.onAllNodesWithTag("drawer-badge-com.slack-10-count").assertCountEquals(0)
    }

    @Test fun gridFollowsTheHomeColumnCount() {
        val apps = listOf(entry("A0"), entry("A1"), entry("A2"), entry("A3"))
        appsView(apps, grid = GridSize(cols = 3))
        val tops = apps.map { rule.onNodeWithTag("drawer-app-${it.key.packageName}-0").fetchSemanticsNode().boundsInRoot.top }
        assertTrue("three in the first row", kotlin.math.abs(tops[0] - tops[2]) < 0.5f)
        assertTrue("the fourth wraps to the next row", tops[3] > tops[2])
    }

    @Test fun swipingDownAtTheTopPullsDown() {
        var closes = 0
        appsView(manyApps(), onPullDown = { closes++ })
        rule.onNodeWithTag("drawer-grid").performTouchInput { swipeDown() }
        // Once is enough: in the app the drawer leaves the composition after onClose (the test keeps it).
        assertTrue("a pull down past the top of the grid closes", closes >= 1)
    }

    @Test fun theStripReachesTheOtherBucket() {
        val blank = AppEntry(AppKey("com.blank", "com.blank.Main", 0), "", ProfileKind.PERSONAL)
        val digits = AppEntry(AppKey("com.ball", "com.ball.Main", 0), "8 Ball", ProfileKind.PERSONAL)
        appsView(listOf(blank, digits))
        rule.onNodeWithTag("drawer-letter-…").performClick()
        rule.onNodeWithTag("drawer-header-…").assertIsDisplayed()
    }

    @Test fun theStripReachesANonLatinSection() {
        appsView(listOf(entry("Ωmega"), entry("Alpha")))
        rule.onNodeWithTag("drawer-letter-Ω").performClick()
        rule.onNodeWithTag("drawer-header-Ω").assertIsDisplayed()
    }

    @Test fun aCancelledScrubClearsTheBubble() {
        appsView(manyApps())
        rule.onNodeWithTag("drawer-letter-M").performTouchInput { down(center) }
        rule.onNodeWithTag("drawer-scrub-bubble").assertIsDisplayed()
        // The system can take the gesture away (a notification shade pull, the bar closing): no lift arrives.
        rule.onNodeWithTag("drawer-letter-M").performTouchInput { cancel() }
        rule.onAllNodesWithTag("drawer-scrub-bubble").assertCountEquals(0)
    }

    @Test fun headerSlotIsDrawnAboveTheLetters() {
        appsView(manyApps('A'..'C'), header = {
            item(key = "test-header", span = { GridItemSpan(maxLineSpan) }) { Text("Recent", Modifier.testTag("test-header")) }
        })
        val header = rule.onNodeWithTag("test-header").fetchSemanticsNode().boundsInRoot
        val letterA = rule.onNodeWithTag("drawer-header-A").fetchSemanticsNode().boundsInRoot
        assertTrue(header.bottom <= letterA.top)
    }

    @Test fun lettersStillJumpRightBelowAHeader() {
        // A tall header (40 full-width rows) shifts every grid index: the strip must account for it.
        appsView(manyApps(), header = {
            repeat(40) { i -> item(key = "h$i", span = { GridItemSpan(maxLineSpan) }) { Text("row $i") } }
        })
        rule.onNodeWithTag("drawer-letter-Z").performClick()
        rule.onNodeWithTag("drawer-header-Z").assertIsDisplayed()
    }
}
