package net.cybercoretech.ghostdeck

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import net.cybercoretech.ghostdeck.data.ConfigStore
import net.cybercoretech.ghostdeck.data.LoadResult
import net.cybercoretech.ghostdeck.model.Deck
import net.cybercoretech.ghostdeck.model.GhostdeckConfig
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.Prefs
import net.cybercoretech.ghostdeck.model.StackItem
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.TileKind
import net.cybercoretech.ghostdeck.model.activeDeck
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * The M2 widget loop on a device: add a Clock tile from the picker, drop a Battery tile onto it to make
 * a stack, then swipe the stack on home. Run with animations off
 * (`adb shell settings put global animator_duration_scale 0`) so the pager and sheets settle.
 * The device's own config is backed up before the run and restored after it.
 */
@RunWith(AndroidJUnit4::class)
class WidgetSmokeTest {
    private val store = ConfigStore(File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "config"))

    private val seed = object : ExternalResource() {
        private var backup: String? = null

        override fun before() {
            backup = store.file.takeIf { it.exists() }?.readText()
            store.save(
                GhostdeckConfig(
                    decks = listOf(Deck("home", "Home", "home", layout = Layout())),
                    activeDeckId = "home",
                    prefs = Prefs(onboardingDone = true),
                ),
            )
        }

        override fun after() {
            val saved = backup
            if (saved == null) store.file.delete() else store.file.writeText(saved)
        }
    }

    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val chain: RuleChain = RuleChain.outerRule(seed).around(compose)

    /** The last complete save; reads never see a half-written file (saves rename into place). */
    private fun savedLayout(): Layout? = (store.load() as? LoadResult.Loaded)?.config?.activeDeck()?.layout

    private fun topLevelItems(): List<Item> = savedLayout()?.pages?.flatMap { it.placed }?.map { it.item }.orEmpty()

    private fun waitForTile(kind: TileKind): TileItem {
        compose.waitUntil(10_000) { topLevelItems().any { it is TileItem && it.kind == kind } }
        return topLevelItems().filterIsInstance<TileItem>().first { it.kind == kind }
    }

    private fun waitForStack(vararg ids: String): StackItem {
        fun found() = topLevelItems().filterIsInstance<StackItem>().firstOrNull { s -> ids.all { id -> s.members.any { it.id == id } } }
        compose.waitUntil(10_000) { found() != null }
        return found() ?: error("stack of ${ids.toList()} never appeared")
    }

    /** Holds a finger down on [fromTag] past the long-press timeout, drags it onto [toTag] and lifts. */
    private fun longPressAndDrag(fromTag: String, toTag: String) {
        val from = compose.onNodeWithTag(fromTag).getBoundsInRoot()
        val to = compose.onNodeWithTag(toTag).getBoundsInRoot()
        val by = with(compose.density) {
            Offset(
                ((to.left + to.right) / 2 - (from.left + from.right) / 2).toPx(),
                ((to.top + to.bottom) / 2 - (from.top + from.bottom) / 2).toPx(),
            )
        }
        // Each performTouchInput flushes its events, so the clock moves between the calls.
        compose.onNodeWithTag(fromTag).performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(800)
        compose.onNodeWithTag(fromTag).performTouchInput { moveBy(by / 2f) }
        compose.onNodeWithTag(fromTag).performTouchInput { moveBy(by / 2f) }
        compose.onNodeWithTag(fromTag).performTouchInput { up() }
    }

    private fun addTile(kind: TileKind): TileItem {
        compose.onNodeWithTag("edit-add-widgets").performClick()
        compose.onNodeWithTag("widget-picker").assertIsDisplayed()
        compose.onNodeWithTag("widget-tile-${kind.name}").performClick()
        return waitForTile(kind)
    }

    @Test fun clockTileThenBatteryStackAndSwipe() {
        // Long-press empty space to enter edit mode.
        compose.onNodeWithTag("page-grid").performTouchInput { down(Offset(width * 0.5f, height * 0.7f)) }
        compose.mainClock.advanceTimeBy(800)
        compose.onNodeWithTag("page-grid").performTouchInput { up() }
        compose.onNodeWithTag("edit-bar").assertIsDisplayed()

        val clock = addTile(TileKind.CLOCK)
        compose.onNodeWithTag("widget-${clock.id}").assertIsDisplayed()

        val battery = addTile(TileKind.BATTERY)
        compose.onNodeWithTag("widget-${battery.id}").assertIsDisplayed()

        // Dropping one widget onto another makes a stack of both.
        longPressAndDrag("widget-${battery.id}", "widget-${clock.id}")
        val stack = waitForStack(clock.id, battery.id)
        compose.onNodeWithTag("widget-${stack.id}").assertIsDisplayed()
        assertEquals("the target stays the first member", listOf(clock.id, battery.id), stack.members.map { it.id })

        // Home, not edit mode: the stack shows its first member and a swipe cycles it.
        compose.onNodeWithTag("edit-done").performClick()
        compose.onNodeWithTag("shownMember:${clock.id}").assertIsDisplayed()
        compose.onNodeWithTag("stackDots").assertContentDescriptionEquals("Widget stack, 1 of 2")
        compose.onNodeWithTag("widget-${stack.id}").performTouchInput {
            // Stays inside the widget: a default swipeUp() spans the node's bottom-to-top, which on this tablet
            // reached the system's gesture area and sent home instead.
            swipe(start = center, end = center + Offset(0f, -120f), durationMillis = 200)
        }
        compose.onNodeWithTag("shownMember:${battery.id}").assertIsDisplayed()
        compose.onNodeWithTag("stackDots").assertContentDescriptionEquals("Widget stack, 2 of 2")
    }
}
