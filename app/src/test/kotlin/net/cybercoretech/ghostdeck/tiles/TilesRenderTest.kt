package net.cybercoretech.ghostdeck.tiles

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.TileKind
import net.cybercoretech.ghostdeck.testutil.RobolectricMotion
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckTheme
import net.cybercoretech.ghostdeck.ui.theme.ThemeRepository
import net.cybercoretech.ghostdeck.widgets.WidgetContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Each flow counts how many collectors are live ([active]) and how many ever started ([started]). */
private class FakeSources(
    private val battery0: BatteryInfo = BatteryInfo(83, charging = true, timeToFullMs = 45 * 60_000L),
    private val alarm0: Long? = System.currentTimeMillis() + (7 * 60 + 5) * 60_000L + 30_000L,
    private val event0: EventInfo? = EventInfo("Dentist", System.currentTimeMillis() + 3_600_000L, 0L, false),
    private val system0: SystemInfo = SystemInfo(
        64, false, 3_221_225_472L, 1_610_612_736L, 2_147_483_648L, 6_442_450_944L, 93_780_000L, NetworkKind.WIFI,
    ),
    private val calendar: Boolean = true,
    private val clockValues: List<Long> = listOf(1_700_000_000_000L),
    /** Every clock() call yields a different value, like the real clock does. */
    private val distinctClock: Boolean = false,
) : TileSources {
    val active = AtomicInteger()
    val started = AtomicInteger()
    val clockCalls = AtomicInteger()

    private fun <T> held(values: List<T>): Flow<T> = flow {
        values.forEach { emit(it) }
        awaitCancellation()
    }.onStart {
        active.incrementAndGet()
        started.incrementAndGet()
    }.onCompletion { active.decrementAndGet() }

    override val battery = held(listOf(battery0))
    override val nextAlarm = held(listOf(alarm0))
    override val nextEvent = held(listOf(event0))
    override val system = held(listOf(system0))
    override fun clock(): Flow<Long> {
        val n = clockCalls.incrementAndGet()
        return held(if (distinctClock) listOf(1_700_000_000_000L + n * 60_000L) else clockValues)
    }
    override fun calendarGranted() = calendar
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TilesRenderTest {
    @get:Rule val rule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun animationsOff() = RobolectricMotion.disableAnimations(context)

    private fun ctxOf(w: Int, h: Int, visible: Boolean = true) =
        WidgetContext(DpSize(w.dp, h.dp), pageVisible = visible, reduceMotion = true, editing = false)

    private fun show(
        item: Item,
        sources: TileSources = FakeSources(),
        onRequestCalendar: () -> Unit = {},
        onNote: (String, String) -> Unit = { _, _ -> },
        w: Int = 320,
        h: Int = 160,
        fontScale: Float? = null,
        layoutW: Int = w,
        layoutH: Int = h,
    ) = rule.setContent {
        GhostdeckTheme(ThemeRepository(context).load("ghostdeck")) {
            val density = LocalDensity.current
            val d = if (fontScale == null) density else Density(density.density, fontScale)
            CompositionLocalProvider(LocalDensity provides d) {
                TileRenderer(sources, onRequestCalendar, onNote)
                    .Render(item, ctxOf(w, h), Modifier.size(layoutW.dp, layoutH.dp).testTag("tile"))
            }
        }
    }

    private fun description(): String =
        rule.onNodeWithTag("tile").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString(" ")

    @Test fun clockRendersTime() {
        show(TileItem("c", TileKind.CLOCK))
        rule.onNodeWithText(TileFormat.time(1_700_000_000_000L)).assertIsDisplayed()
    }

    @Test fun clockTerminalStyleUsesMono() {
        show(TileItem("c", TileKind.CLOCK, style = "terminal"))
        assertEquals(true, rule.onNodeWithTag("tile").fetchSemanticsNode().config[TileMonoKey])
    }

    @Test fun clockDefaultStyleIsNotMono() {
        show(TileItem("c", TileKind.CLOCK))
        assertEquals(false, rule.onNodeWithTag("tile").fetchSemanticsNode().config[TileMonoKey])
    }

    @Test fun clockFlowIsCreatedAndCollectedOnce() {
        val sources = FakeSources(distinctClock = true)
        show(TileItem("c", TileKind.CLOCK), sources)
        rule.waitForIdle()
        assertEquals(1, sources.clockCalls.get())
        assertEquals(1, sources.started.get())
        rule.onNodeWithText(TileFormat.time(1_700_000_000_000L + 60_000L)).assertIsDisplayed()
    }

    @Test fun alarmRendersRelativeTime() {
        show(TileItem("a", TileKind.NEXT_ALARM))
        rule.onNodeWithText("in 7h 5m").assertIsDisplayed()
    }

    @Test fun alarmNoneSaysSo() {
        show(TileItem("a", TileKind.NEXT_ALARM), FakeSources(alarm0 = null))
        rule.onNodeWithText("No alarm set").assertIsDisplayed()
    }

    @Test fun batteryRendersLevelAndCharging() {
        show(TileItem("b", TileKind.BATTERY))
        rule.onNodeWithText("83%").assertIsDisplayed()
        rule.onNodeWithText("Charging", substring = true).assertIsDisplayed()
    }

    @Test fun noteRendersTextAndReportsNothingUntilEdited() {
        val seen = mutableListOf<Pair<String, String>>()
        show(TileItem("n", TileKind.QUICK_NOTE, note = "buy milk"), onNote = { id, t -> seen += id to t })
        rule.onNodeWithText("buy milk").assertIsDisplayed()
        assertTrue(seen.isEmpty())
    }

    @Test fun quickNoteDebouncesAndFlushesOnDispose() {
        val seen = mutableListOf<Pair<String, String>>()
        var visible by mutableStateOf(true)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            GhostdeckTheme(ThemeRepository(context).load("ghostdeck")) {
                if (visible) {
                    TileRenderer(FakeSources(), {}, { id, t -> seen += id to t })
                        .Render(TileItem("n", TileKind.QUICK_NOTE, note = "buy milk"), ctxOf(320, 160), Modifier.size(320.dp, 160.dp))
                }
            }
        }
        rule.mainClock.advanceTimeByFrame()
        rule.onNodeWithText("buy milk").performTextReplacement("first")
        rule.mainClock.advanceTimeBy(300)
        assertTrue("not before the pause", seen.isEmpty())
        rule.mainClock.advanceTimeBy(500)
        assertEquals(listOf("n" to "first"), seen)

        rule.onNodeWithText("first").performTextReplacement("second")
        rule.mainClock.advanceTimeBy(100)
        assertEquals(1, seen.size)
        rule.runOnUiThread { visible = false }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(listOf("n" to "first", "n" to "second"), seen)
    }

    @Test fun noteHasALabelForTalkBack() {
        show(TileItem("n", TileKind.QUICK_NOTE, note = "buy milk"))
        val labelled = rule.onAllNodesWithText("buy milk").fetchSemanticsNodes()
            .any { SemanticsProperties.ContentDescription in it.config && it.config[SemanticsProperties.ContentDescription].contains("Quick note") }
        assertTrue(labelled)
    }

    @Test fun eventRendersTitle() {
        show(TileItem("e", TileKind.NEXT_EVENT))
        rule.onNodeWithText("Dentist").assertIsDisplayed()
    }

    @Test fun eventTileWithoutPermissionShowsGrantButton() {
        var asked = 0
        show(TileItem("e", TileKind.NEXT_EVENT), FakeSources(event0 = null, calendar = false), onRequestCalendar = { asked++ })
        rule.onNodeWithText("Allow calendar").assertIsDisplayed().performClick()
        assertEquals(1, asked)
    }

    @Test fun systemTileShowsExactlyTheHonestSet() {
        show(TileItem("s", TileKind.SYSTEM), layoutW = 800, layoutH = 1200)
        rule.onNodeWithText("64%", substring = true).assertIsDisplayed()
        rule.onNodeWithText("3.0 GB used", substring = true).assertIsDisplayed()
        rule.onNodeWithText("1.5 GB free", substring = true).assertIsDisplayed()
        rule.onNodeWithText("2.0 GB", substring = true).assertIsDisplayed()
        rule.onNodeWithText("1d 2h 3m", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Wi-Fi", substring = true).assertIsDisplayed()
    }

    private fun rows(w: Int, h: Int): Set<String> {
        // The size class comes from ctx; the real box is large because Robolectric's font metrics are oversized.
        show(TileItem("s", TileKind.SYSTEM), w = w, h = h, layoutW = 800, layoutH = 1200)
        return listOf("Battery", "Storage", "RAM in use", "Uptime", "Network").filter {
            rule.onAllNodesWithText(it, substring = true).fetchSemanticsNodes().isNotEmpty()
        }.toSet()
    }

    @Test fun systemTile4x2ShowsAllRows() =
        assertEquals(setOf("Battery", "Storage", "RAM in use", "Uptime", "Network"), rows(320, 170))

    @Test fun systemTile2x2ShowsFourRows() =
        assertEquals(setOf("Battery", "Storage", "RAM in use", "Network"), rows(170, 170))

    @Test fun systemTile2x1And4x1ShowBatteryAndNetwork() =
        assertEquals(setOf("Battery", "Network"), rows(320, 80))

    @Test fun systemTile1x1ShowsBatteryOnly() = assertEquals(setOf("Battery"), rows(80, 80))

    // Robolectric's text metrics are not a device's (widths collapse), so this checks height overflow and that
    // every drawn text stays inside the tile.
    @Test fun systemTileAt200PercentFontShowsNoClippedText() {
        show(TileItem("s", TileKind.SYSTEM), w = 320, h = 170, fontScale = 2f)
        val tile = rule.onNodeWithTag("tile").fetchSemanticsNode().boundsInRoot
        val texts = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
        val rowNodes = texts.filter { n -> SemanticsActions.GetTextLayoutResult in n.config }
        assertTrue(rowNodes.isNotEmpty())
        rowNodes.forEach { n ->
            val out = mutableListOf<TextLayoutResult>()
            n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
            out.forEach { assertFalse("height overflow", it.didOverflowHeight) }
            val b = n.boundsInRoot
            assertTrue("inside tile: $b vs $tile", b.top >= tile.top - 1 && b.bottom <= tile.bottom + 1 && b.left >= tile.left - 1 && b.right <= tile.right + 1)
        }
    }

    @Test fun pageNotVisibleStopsCollection() {
        val sources = FakeSources()
        rule.setContent {
            GhostdeckTheme(ThemeRepository(context).load("ghostdeck")) {
                Column {
                    listOf(TileKind.CLOCK, TileKind.NEXT_ALARM, TileKind.BATTERY, TileKind.NEXT_EVENT, TileKind.SYSTEM).forEach {
                        TileRenderer(sources).Render(TileItem(it.name, it), ctxOf(320, 160, visible = false), Modifier.size(320.dp, 160.dp))
                    }
                }
            }
        }
        rule.waitForIdle()
        assertEquals(0, sources.started.get())
        assertEquals(0, sources.active.get())
    }

    @Test fun visibilityFlipStopsAndResumesCollection() {
        val sources = FakeSources()
        var visible by mutableStateOf(true)
        rule.setContent {
            GhostdeckTheme(ThemeRepository(context).load("ghostdeck")) {
                TileRenderer(sources).Render(TileItem("b", TileKind.BATTERY), ctxOf(320, 160, visible), Modifier.size(320.dp, 160.dp))
            }
        }
        rule.waitForIdle()
        assertEquals(1, sources.active.get())
        visible = false
        rule.waitForIdle()
        assertEquals(0, sources.active.get())
        visible = true
        rule.waitForIdle()
        assertEquals(1, sources.active.get())
    }

    @Test fun disposeStopsCollection() {
        val sources = FakeSources()
        var shown by mutableStateOf(true)
        rule.setContent {
            GhostdeckTheme(ThemeRepository(context).load("ghostdeck")) {
                if (shown) {
                    Column {
                        listOf(TileKind.CLOCK, TileKind.NEXT_ALARM, TileKind.BATTERY, TileKind.NEXT_EVENT, TileKind.SYSTEM).forEach {
                            TileRenderer(sources).Render(TileItem(it.name, it), ctxOf(320, 160), Modifier.size(320.dp, 160.dp))
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        assertEquals(5, sources.active.get())
        shown = false
        rule.waitForIdle()
        assertEquals(0, sources.active.get())
    }

    @Test fun tilesHaveMeaningfulMergedDescriptions() {
        show(TileItem("b", TileKind.BATTERY))
        assertTrue(description(), description().contains("Battery 83 percent, Charging"))
    }

    @Test fun systemDescriptionNamesEveryValue() {
        show(TileItem("s", TileKind.SYSTEM), w = 80, h = 80)
        val d = description()
        listOf("64 percent", "3.0 GB used", "1.5 GB free", "1d 2h 3m", "Wi-Fi").forEach { assertTrue("$it in $d", d.contains(it)) }
    }

    @Test fun alarmAndEventDescriptions() {
        show(TileItem("a", TileKind.NEXT_ALARM))
        assertTrue(description(), description().contains("Next alarm in 7h 5m"))
    }
}
