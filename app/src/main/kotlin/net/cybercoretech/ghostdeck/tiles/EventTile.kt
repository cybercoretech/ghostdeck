package net.cybercoretech.ghostdeck.tiles

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import net.cybercoretech.ghostdeck.R
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens
import net.cybercoretech.ghostdeck.widgets.WidgetContext

private data class EventState(val granted: Boolean, val event: EventInfo?)

/**
 * Reads the calendar only when READ_CALENDAR is already granted. Without it the tile says so once and offers a
 * button; it never asks by itself.
 */
@Composable
internal fun EventTile(sources: TileSources, ctx: WidgetContext, onRequestCalendar: () -> Unit, modifier: Modifier) {
    val state by produceState(EventState(sources.calendarGranted(), null), sources, ctx.pageVisible) {
        if (ctx.pageVisible) {
            sources.nextEvent.collect { value = EventState(sources.calendarGranted(), it) }
        }
    }
    val e = state.event
    val whenText = when {
        e == null -> ""
        e.allDay -> stringResource(R.string.tile_event_all_day)
        else -> TileFormat.time(e.startMs)
    }
    val desc = when {
        !state.granted -> stringResource(R.string.tile_event_grant_text)
        e == null -> stringResource(R.string.tile_event_none)
        else -> stringResource(R.string.tile_desc_event, e.title, whenText)
    }
    TileColumn(modifier.tileDescription(desc)) {
        TileLabel(stringResource(R.string.tile_event_label))
        when {
            !state.granted -> {
                TileDetail(stringResource(R.string.tile_event_grant_text))
                TextButton(onClick = onRequestCalendar) {
                    Text(
                        stringResource(R.string.tile_event_grant_button),
                        style = TextStyle(fontFamily = GhostdeckFonts.ui, fontSize = 13.sp, color = LocalTokens.current.accent),
                    )
                }
            }
            e == null -> TileValue(stringResource(R.string.tile_event_none), compact = true)
            else -> {
                TileValue(e.title, compact = true)
                TileDetail(whenText)
            }
        }
    }
}
