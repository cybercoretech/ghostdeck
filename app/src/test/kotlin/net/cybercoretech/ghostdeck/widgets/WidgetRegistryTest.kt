package net.cybercoretech.ghostdeck.widgets

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.AppItem
import net.cybercoretech.ghostdeck.model.StackItem
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.TileKind
import net.cybercoretech.ghostdeck.model.WidgetFrame
import net.cybercoretech.ghostdeck.testutil.RobolectricMotion
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckTheme
import net.cybercoretech.ghostdeck.ui.theme.ThemeRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetRegistryTest {
    @get:Rule val rule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun animationsOff() = RobolectricMotion.disableAnimations(context)

    private val ctx = WidgetContext(DpSize(160.dp, 80.dp), pageVisible = true, reduceMotion = true, editing = false)
    private fun tile(frame: WidgetFrame = WidgetFrame()) = TileItem("t1", TileKind.CLOCK, frame = frame)

    private fun show(item: net.cybercoretech.ghostdeck.model.Item, registry: WidgetRegistry) = rule.setContent {
        GhostdeckTheme(ThemeRepository(context).load("ghostdeck")) {
            WidgetSlot(item, ctx, registry, Modifier.testTag("slot"))
        }
    }

    @Test fun unknownItemUsesUnsupportedRenderer() {
        show(tile(), WidgetRegistry())
        rule.onNodeWithText("Can't show this widget").assertIsDisplayed()
    }

    @Test fun registeredRendererIsUsed() {
        val registry = WidgetRegistry()
        val fake = WidgetRenderer { _, _, modifier -> Box(modifier) { Text("fake clock") } }
        registry.register(TileItem::class, fake)
        assertSame(fake, registry.renderer(tile()))
        show(tile(), registry)
        rule.onNodeWithText("fake clock").assertIsDisplayed()
    }

    @Test fun frameOpacityApplied() {
        val registry = WidgetRegistry()
        registry.register(TileItem::class) { _, _, modifier -> Box(modifier) { Text("x") } }
        show(tile(WidgetFrame(plate = true, opacity = 0.4f)), registry)
        val alpha = rule.onNodeWithTag("slot").fetchSemanticsNode().config[WidgetOpacityKey]
        assertEquals(0.4f, alpha, 0.001f)
    }

    @Test fun defaultRelevanceIsAlwaysRelevant() = runBlocking {
        val r = WidgetRegistry().relevance.relevance(AppItem("a", AppKey("p", "c", 0))).first()
        assertTrue(r.relevant)
        assertEquals(null, r.reason)
    }

    @Test fun frameAppliedEvenIfRendererIgnoresModifier() {
        val registry = WidgetRegistry()
        registry.register(TileItem::class) { _, _, _ -> Text("ignores modifier") }
        show(tile(WidgetFrame(plate = false, opacity = 0.5f)), registry)
        val config = rule.onNodeWithTag("slot").fetchSemanticsNode().config
        assertEquals(0.5f, config[WidgetOpacityKey], 0.001f)
        rule.onNodeWithText("ignores modifier").assertIsDisplayed()
    }

    @Test fun contentClippedToCornerRadius() {
        val registry = WidgetRegistry()
        registry.register(TileItem::class) { _, _, modifier -> Box(modifier) { Text("x") } }
        show(tile(WidgetFrame(plate = false, cornerDp = 33)), registry)
        assertEquals(33, rule.onNodeWithTag("slot").fetchSemanticsNode().config[WidgetCornerKey])
    }

    @Test fun stackSlotHasNoPlate() {
        show(StackItem("s", emptyList()), WidgetRegistry())
        assertEquals(false, rule.onNodeWithTag("slot").fetchSemanticsNode().config[WidgetPlateKey])
    }
}
