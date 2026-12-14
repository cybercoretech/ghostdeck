package net.cybercoretech.ghostdeck.widgets

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import net.cybercoretech.ghostdeck.model.Item
import kotlin.reflect.KClass

/** What a renderer needs to know about its slot. [sizeDp] is the content area inside the frame. */
data class WidgetContext(val sizeDp: DpSize, val pageVisible: Boolean, val reduceMotion: Boolean, val editing: Boolean)

fun interface WidgetRenderer {
    @Composable
    fun Render(item: Item, ctx: WidgetContext, modifier: Modifier)
}

/** [reason] is non-null whenever [relevant]; Void always shows it when a widget is surfaced. */
data class Relevance(val relevant: Boolean, val reason: String?)

fun interface RelevanceSource {
    fun relevance(item: Item): Flow<Relevance>
}

object UnsupportedWidgetRenderer : WidgetRenderer {
    @Composable
    override fun Render(item: Item, ctx: WidgetContext, modifier: Modifier) {
        Box(modifier) { Text("Can't show this widget") }
    }
}

/** One instance lives in AppContainer. Lanes register their renderers by item class. */
class WidgetRegistry {
    private val renderers = mutableMapOf<KClass<out Item>, WidgetRenderer>()

    /** Default: always relevant, no reason. */
    var relevance: RelevanceSource = RelevanceSource { flowOf(Relevance(true, null)) }

    fun register(type: KClass<out Item>, renderer: WidgetRenderer) {
        renderers[type] = renderer
    }

    fun renderer(item: Item): WidgetRenderer = renderers[item::class] ?: UnsupportedWidgetRenderer
}
