package net.cybercoretech.ghostdeck.home

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import net.cybercoretech.ghostdeck.badges.BadgeCounts
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.commandbar.CommandBarDeps
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.BadgeStyle
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.Page
import net.cybercoretech.ghostdeck.model.Placed
import net.cybercoretech.ghostdeck.model.Prefs
import net.cybercoretech.ghostdeck.model.SmartFolderItem
import net.cybercoretech.ghostdeck.model.cell
import net.cybercoretech.ghostdeck.search.AppGroup
import net.cybercoretech.ghostdeck.search.GroupKind
import net.cybercoretech.ghostdeck.search.GroupMember
import net.cybercoretech.ghostdeck.search.SearchContext
import net.cybercoretech.ghostdeck.search.SearchEngine
import net.cybercoretech.ghostdeck.testutil.RobolectricMotion
import net.cybercoretech.ghostdeck.ui.theme.ThemeRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SmartFolderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Before fun animationsOff() = RobolectricMotion.disableAnimations(ctx)

    private val signal = AppKey("org.signal", "Main", 0)
    private val notes = AppKey("com.notes", "Main", 0)
    private val apps = mapOf(
        signal to AppEntry(signal, "Signal", ProfileKind.PERSONAL),
        notes to AppEntry(notes, "Notes", ProfileKind.PERSONAL),
    )
    private fun social(vararg keys: AppKey) =
        AppGroup("social", "Social", GroupKind.PURPOSE, keys.map { GroupMember(apps.getValue(it), auto = true) })

    private val groups = MutableStateFlow(listOf(social(signal, notes)))
    private var layout by mutableStateOf(Layout())
    private var putOnHome = mutableListOf<String>()
    private val launcher = FakeLauncher()

    private fun show(groupId: String = "social", hidden: Set<AppKey> = emptySet(), badges: Map<String, Int> = emptyMap(), prefs: Prefs = Prefs()) {
        layout = Layout(pages = listOf(Page(listOf(Placed(SmartFolderItem("sf", groupId), cell(0, 0))))), hidden = hidden)
        val deps = CommandBarDeps(
            engine = SearchEngine().apply { index(apps.values.toList(), emptyList()) },
            context = { SearchContext(0, webSearchAvailable = false) },
            run = { _, _ -> true },
            refreshShortcuts = {},
            groups = groups,
        )
        val pack = ThemeRepository(ctx).load("ghostdeck")
        rule.setContent {
            HomeScreen(
                state = HomeUiState(layout, apps, emptySet(), badges = badges, prefs = prefs),
                commandBar = deps,
                pack = pack, launcher = launcher, icons = FakeIcons(), homePresses = MutableSharedFlow(),
                onPageChanged = {}, onSwipeUp = {}, onSwipeDown = {},
                onLayoutChange = { f -> layout = f(layout) },
                onPutGroupOnHome = { putOnHome += it },
            )
        }
        rule.waitForIdle()
    }

    private fun open() {
        rule.onNodeWithTag("item-sf").performClick()
        rule.waitForIdle()
    }

    @Test fun putOnHomeFromTheGroupHeader() {
        show()
        rule.onNodeWithTag("page-grid").performTouchInput { swipeUp() }
        rule.onNodeWithTag("command-bar").assertIsDisplayed()
        rule.onNodeWithTag("apps-toggle-groups").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("group-header-social").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag("group-menu-home").performClick()
        rule.waitForIdle()
        assertEquals(listOf("social"), putOnHome)
    }

    @Test fun opensWithTheGroupsApps() {
        show()
        open()
        rule.onNodeWithTag("smart-folder-sheet").assertIsDisplayed()
        rule.onNodeWithTag("smart-folder-app-org.signal-0").assertExists()
        rule.onNodeWithTag("smart-folder-app-com.notes-0").assertExists()
        rule.onNodeWithTag("smart-folder-app-org.signal-0").performClick()
        rule.waitForIdle()
        assertEquals(listOf(signal), launcher.launched)
    }

    @Test fun updatesWhenTheGroupChanges() {
        groups.value = listOf(social(signal))
        show()
        open()
        rule.onNodeWithTag("smart-folder-app-com.notes-0").assertDoesNotExist()
        rule.runOnUiThread { groups.value = listOf(social(signal, notes)) }
        rule.waitForIdle()
        rule.onNodeWithTag("smart-folder-app-com.notes-0").assertExists()
    }

    @Test fun hiddenAppsNeverShow() {
        show(hidden = setOf(notes))
        open()
        rule.onNodeWithTag("smart-folder-app-com.notes-0").assertDoesNotExist()
        rule.onNodeWithTag("smart-folder-app-org.signal-0").assertExists()
    }

    @Test fun longPressMenuIsTitledWithTheGroupName() {
        // On the tablet the menu said "Smart folder" whatever the group.
        show()
        rule.onNodeWithTag("item-sf").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag("item-menu-title", useUnmergedTree = true).assertTextContains("Social")
    }

    @Test fun longPressMenuOfARemovedGroupSaysSo() {
        show(groupId = "gone")
        rule.onNodeWithTag("item-sf").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag("item-menu-title", useUnmergedTree = true).assertTextContains("Group removed")
    }

    @Test fun deletedGroupFolderSaysSoAndCanBeRemoved() {
        show(groupId = "gone")
        rule.onNodeWithTag("item-sf").assertTextContains("Group removed")
        open()
        rule.onNodeWithTag("smart-folder-sheet").assertTextContains("Group removed", substring = true)
        rule.onNodeWithTag("smart-folder-remove").performClick()
        rule.waitForIdle()
        assertNull(layout.pages.flatMap { it.placed }.firstOrNull { it.item.id == "sf" })
    }

    @Test fun emptyGroupSaysNoApps() {
        show(hidden = setOf(signal, notes))
        open()
        rule.onNodeWithText("No apps").assertExists()
    }

    @Test fun badgeSumsMembers() {
        show(
            badges = mapOf(BadgeCounts.key("org.signal", 0) to 3, BadgeCounts.key("com.notes", 0) to 2),
            prefs = Prefs(badgeStyle = BadgeStyle.NUMERIC),
        )
        rule.onNodeWithTag("item-sf").assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Social, 5 notifications")))
    }

    @Test fun installsFromTheFlowShowOnHome() {
        val installs = MutableSharedFlow<NewInstall>(extraBufferCapacity = 1)
        val pack = ThemeRepository(ctx).load("ghostdeck")
        val put = mutableListOf<NewInstall>()
        rule.setContent {
            HomeScreen(
                state = HomeUiState(layout, apps, emptySet()),
                pack = pack, launcher = launcher, icons = FakeIcons(), homePresses = MutableSharedFlow(),
                onPageChanged = {}, onSwipeUp = {}, onSwipeDown = {}, onLayoutChange = {},
                newInstalls = installs, onPutInstallOnHome = { put += it },
            )
        }
        val n = NewInstall(apps.getValue(signal), "social", "Social")
        rule.runOnUiThread { installs.tryEmit(n) }
        rule.waitForIdle()
        rule.onNodeWithTag("install-snackbar").assertTextContains("Signal installed", substring = true)
        rule.onNodeWithTag("install-home").performClick()
        rule.waitForIdle()
        assertEquals(listOf(n), put)
        rule.onNodeWithTag("install-snackbar").assertDoesNotExist()
    }

    @Test fun tileHasOneTalkBackDescription() {
        show()
        rule.onNodeWithTag("item-sf").assertTextContains("Social")
        rule.onNodeWithTag("item-sf").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "smart folder, 2 apps"))
    }
}
