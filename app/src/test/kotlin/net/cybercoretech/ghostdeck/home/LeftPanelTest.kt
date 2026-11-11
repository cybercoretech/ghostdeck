package net.cybercoretech.ghostdeck.home

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import net.cybercoretech.ghostdeck.ui.theme.LocalMotionPolicy
import net.cybercoretech.ghostdeck.ui.theme.MotionPolicy
import net.cybercoretech.ghostdeck.ui.theme.HAUNT_MS
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.MutableStateFlow
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.TileKind
import net.cybercoretech.ghostdeck.model.WidgetVisibility
import net.cybercoretech.ghostdeck.testutil.RobolectricMotion
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckTheme
import net.cybercoretech.ghostdeck.ui.theme.ThemeRepository
import net.cybercoretech.ghostdeck.widgets.Relevance
import net.cybercoretech.ghostdeck.widgets.RelevanceSource
import net.cybercoretech.ghostdeck.widgets.WidgetContext
import net.cybercoretech.ghostdeck.widgets.WidgetRegistry
import net.cybercoretech.ghostdeck.widgets.WidgetRenderer
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LeftPanelTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun animationsOff() = RobolectricMotion.disableAnimations(context)

    private val label = object : WidgetRenderer {
        @Composable
        override fun Render(item: Item, ctx: WidgetContext, modifier: Modifier) {
            Box(modifier) { Text("tile ${item.id}") }
        }
    }
    private val relevant = MutableStateFlow(Relevance(false, null))
    private val registry = WidgetRegistry().also {
        it.register(TileItem::class, label)
        it.relevance = RelevanceSource { item -> if (item.id == "void") relevant else MutableStateFlow(Relevance(true, null)) }
    }
    private val a = TileItem("a", TileKind.CLOCK)
    private val v = TileItem("void", TileKind.NEXT_EVENT, visibility = WidgetVisibility.VOID)
    private val c = TileItem("c", TileKind.BATTERY)
    private var closed = 0

    private fun policy(reduce: Boolean) = object : MotionPolicy {
        override val reduceMotion = reduce
        override val powerSave = false
    }

    private fun show(items: List<Item>, reduce: Boolean = true) = rule.setContent {
        CompositionLocalProvider(LocalMotionPolicy provides policy(reduce)) {
            GhostdeckTheme(ThemeRepository(context).load("ghostdeck")) {
                LeftPanel(items, registry, onClose = { closed++ })
            }
        }
    }

    @Test fun rendersGivenItems() {
        show(listOf(a, c))
        rule.onNodeWithText("tile a").assertIsDisplayed()
        rule.onNodeWithText("tile c").assertIsDisplayed()
    }

    @Test fun voidWidgetHiddenKeepsCellReserved() {
        show(listOf(a, v, c))
        rule.onNodeWithText("tile void").assertDoesNotExist()
        rule.onNodeWithTag("panelSlot:void").assertExists()
        val before = rule.onNodeWithText("tile c").getUnclippedBoundsInRoot().top
        relevant.value = Relevance(true, "surfaced because a meeting is under 15 min away")
        rule.waitForIdle()
        rule.onNodeWithText("tile void").assertIsDisplayed()
        rule.onNodeWithText("surfaced because a meeting is under 15 min away").assertIsDisplayed()
        assertEquals(before, rule.onNodeWithText("tile c").getUnclippedBoundsInRoot().top)
    }

    @Test fun backCloses() {
        show(listOf(a))
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals(1, closed)
    }

    @Test fun voidWidgetFadesOutWhenNoLongerRelevant() {
        relevant.value = Relevance(true, "surfaced because a meeting is under 15 min away")
        rule.mainClock.autoAdvance = false
        show(listOf(a, v, c), reduce = false)
        rule.mainClock.advanceTimeBy(HAUNT_MS + 100L)
        rule.onNodeWithText("tile void").assertExists()
        val before = rule.onNodeWithText("tile c").getUnclippedBoundsInRoot().top
        relevant.value = Relevance(false, null)
        rule.mainClock.advanceTimeBy(HAUNT_MS / 2L)
        rule.onNodeWithText("tile void").assertExists()
        rule.onNodeWithText("surfaced because a meeting is under 15 min away").assertExists()
        rule.mainClock.advanceTimeBy(HAUNT_MS + 100L)
        rule.onNodeWithText("tile void").assertDoesNotExist()
        rule.onNodeWithTag("panelSlot:void").assertExists()
        assertEquals(before, rule.onNodeWithText("tile c").getUnclippedBoundsInRoot().top)
    }

    @Test fun signalsNotCollectedWhenStopped() {
        var active = 0
        registry.relevance = RelevanceSource {
            flow {
                active++
                try { emit(Relevance(true, null)); awaitCancellation() } finally { active-- }
            }
        }
        show(listOf(v))
        rule.waitForIdle()
        assertEquals(1, active)
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.waitForIdle()
        assertEquals(0, active)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitForIdle()
        assertEquals(1, active)
    }
}
