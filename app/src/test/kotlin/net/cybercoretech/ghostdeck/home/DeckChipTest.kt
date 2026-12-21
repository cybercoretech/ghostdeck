package net.cybercoretech.ghostdeck.home

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.emptyFlow
import net.cybercoretech.ghostdeck.model.DeckPin
import net.cybercoretech.ghostdeck.model.DeckSwitch
import net.cybercoretech.ghostdeck.model.HOME_DECK_ID
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.PinAt
import net.cybercoretech.ghostdeck.model.PinForever
import net.cybercoretech.ghostdeck.model.PinNextChange
import net.cybercoretech.ghostdeck.model.PinUntil
import net.cybercoretech.ghostdeck.model.Prefs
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
class DeckChipTest {
    @get:Rule val rule = createComposeRule()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val car = DeckSummary("car", "Car", "🚗", 0xFFFF4FD8L, hasRules = false)
    private val home = DeckSummary(HOME_DECK_ID, "Home", "🏠", null, hasRules = false)
    private val pins = mutableListOf<Pair<String, PinUntil>>()
    private var unpinned = 0
    private var announced = 0
    private var state by mutableStateOf(HomeUiState(Layout(), emptyMap(), emptySet()))

    @Before fun animationsOff() = RobolectricMotion.disableAnimations(ctx)

    private fun show(s: HomeUiState) {
        state = s
        val pack = ThemeRepository(ctx).load("ghostdeck")
        rule.setContent {
            HomeScreen(
                state = state, pack = pack, launcher = FakeLauncher(), icons = FakeIcons(), homePresses = emptyFlow(),
                onPageChanged = {}, onSwipeUp = {}, onSwipeDown = {},
                decks = DeckCallbacks(
                    onPin = { id, u -> pins += id to u },
                    onUnpin = { unpinned++ },
                    onAnnounced = { announced++; state = state.copy(announcement = null) },
                ),
            )
        }
        rule.waitForIdle()
    }

    private fun onCar(
        reason: String = "Picked by you",
        pinned: DeckPin? = null,
        history: List<DeckSwitch> = emptyList(),
        rules: Boolean = false,
        prefs: Prefs = Prefs(),
    ) = HomeUiState(
        Layout(), emptyMap(), emptySet(), prefs = prefs,
        decks = listOf(car.copy(hasRules = rules), home), activeDeckId = "car", deckReason = reason, pinned = pinned, deckHistory = history,
    )

    private fun openSheet() {
        rule.onNodeWithTag("deck-chip").performClick()
        rule.waitForIdle()
    }

    @Test fun chipHiddenWithOneDeck() {
        show(HomeUiState(Layout(), emptyMap(), emptySet(), decks = listOf(home)))
        rule.onAllNodesWithTag("deck-chip").assertCountEquals(0)
    }

    @Test fun chipHiddenWhenPrefOff() {
        show(onCar(prefs = Prefs(deckChip = false)))
        rule.onAllNodesWithTag("deck-chip").assertCountEquals(0)
    }

    @Test fun chipShowsActiveDeck() {
        show(onCar())
        rule.onNodeWithTag("deck-chip", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("deck-chip-label", useUnmergedTree = true).assertTextContains("🚗 Car")
    }

    @Test fun chipOpensSheetWithReason() {
        show(onCar())
        openSheet()
        rule.onNodeWithTag("deck-sheet").assertExists()
        rule.onNodeWithTag("deck-reason", useUnmergedTree = true).assertTextContains("Picked by you")
    }

    @Test fun pinRowsCallBack() {
        show(onCar())
        val before = System.currentTimeMillis()
        openSheet(); rule.onNodeWithTag("deck-pin-1h").performClick(); rule.waitForIdle()
        openSheet(); rule.onNodeWithTag("deck-pin-next").performClick(); rule.waitForIdle()
        openSheet(); rule.onNodeWithTag("deck-pin-forever").performClick(); rule.waitForIdle()
        assertEquals(listOf("car", "car", "car"), pins.map { it.first })
        val at = (pins[0].second as PinAt).millis
        assertTrue(at in before + 3_600_000..System.currentTimeMillis() + 3_600_000)
        assertEquals(PinNextChange(emptySet()), pins[1].second)
        assertEquals(PinForever, pins[2].second)
    }

    @Test fun unpinOnlyWhilePinned() {
        show(onCar())
        openSheet()
        rule.onAllNodesWithTag("deck-unpin").assertCountEquals(0)
        state = onCar(reason = "Pinned until you unpin", pinned = DeckPin("car", PinForever, 0))
        rule.waitForIdle()
        rule.onNodeWithTag("deck-unpin").performClick()
        assertEquals(1, unpinned)
    }

    @Test fun historyListsNewestFirst() {
        val h = listOf(DeckSwitch(2_000, HOME_DECK_ID, "car", "Picked by you"), DeckSwitch(1_000, "car", HOME_DECK_ID, "Home is the default"))
        show(onCar(history = h))
        openSheet()
        rule.onNodeWithTag("deck-history-0", useUnmergedTree = true).assertTextContains("Home → Car · Picked by you", substring = true)
        rule.onNodeWithTag("deck-history-1", useUnmergedTree = true).assertTextContains("Car → Home", substring = true)
    }

    @Test fun rulesNoteWhenDeckHasRules() {
        show(onCar())
        openSheet()
        rule.onAllNodesWithTag("deck-rules-note").assertCountEquals(0)
        state = onCar(rules = true)
        rule.waitForIdle()
        rule.onNodeWithTag("deck-rules-note", useUnmergedTree = true).assertExists()
    }

    @Test fun announcementIsALiveRegionAndClears() {
        show(onCar().copy(announcement = "Car deck. Picked by you."))
        // Held long enough for TalkBack to read it, then cleared.
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(0, announced)
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        assertEquals(1, announced)
        rule.onAllNodesWithTag("deck-announce", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun announcementNodeIsPolite() {
        // Before the callback clears it, the node exists as a polite live region with the text.
        state = onCar().copy(announcement = "Car deck. Picked by you.")
        val pack = ThemeRepository(ctx).load("ghostdeck")
        rule.setContent {
            HomeScreen(
                state = state, pack = pack, launcher = FakeLauncher(), icons = FakeIcons(), homePresses = emptyFlow(),
                onPageChanged = {}, onSwipeUp = {}, onSwipeDown = {},
            )
        }
        rule.onNodeWithTag("deck-announce", useUnmergedTree = true)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
            .assertTextContains("Car deck. Picked by you.")
    }

    @Test fun chipHasOneTalkBackDescription() {
        show(onCar())
        rule.onNodeWithTag("deck-chip").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Car deck. Picked by you. Opens deck details")),
        )
    }
}
