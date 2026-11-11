package net.cybercoretech.ghostdeck.tiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.Flow
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.TileKind
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens
import net.cybercoretech.ghostdeck.widgets.UnsupportedWidgetRenderer
import net.cybercoretech.ghostdeck.widgets.WidgetContext
import net.cybercoretech.ghostdeck.widgets.WidgetRenderer

/** Test-only semantics: whether the tile's value is drawn in the mono face. */
internal val TileMonoKey = SemanticsPropertyKey<Boolean>("TileMono")
private var SemanticsPropertyReceiver.tileMono by TileMonoKey

/**
 * Draws the built-in tiles in one consistent style. The frame (plate, corner, opacity) comes from WidgetSlot;
 * this only fills the content box. [onRequestCalendar] starts the READ_CALENDAR request (wired in Task 8);
 * [quickNoteChanged] is how an edited note reaches the layout (the integration persists it).
 */
class TileRenderer(
    private val sources: TileSources,
    private val onRequestCalendar: () -> Unit = {},
    private val quickNoteChanged: (itemId: String, text: String) -> Unit = { _, _ -> },
) : WidgetRenderer {
    @Composable
    override fun Render(item: Item, ctx: WidgetContext, modifier: Modifier) {
        if (item !is TileItem) {
            UnsupportedWidgetRenderer.Render(item, ctx, modifier)
            return
        }
        val mono = item.kind == TileKind.CLOCK && item.style == STYLE_TERMINAL
        val body = modifier.semantics { tileMono = mono }
        when (item.kind) {
            TileKind.CLOCK -> ClockTile(item, sources, ctx, body)
            TileKind.NEXT_ALARM -> AlarmTile(sources, ctx, body)
            TileKind.BATTERY -> BatteryTile(sources, ctx, body)
            TileKind.QUICK_NOTE -> NoteTile(item, quickNoteChanged, body)
            TileKind.NEXT_EVENT -> EventTile(sources, ctx, onRequestCalendar, body)
            TileKind.SYSTEM -> SystemTile(sources, ctx, body)
        }
    }

    companion object {
        const val STYLE_TERMINAL = "terminal"
    }
}

/** Collects only while [visible]; the collector (and so any listener or timer) is cancelled the moment it isn't. */
@Composable
internal fun <T> Flow<T>.collectWhenVisible(initial: T, visible: Boolean): State<T> =
    produceState(initial, this, visible) { if (visible) collect { value = it } }

internal val WidgetContext.compact: Boolean get() = sizeDp.height < 96.dp

internal val TilePad: Dp = 12.dp

/** Shared layout: a muted label over the content, vertically centred. */
@Composable
internal fun TileColumn(modifier: Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxSize().padding(TilePad),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) { content() }
}

@Composable
internal fun TileLabel(text: String, maxLines: Int = 1) {
    Text(
        text,
        style = TextStyle(fontFamily = GhostdeckFonts.ui, fontSize = 11.sp, color = LocalTokens.current.muted),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun TileValue(text: String, compact: Boolean, family: FontFamily = GhostdeckFonts.display, accent: Boolean = false) {
    val tokens = LocalTokens.current
    Text(
        text,
        style = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = if (compact) 20.sp else 32.sp,
            color = if (accent) tokens.accent else tokens.text,
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun TileDetail(text: String) {
    Text(
        text,
        style = TextStyle(fontFamily = GhostdeckFonts.ui, fontSize = 12.sp, color = LocalTokens.current.muted),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

/** One merged node with a spoken summary (spec 13), so TalkBack reads the tile as a single item. */
internal fun Modifier.tileDescription(text: String): Modifier =
    semantics(mergeDescendants = true) { contentDescription = text }
