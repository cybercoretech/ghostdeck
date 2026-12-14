package net.cybercoretech.ghostdeck.home.drawer

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import net.cybercoretech.ghostdeck.badges.BadgeCounts
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.home.FakeIcons
import net.cybercoretech.ghostdeck.home.FakeLauncher
import net.cybercoretech.ghostdeck.home.TileEnv
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.BadgeStyle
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
class AppDrawerTest {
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

    private fun drawer(
        apps: List<AppEntry>,
        hidden: Set<AppKey> = emptySet(),
        badges: Map<String, Int> = emptyMap(),
        badgeStyle: BadgeStyle = BadgeStyle.OFF,
        onLaunch: (AppEntry) -> Unit = {},
        onLongPress: (AppEntry) -> Unit = {},
        onClose: () -> Unit = {},
    ) {
        val tileEnv = env(apps, badges, badgeStyle)
        rule.setContent {
            GhostdeckTheme(ThemeRepository(ctx).load("ghostdeck")) {
                AppDrawer(apps, hidden, tileEnv, onLaunch, onLongPress, onClose)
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
        drawer(listOf(alpha, beta), hidden = setOf(beta.key))
        rule.onNodeWithTag("drawer-app-com.alpha-0").assertIsDisplayed()
        rule.onAllNodesWithTag("drawer-app-com.beta-0").assertCountEquals(0)
    }

    @Test fun tappingALetterScrollsToItsSection() {
        val apps = manyApps()
        var closes = 0
        drawer(apps, onClose = { closes++ })
        rule.onNodeWithTag("drawer-letter-Z").performClick()
        rule.onNodeWithTag("drawer-header-Z").assertIsDisplayed()
        rule.onNodeWithTag("drawer-app-com.z0-0").assertIsDisplayed()
        assertEquals(0, closes)
    }

    @Test fun tappingAnEmptyLetterDoesNothing() {
        // N and O have no apps, so the strip's N has no section to jump to.
        drawer(manyApps('A'..'M') + manyApps('P'..'Z'))
        rule.onNodeWithTag("drawer-letter-N").performClick()
        rule.onNodeWithTag("drawer-app-com.a0-0").assertIsDisplayed()
    }

    @Test fun aWorkAppShowsItsProfileBadgeAndCount() {
        val slack = entry("Slack", ProfileKind.WORK, user = 10)
        val notes = entry("Notes")
        drawer(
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
}
