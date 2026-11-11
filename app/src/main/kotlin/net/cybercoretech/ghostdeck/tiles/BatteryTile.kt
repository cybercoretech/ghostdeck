package net.cybercoretech.ghostdeck.tiles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import net.cybercoretech.ghostdeck.R
import net.cybercoretech.ghostdeck.widgets.WidgetContext

@Composable
internal fun BatteryTile(sources: TileSources, ctx: WidgetContext, modifier: Modifier) {
    val info by sources.battery.collectWhenVisible(null, ctx.pageVisible)
    val b = info
    TileColumn(modifier) {
        TileLabel(stringResource(R.string.tile_battery_label))
        if (b != null) {
            TileValue(TileFormat.percent(b.pct), ctx.compact)
            val toFull = b.timeToFullMs
            TileDetail(
                when {
                    !b.charging -> stringResource(R.string.tile_battery_not_charging)
                    toFull != null -> stringResource(R.string.tile_battery_charging_full, TileFormat.duration(toFull))
                    else -> stringResource(R.string.tile_battery_charging)
                },
            )
        }
    }
}
