package net.cybercoretech.ghostdeck.tiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.cybercoretech.ghostdeck.R
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens
import net.cybercoretech.ghostdeck.widgets.WidgetContext

/** Exactly: battery, charging, storage used/free, RAM in use, uptime, network type. Nothing identifying. */
@Composable
internal fun SystemTile(sources: TileSources, ctx: WidgetContext, modifier: Modifier) {
    val info by sources.system.collectWhenVisible(null, ctx.pageVisible)
    val s = info
    TileColumn(modifier) {
        TileLabel(stringResource(R.string.tile_system_label))
        if (s != null) {
            SystemRow(
                stringResource(R.string.tile_system_battery),
                TileFormat.percent(s.batteryPct),
                stringResource(if (s.charging) R.string.tile_battery_charging else R.string.tile_battery_not_charging),
            )
            SystemRow(
                stringResource(R.string.tile_system_storage),
                stringResource(R.string.tile_system_storage_value, TileFormat.bytes(s.storageUsed), TileFormat.bytes(s.storageFree)),
            )
            SystemRow(
                stringResource(R.string.tile_system_ram),
                stringResource(R.string.tile_system_ram_value, TileFormat.bytes(s.ramUsed), TileFormat.bytes(s.ramTotal)),
            )
            SystemRow(stringResource(R.string.tile_system_uptime), TileFormat.uptime(s.uptimeMs))
            SystemRow(
                stringResource(R.string.tile_system_network),
                stringResource(
                    when (s.network) {
                        NetworkKind.WIFI -> R.string.tile_network_wifi
                        NetworkKind.CELLULAR -> R.string.tile_network_cellular
                        NetworkKind.NONE -> R.string.tile_network_none
                    },
                ),
            )
        }
    }
}

@Composable
private fun SystemRow(label: String, value: String, extra: String? = null) {
    val tokens = LocalTokens.current
    val small = TextStyle(fontFamily = GhostdeckFonts.mono, fontSize = 11.sp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = small.copy(color = tokens.muted), maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (extra != null) Text(extra, style = small.copy(color = tokens.muted), maxLines = 1)
            Text(value, style = small.copy(color = tokens.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
