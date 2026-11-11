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
    val state = when {
        b == null -> ""
        !b.charging -> stringResource(R.string.tile_battery_not_charging)
        b.timeToFullMs != null -> stringResource(R.string.tile_battery_charging_full, TileFormat.duration(b.timeToFullMs))
        else -> stringResource(R.string.tile_battery_charging)
    }
    val desc = if (b == null) stringResource(R.string.tile_battery_label)
    else stringResource(R.string.tile_desc_battery, b.pct.toString(), state)
    TileColumn(modifier.tileDescription(desc)) {
        TileLabel(stringResource(R.string.tile_battery_label))
        if (b != null) {
            TileValue(TileFormat.percent(b.pct), ctx.compact)
            TileDetail(state)
        }
    }
}
