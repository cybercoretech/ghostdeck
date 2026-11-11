package net.cybercoretech.ghostdeck.tiles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import net.cybercoretech.ghostdeck.R
import net.cybercoretech.ghostdeck.widgets.WidgetContext

@Composable
internal fun AlarmTile(sources: TileSources, ctx: WidgetContext, modifier: Modifier) {
    val alarm by sources.nextAlarm.collectWhenVisible(null, ctx.pageVisible)
    // Relative text is as fresh as the last alarm broadcast or recomposition; no timer runs just for it.
    val at = alarm
    val desc = if (at == null) stringResource(R.string.tile_alarm_none)
    else stringResource(R.string.tile_desc_alarm, TileFormat.alarmRelative(System.currentTimeMillis(), at))
    TileColumn(modifier.tileDescription(desc)) {
        TileLabel(stringResource(R.string.tile_alarm_label))
        if (at == null) {
            TileValue(stringResource(R.string.tile_alarm_none), compact = true)
        } else {
            TileValue(TileFormat.alarmRelative(System.currentTimeMillis(), at), ctx.compact)
            TileDetail(TileFormat.time(at))
        }
    }
}
