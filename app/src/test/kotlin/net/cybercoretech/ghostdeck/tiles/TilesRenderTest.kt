package net.cybercoretech.ghostdeck.tiles

import android.content.Context
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.TileKind
import net.cybercoretech.ghostdeck.testutil.RobolectricMotion
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckTheme
import net.cybercoretech.ghostdeck.ui.theme.ThemeRepository
import net.cybercoretech.ghostdeck.widgets.WidgetContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class FakeSources(
    override val battery: Flow<BatteryInfo> = flowOf(BatteryInfo(83, charging = true, timeToFullMs = 45 * 60_000L)),
    override val nextAlarm: Flow<Long?> = flowOf(System.currentTimeMillis() + (7 * 60 + 5) * 60_000L + 30_000L),
    override val nextEvent: Flow<EventInfo?> = flowOf(EventInfo("Dentist", System.currentTimeMillis() + 3_600_000L, 0L, false)),
    override val system: Flow<SystemInfo> = flowOf(
        SystemInfo(64, false, 3_221_225_472L, 1_610_612_736L, 2_147_483_648L, 6_442_450_944L, 93_780_000L, NetworkKind.WIFI),
    ),
    private val calendar: Boolean = true,
) : TileSources {
    override fun clock(): Flow<Long> = flowOf(1_700_000_000_000L)
    override fun calendarGranted() = calendar
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TilesRenderTest {
    @get:Rule val rule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun animationsOff() = RobolectricMotion.disableAnimations(context)

    private val ctx = WidgetContext(DpSize(320.dp, 160.dp), pageVisible = true, reduceMotion = true, editing = false)

    private fun show(
        item: Item,
        sources: TileSources = FakeSources(),
        onRequestCalendar: () -> Unit = {},
        onNote: (String, String) -> Unit = { _, _ -> },
    ) = rule.setContent {
        GhostdeckTheme(ThemeRepository(context).load("ghostdeck")) {
            TileRenderer(sources, onRequestCalendar, onNote).Render(item, ctx, Modifier.testTag("tile"))
        }
    }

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

    @Test fun alarmRendersRelativeTime() {
        show(TileItem("a", TileKind.NEXT_ALARM))
        rule.onNodeWithText("in 7h 5m").assertIsDisplayed()
    }

    @Test fun alarmNoneSaysSo() {
        show(TileItem("a", TileKind.NEXT_ALARM), FakeSources(nextAlarm = flowOf(null)))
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

    @Test fun eventRendersTitle() {
        show(TileItem("e", TileKind.NEXT_EVENT))
        rule.onNodeWithText("Dentist").assertIsDisplayed()
    }

    @Test fun eventTileWithoutPermissionShowsGrantButton() {
        var asked = 0
        show(TileItem("e", TileKind.NEXT_EVENT), FakeSources(nextEvent = flowOf(null), calendar = false), onRequestCalendar = { asked++ })
        rule.onNodeWithText("Allow calendar").assertIsDisplayed().performClick()
        assertEquals(1, asked)
    }

    @Test fun systemTileShowsExactlyTheHonestSet() {
        show(TileItem("s", TileKind.SYSTEM))
        rule.onNodeWithText("64%").assertIsDisplayed()
        rule.onNodeWithText("3.0 GB used", substring = true).assertIsDisplayed()
        rule.onNodeWithText("1.5 GB free", substring = true).assertIsDisplayed()
        rule.onNodeWithText("2.0 GB", substring = true).assertIsDisplayed()
        rule.onNodeWithText("1d 2h 3m").assertIsDisplayed()
        rule.onNodeWithText("Wi-Fi").assertIsDisplayed()
    }
}
