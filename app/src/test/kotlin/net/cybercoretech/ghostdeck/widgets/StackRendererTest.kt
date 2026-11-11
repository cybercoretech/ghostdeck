package net.cybercoretech.ghostdeck.widgets

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.StackItem
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.TileKind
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
class StackRendererTest {
    @get:Rule val rule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun animationsOff() = RobolectricMotion.disableAnimations(context)

    private val ctx = WidgetContext(DpSize(160.dp, 160.dp), pageVisible = true, reduceMotion = true, editing = false)
    private val members: List<Item> = (0 until 4).map { TileItem("m$it", TileKind.CLOCK) }

    /** Counts how many members are in the composition at once. */
    private class Counting : WidgetRenderer {
        val live = mutableSetOf<String>()
        var maxLive = 0

        @Composable
        override fun Render(item: Item, ctx: WidgetContext, modifier: Modifier) {
            DisposableEffect(item.id) {
                live += item.id; maxLive = maxOf(maxLive, live.size)
                onDispose { live -= item.id }
            }
            Box(modifier) { Text(item.id) }
        }
    }

    private val counting = Counting()
    private val reported = mutableListOf<Pair<String, Int>>()
    private val registry = WidgetRegistry().also { it.register(TileItem::class, counting) }

    private fun show(stack: StackItem) {
        registry.register(StackItem::class, StackRenderer(registry) { id, i -> reported += id to i })
        rule.setContent {
            GhostdeckTheme(ThemeRepository(context).load("ghostdeck")) {
                WidgetSlot(stack, ctx, registry, Modifier.size(160.dp).testTag("stack"))
            }
        }
    }

    private fun SemanticsNodeInteraction.described() = fetchSemanticsNode().config[SemanticsProperties.ContentDescription].first()

    /** The shown member is the one node tagged "shownMember:<id>"; the id is never a content description. */
    private fun shownId(): String {
        val ids = members.map { it.id }.filter { rule.onAllNodesWithTag("shownMember:$it").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, ids.size)
        return ids.single()
    }

    @Test fun swipeUpCyclesAndReportsIndex() {
        show(StackItem("s", members))
        assertEquals("m0", shownId())
        rule.onNodeWithTag("stack").performTouchInput { swipeUp() }
        rule.waitForIdle()
        assertEquals("m1", shownId())
        assertEquals(listOf("s" to 1), reported)
        assertEquals("Widget stack, 2 of 4", rule.onNodeWithTag("stackDots").described())
    }

    @Test fun dotsShowPosition() {
        show(StackItem("s", members, shownIndex = 2))
        assertEquals(4, rule.onAllNodesWithTag("stackDot").fetchSemanticsNodes().size)
        assertEquals("Widget stack, 3 of 4", rule.onNodeWithTag("stackDots").described())
    }

    @Test fun onlyShownAndNeighbourComposed() {
        show(StackItem("s", members))
        rule.waitForIdle()
        assertEquals(2, counting.live.size)
        rule.onNodeWithTag("stack").performTouchInput { swipeUp() }
        rule.waitForIdle()
        assertTrue("max live ${counting.maxLive}", counting.maxLive <= 2)
        assertTrue(counting.live.size <= 2)
    }

    @Test fun pinnedStackDoesNotCycle() {
        show(StackItem("s", members, shownIndex = 1, pinned = true))
        rule.onNodeWithTag("stack").performTouchInput { swipeUp() }
        rule.waitForIdle()
        assertEquals("m1", shownId())
        assertTrue(reported.isEmpty())
    }
}
