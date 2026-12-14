package net.cybercoretech.ghostdeck.widgets

import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import net.cybercoretech.ghostdeck.model.AppWidgetItem
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.Page
import net.cybercoretech.ghostdeck.model.Placed
import net.cybercoretech.ghostdeck.model.Purpose
import net.cybercoretech.ghostdeck.model.StackItem
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.TileKind
import net.cybercoretech.ghostdeck.model.cell
import net.cybercoretech.ghostdeck.model.findItem
import net.cybercoretech.ghostdeck.testutil.FakeTileSources
import net.cybercoretech.ghostdeck.testutil.FakeWidgetSource
import net.cybercoretech.ghostdeck.testutil.RobolectricMotion
import net.cybercoretech.ghostdeck.testutil.TestSignals
import net.cybercoretech.ghostdeck.tiles.TileRenderer
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckTheme
import net.cybercoretech.ghostdeck.ui.theme.ThemeRepository
import net.cybercoretech.ghostdeck.void.LocalRelevance
import net.cybercoretech.ghostdeck.widgets.host.AppWidgetRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetWiringTest {
    @get:Rule val rule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val changes = mutableListOf<(Layout) -> Layout>()

    @Before fun animationsOff() = RobolectricMotion.disableAnimations(context)

    private fun registry(source: FakeWidgetSource = FakeWidgetSource()) = buildWidgetRegistry(
        source = source, tiles = FakeTileSources(), signals = TestSignals(),
        purposeOf = { Purpose.TOOLS }, clock = { 0L }, onLayoutChange = { changes += it },
    )

    private val aw = AppWidgetItem("w", 7, "com.example/.W", 0L)
    private val tile = TileItem("t", TileKind.CLOCK)
    private val stack = StackItem("s", listOf(TileItem("s1", TileKind.CLOCK), TileItem("s2", TileKind.BATTERY)))

    @Test fun everyWidgetKindHasItsRenderer() {
        val r = registry()
        assertTrue(r.renderer(aw) is AppWidgetRenderer)
        assertTrue(r.renderer(tile) is TileRenderer)
        assertTrue(r.renderer(stack) is StackRenderer)
        assertTrue(r.relevance is LocalRelevance)
    }

    @Test fun unavailableWidgetRemoveIsALayoutTransform() {
        val r = registry(FakeWidgetSource(present = false))
        rule.setContent {
            GhostdeckTheme(ThemeRepository(context).load("ghostdeck")) {
                WidgetSlot(aw, WidgetContext(DpSize(160.dp, 80.dp), true, true, false), r)
            }
        }
        rule.onNodeWithText("Remove").performClick()
        val layout = Layout(pages = listOf(Page(listOf(Placed(aw, cell(0, 0, 2, 1))))))
        assertNull(changes.single()(layout).findItem("w"))
    }

    @Test fun stackSwipeIsPersistedAsShownIndex() {
        val r = registry()
        rule.setContent {
            GhostdeckTheme(ThemeRepository(context).load("ghostdeck")) {
                WidgetSlot(stack, WidgetContext(DpSize(200.dp, 200.dp), true, true, false), r, Modifier.size(200.dp).testTag("stack"))
            }
        }
        rule.onNodeWithTag("stack").performTouchInput { swipeUp() }
        val layout = Layout(pages = listOf(Page(listOf(Placed(stack, cell(0, 0, 2, 2))))))
        assertEquals(1, (changes.single()(layout).findItem("s") as StackItem).shownIndex)
    }
}
