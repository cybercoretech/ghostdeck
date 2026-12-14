package net.cybercoretech.ghostdeck.widgets.host

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import net.cybercoretech.ghostdeck.model.AppWidgetItem
import net.cybercoretech.ghostdeck.testutil.RobolectricMotion
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckTheme
import net.cybercoretech.ghostdeck.ui.theme.ThemeRepository
import net.cybercoretech.ghostdeck.widgets.WidgetContext
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class FakeSource(var present: Boolean) : WidgetViewSource {
    var created: AppWidgetHostView? = null
    override fun hasProvider(id: Int) = present
    override fun createView(context: Context, id: Int): AppWidgetHostView =
        AppWidgetHostView(context).also { created = it }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppWidgetRendererTest {
    @get:Rule val rule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun animationsOff() = RobolectricMotion.disableAnimations(context)

    private val item = AppWidgetItem("w1", 5, "com.example/com.example.W", 0L)

    private fun show(source: WidgetViewSource, visible: Boolean, onRemove: (String) -> Unit = {}) = rule.setContent {
        GhostdeckTheme(ThemeRepository(context).load("ghostdeck")) {
            AppWidgetRenderer(source, onRemove).Render(
                item,
                WidgetContext(DpSize(160.dp, 80.dp), pageVisible = visible, reduceMotion = true, editing = false),
                Modifier,
            )
        }
    }

    @Test fun providerRemovedShowsUnavailableFrame() {
        var removed: String? = null
        show(FakeSource(false), true) { removed = it }
        rule.onNodeWithText("Widget unavailable").assertExists()
        rule.onNodeWithText("Remove").performClick()
        assertEquals("w1", removed)
    }

    @Test fun hiddenWhenPageNotVisible() {
        val src = FakeSource(true)
        show(src, visible = false)
        rule.waitForIdle()
        assertEquals(View.INVISIBLE, src.created!!.visibility)
    }

    private class SizeView(context: Context) : AppWidgetHostView(context) {
        val options = mutableListOf<android.os.Bundle>()
        override fun updateAppWidgetOptions(options: android.os.Bundle) { this.options += android.os.Bundle(options) }
    }

    private class SizeSource : WidgetViewSource {
        lateinit var view: SizeView
        override fun hasProvider(id: Int) = true
        override fun createView(context: Context, id: Int): AppWidgetHostView = SizeView(context).also { view = it }
    }

    @Test fun widgetIsToldItsSizeOnPlacementAndOnResize() {
        val src = SizeSource()
        var size by androidx.compose.runtime.mutableStateOf(DpSize(160.dp, 80.dp))
        rule.setContent {
            GhostdeckTheme(ThemeRepository(context).load("ghostdeck")) {
                AppWidgetRenderer(src) {}.Render(item, WidgetContext(size, pageVisible = true, reduceMotion = true, editing = false), Modifier)
            }
        }
        rule.waitForIdle()
        val first = src.view.options.last()
        assertEquals(listOf(160, 80, 160, 80), listOf(
            first.getInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), first.getInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT),
            first.getInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH), first.getInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT),
        ))
        val sent = src.view.options.size
        size = DpSize(320.dp, 160.dp) // setSpan made it 2x wider and taller
        rule.waitForIdle()
        assertEquals(sent + 1, src.view.options.size)
        assertEquals(320, src.view.options.last().getInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH))
        rule.waitForIdle()
        assertEquals("an unchanged size is not sent again", sent + 1, src.view.options.size)
    }

    @Test fun minSpanRoundsUpToWholeCells() {
        assertEquals(2 to 1, minSpanCells(110, 40, cellWidthDp = 80, cellHeightDp = 100))
        assertEquals(1 to 1, minSpanCells(0, 0, 80, 100))
    }
}
