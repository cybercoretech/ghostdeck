package net.cybercoretech.ghostdeck.home.drawer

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
import androidx.compose.ui.unit.dp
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
        grid: GridSize = GridSize(),
        onLaunch: (AppEntry, Rect?) -> Unit = { _, _ -> },
        onLongPress: (AppEntry) -> Unit = {},
        onClose: () -> Unit = {},
    ) {
        val tileEnv = env(apps, badges, badgeStyle)
        rule.setContent {
            GhostdeckTheme(ThemeRepository(ctx).load("ghostdeck")) {
                AppDrawer(apps, hidden, tileEnv, onLaunch, onLongPress, onClose, grid = grid)
            }
        }
    }

    /** Enough apps to fill several screens, three per letter. */
    private fun manyApps(letters: CharRange = 'A'..'Z'): List<AppEntry> =
        letters.flatMap { letter -> (0 until 3).map { i -> entry("$letter$i") } }

    @Test fun searchFieldIsA48dpLabelledAndClearableField() {
        drawer(listOf(entry("Alpha"), entry("Beta")))
        rule.onNodeWithTag("drawer-search").assertHeightIsAtLeast(48.dp)
            .assertContentDescriptionEquals("Search apps")
        rule.onNodeWithTag("drawer-search").performTextInput("bet")
        rule.onAllNodesWithTag("drawer-app-com.alpha-0").assertCountEquals(0)
        rule.onNodeWithTag("drawer-search-clear").performClick()
        rule.onNodeWithTag("drawer-app-com.alpha-0").assertIsDisplayed()
    }

    @Test fun searchAfterScrollingGoesBackToTheTop() {
        drawer(manyApps())
        rule.onNodeWithTag("drawer-letter-Z").performClick()
        rule.onNodeWithTag("drawer-app-com.z0-0").assertIsDisplayed()
        // The filtered list is one row: the grid must not stay past its end.
        rule.onNodeWithTag("drawer-search").performTextInput("a0")
        rule.onNodeWithTag("drawer-app-com.a0-0").assertIsDisplayed()
    }

}
