package net.cybercoretech.ghostdeck.commandbar

import android.content.Context
import android.graphics.Rect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
class GroupsViewTest {
    @get:Rule val rule = createComposeRule()
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Before fun animationsOff() = RobolectricMotion.disableAnimations(ctx)

    private fun entry(label: String) = AppEntry(AppKey("com.${label.lowercase()}", "Main", 0), label, ProfileKind.PERSONAL)
    private val signal = entry("Signal")
    private val notes = entry("Notes")
    private val apps = listOf(signal, notes)
    private val groups = listOf(
        AppGroup("social", "Social", GroupKind.PURPOSE, listOf(GroupMember(signal, auto = true))),
        AppGroup("work", "Work", GroupKind.PURPOSE, listOf(GroupMember(notes, auto = false))),
        AppGroup("daily", "Daily", GroupKind.USAGE, listOf(GroupMember(signal, auto = true))),
        AppGroup("never", "Never", GroupKind.USAGE, listOf(GroupMember(notes, auto = true))),
    )
    private val ran = mutableListOf<Pair<SearchResult, Int>>()

    private fun bar(usageAccessOn: Boolean = false, fontScale: Float? = null) {
        val engine = SearchEngine().apply { index(apps, emptyList()) }
        val env = TileEnv(
            apps = apps.associateBy { it.key }, unavailableUsers = emptySet(), profiles = emptyMap(), swipeMarks = false,
            badges = emptyMap(), badgeStyle = BadgeStyle.OFF, launcher = FakeLauncher(), icons = FakeIcons(), openFolder = {}, showShortcuts = {},
        )
        rule.setContent {
            GhostdeckTheme(ThemeRepository(ctx).load("ghostdeck")) {
                val scope = rememberCoroutineScope()
                val state = remember { CommandBarState({ q -> engine.search(q, SearchContext(0, webSearchAvailable = false)) }, scope) }
                val content: @Composable () -> Unit = {
                    CommandBar(
                        state, apps, emptySet(), emptyList(), env, GridSize(),
                        onRun = { r: SearchResult, i: Int, _: Rect? -> ran += r to i },
                        onLongPressApp = {}, onClose = {},
                        groups = groups, usageAccessOn = usageAccessOn,
                    )
                }
                if (fontScale == null) content()
                else CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { content() }
            }
        }
        rule.waitForIdle()
    }

    private fun toGroups() {
        rule.onNodeWithTag("apps-toggle-groups").performClick()
        rule.waitForIdle()
    }

    @Test fun toggleSwitchesToGroups() {
        bar()
        rule.onNodeWithTag("drawer-header-S").assertExists()
        toGroups()
        rule.onNodeWithTag("group-header-social").assertExists()
        rule.onNodeWithTag("drawer-header-S").assertDoesNotExist()
        rule.onNodeWithTag("apps-toggle-az").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("drawer-header-S").assertExists()
    }

    @Test fun headersShowAutoOnlyWhenInferred() {
        bar()
        toGroups()
        rule.onNodeWithTag("group-header-social").assertTextContains("SOCIAL · auto")
        rule.onNodeWithTag("group-header-work").assertTextContains("WORK")
        rule.onNode(hasText("WORK · auto")).assertDoesNotExist()
    }

    @Test fun tapHeaderCollapses() {
        bar()
        toGroups()
        rule.onNodeWithTag("group-social-app-com.signal-0").assertExists()
        rule.onNodeWithTag("group-header-social").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("group-social-app-com.signal-0").assertDoesNotExist()
        rule.onNodeWithTag("group-header-social").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("group-social-app-com.signal-0").assertExists()
    }

    @Test fun byUseStartsCollapsedAndSaysWhatItCovers() {
        bar(usageAccessOn = false)
        toGroups()
        rule.onNodeWithTag("group-header-by-use").assertExists()
        rule.onNodeWithTag("group-header-daily").assertDoesNotExist()
        rule.onNodeWithText("Only launches from Ghostdeck. Turn on Usage Access for more.").assertExists()
        rule.onNodeWithTag("group-header-by-use").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("drawer-grid").performScrollToNode(hasTestTag("group-header-daily"))
        rule.onNodeWithTag("group-header-daily").assertExists()
    }

    @Test fun byUseWordingGoesWithUsageAccess() {
        bar(usageAccessOn = true)
        toGroups()
        rule.onNodeWithText("Only launches from Ghostdeck. Turn on Usage Access for more.").assertDoesNotExist()
    }

    @Test fun tileDescriptionSaysAutoOrYours() {
        bar()
        toGroups()
        rule.onNodeWithContentDescription("Signal, in Social (auto)").assertExists()
        rule.onNodeWithContentDescription("Notes, in Work (yours)").assertExists()
    }

    @Test fun launchFromGroupRunsTheApp() {
        bar()
        toGroups()
        rule.onNodeWithTag("group-social-app-com.signal-0").performClick()
        rule.waitForIdle()
        assertEquals("Signal", ran.single().first.title)
        assertEquals(-1, ran.single().second)
    }

    @Test fun letterStripHiddenInGroups() {
        bar()
        rule.onNodeWithTag("drawer-letter-S").assertExists()
        toGroups()
        rule.onNodeWithTag("drawer-letter-S").assertDoesNotExist()
    }

    @Test fun newGroupRowIsLast() {
        bar()
        toGroups()
        rule.onNodeWithTag("drawer-grid").performScrollToNode(hasTestTag("group-new"))
        rule.onNodeWithTag("group-new").assertExists()
    }

    @Test fun fontScale200HoldsHeaders() {
        bar(fontScale = 2f)
        toGroups()
        rule.onNodeWithTag("group-header-social").assertHeightIsAtLeast(48.dp)
        rule.onNodeWithTag("apps-toggle-groups").assertHeightIsAtLeast(48.dp)
    }
}
