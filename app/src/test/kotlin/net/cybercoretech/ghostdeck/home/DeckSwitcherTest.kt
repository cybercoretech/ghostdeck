package net.cybercoretech.ghostdeck.home

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.emptyFlow
import net.cybercoretech.ghostdeck.decks.DeckTemplate
import net.cybercoretech.ghostdeck.model.HOME_DECK_ID
import net.cybercoretech.ghostdeck.model.Layout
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
class DeckSwitcherTest {
    @get:Rule val rule = createComposeRule()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val decks = listOf(
        DeckSummary("work", "Work", "💼", 0xFF60A5FAL, true),
        DeckSummary("car", "Car", "🚗", 0xFFFF4FD8L, true),
        DeckSummary(HOME_DECK_ID, "Home", "🏠", null, false),
    )
    private val calls = mutableListOf<String>()
    private var state by mutableStateOf(HomeUiState(Layout(), emptyMap(), emptySet(), decks = decks, activeDeckId = HOME_DECK_ID))

    @Before fun animationsOff() = RobolectricMotion.disableAnimations(ctx)

    private fun show(editing: Boolean = false) {
        state = state.copy(editing = editing)
        val pack = ThemeRepository(ctx).load("ghostdeck")
        rule.setContent {
            HomeScreen(
                state = state, pack = pack, launcher = FakeLauncher(), icons = FakeIcons(), homePresses = emptyFlow(),
                onPageChanged = {}, onSwipeUp = {}, onSwipeDown = {},
                onEmptyLongPress = { calls += "edit-mode" },
                decks = DeckCallbacks(
                    onSwitch = { calls += "switch:$it" },
                    onCreate = { t, c -> calls += "create:${t?.name}:$c" },
                    onEdit = { id, n, i, a -> calls += "edit:$id:$n:$i:${a?.let { java.lang.Long.toHexString(it) }}" },
                    onMove = { id, by -> calls += "move:$id:$by" },
                    onDelete = { calls += "delete:$it" },
                ),
            )
        }
        rule.waitForIdle()
    }

    private fun openSwitcher() {
        rule.onNodeWithTag("deck-chip").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("deck-switch").performClick()
        rule.waitForIdle()
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo().performClick()
        rule.waitForIdle()
    }

    private fun edit(id: String) {
        rule.onNodeWithTag("deck-row-$id").performTouchInput { longClick() }
        rule.waitForIdle()
    }

    @Test fun switcherListsDecksInPriorityOrderHomeLast() {
        show(); openSwitcher()
        val tops = decks.map { rule.onNodeWithTag("deck-row-${it.id}").fetchSemanticsNode().boundsInRoot.top }
        assertEquals(tops.sorted(), tops)
    }

    @Test fun tapSwitches() {
        show(); openSwitcher(); tap("deck-row-car")
        assertEquals(listOf("switch:car"), calls)
        rule.onAllNodesWithTag("deck-switcher").assertCountEquals(0)
    }

    @Test fun newDeckOffersTemplatesAndCopies() {
        show(); openSwitcher(); tap("deck-new")
        DeckTemplate.entries.forEach { rule.onNodeWithTag("deck-template-${it.name.lowercase()}").assertExists() }
        decks.forEach { rule.onNodeWithTag("deck-template-copy-${it.id}").assertExists() }
        tap("deck-template-car")
        openSwitcher(); tap("deck-new"); tap("deck-template-copy-work")
        assertEquals(listOf("create:CAR:null", "create:null:work"), calls)
    }

    @Test fun editorRenamesAndPicksIconAndAccent() {
        show(); openSwitcher(); edit("car")
        rule.onNodeWithTag("deck-editor-name").performTextReplacement("Truck")
        tap("deck-editor-icon-3")
        tap("deck-editor-accent-0")
        tap("deck-editor-save")
        val c = calls.single()
        assertTrue(c, c.startsWith("edit:car:Truck:"))
        assertEquals(DECK_ICONS[3], c.split(":")[3])
        assertEquals(java.lang.Long.toHexString(DECK_ACCENTS[0]), c.split(":")[4])
    }

    @Test fun editorMovesUpAndDown() {
        show(); openSwitcher(); edit("car")
        tap("deck-editor-up"); tap("deck-editor-down")
        assertEquals(listOf("move:car:-1", "move:car:1"), calls)
    }

    @Test fun deleteAsksThenDeletes() {
        show(); openSwitcher(); edit("car")
        tap("deck-editor-delete")
        assertTrue(calls.isEmpty())
        tap("deck-editor-delete-confirm")
        assertEquals(listOf("delete:car"), calls)
    }

    @Test fun homeHasNoDeleteOrMove() {
        show(); openSwitcher(); edit(HOME_DECK_ID)
        listOf("deck-editor-delete", "deck-editor-up", "deck-editor-down").forEach { rule.onAllNodesWithTag(it).assertCountEquals(0) }
    }

    @Test fun pinchOutOpensSwitcher() {
        show()
        rule.onNodeWithTag("page-grid").performTouchInput {
            pinch(center - Offset(20f, 0f), center - Offset(200f, 0f), center + Offset(20f, 0f), center + Offset(200f, 0f), 300)
        }
        rule.waitForIdle()
        rule.onNodeWithTag("deck-switcher").assertExists()
    }

    @Test fun pinchIgnoredInEditMode() {
        show(editing = true)
        rule.onNodeWithTag("page-grid").performTouchInput {
            pinch(center - Offset(20f, 0f), center - Offset(200f, 0f), center + Offset(20f, 0f), center + Offset(200f, 0f), 300)
        }
        rule.waitForIdle()
        rule.onAllNodesWithTag("deck-switcher").assertCountEquals(0)
    }

    @Test fun longPressInTheSwitcherDoesNotStartEditMode() {
        // Found on the tablet: long-pressing a deck row to edit it also put home into edit mode behind the sheet.
        show(); openSwitcher(); edit("car")
        rule.onNodeWithTag("deck-editor").assertExists()
        assertTrue(calls.toString(), "edit-mode" !in calls)
    }

    @Test fun longPressOnTheDeckSheetDoesNotStartEditMode() {
        show()
        rule.onNodeWithTag("deck-chip").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("deck-reason", useUnmergedTree = true).performTouchInput { longClick() }
        rule.waitForIdle()
        assertTrue(calls.toString(), "edit-mode" !in calls)
    }

    @Test fun blankNameCannotSave() {
        show(); openSwitcher(); edit("car")
        rule.onNodeWithTag("deck-editor-name").performTextReplacement("  ")
        rule.onNodeWithTag("deck-editor-save").assertIsNotEnabled()
    }
}
