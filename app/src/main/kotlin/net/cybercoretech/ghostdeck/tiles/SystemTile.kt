package net.cybercoretech.ghostdeck.tiles

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.cybercoretech.ghostdeck.R
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens
import net.cybercoretech.ghostdeck.widgets.WidgetContext

private enum class SysRow { BATTERY, STORAGE, RAM, UPTIME, NETWORK }

/** Rows by priority for the tile's size (spec 9.1: 1x1, 2x1, 2x2, 4x1, 4x2). */
private fun rowsFor(ctx: WidgetContext): List<SysRow> {
    val w = ctx.sizeDp.width
    val h = ctx.sizeDp.height
    return when {
        h < 100.dp && w < 100.dp -> listOf(SysRow.BATTERY)
        h < 100.dp -> listOf(SysRow.BATTERY, SysRow.NETWORK)
        w < 250.dp -> listOf(SysRow.BATTERY, SysRow.STORAGE, SysRow.RAM, SysRow.NETWORK)
        else -> listOf(SysRow.BATTERY, SysRow.STORAGE, SysRow.RAM, SysRow.UPTIME, SysRow.NETWORK)
    }
}

/**
 * Exactly: battery, charging, storage used/free, RAM in use, uptime, network type. Nothing identifying.
 * Rows are chosen by tile size, wrap instead of truncating, and the lowest-priority ones are left out when the
 * measured text (which follows the system font scale) would not fit.
 */
@Composable
internal fun SystemTile(sources: TileSources, ctx: WidgetContext, modifier: Modifier) {
    val info by sources.system.collectWhenVisible(null, ctx.pageVisible)
    val s = info
    val tokens = LocalTokens.current
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current

    val title = stringResource(R.string.tile_system_label)
    val labels = mapOf(
        SysRow.BATTERY to stringResource(R.string.tile_system_battery),
        SysRow.STORAGE to stringResource(R.string.tile_system_storage),
        SysRow.RAM to stringResource(R.string.tile_system_ram),
        SysRow.UPTIME to stringResource(R.string.tile_system_uptime),
        SysRow.NETWORK to stringResource(R.string.tile_system_network),
    )
    val chargeText = stringResource(
        if (s?.charging == true) R.string.tile_battery_charging else R.string.tile_battery_not_charging,
    )
    val networkText = stringResource(
        when (s?.network) {
            NetworkKind.WIFI -> R.string.tile_network_wifi
            NetworkKind.CELLULAR -> R.string.tile_network_cellular
            else -> R.string.tile_network_none
        },
    )
    val values: Map<SysRow, String> = if (s == null) emptyMap() else mapOf(
        SysRow.BATTERY to "${TileFormat.percent(s.batteryPct)}  $chargeText",
        SysRow.STORAGE to stringResource(R.string.tile_system_storage_value, TileFormat.bytes(s.storageUsed), TileFormat.bytes(s.storageFree)),
        SysRow.RAM to stringResource(R.string.tile_system_ram_value, TileFormat.bytes(s.ramUsed), TileFormat.bytes(s.ramTotal)),
        SysRow.UPTIME to TileFormat.uptime(s.uptimeMs),
        SysRow.NETWORK to networkText,
    )
    val desc = if (s == null) title else stringResource(
        R.string.tile_desc_system,
        s.batteryPct.toString(), chargeText,
        TileFormat.bytes(s.storageUsed), TileFormat.bytes(s.storageFree),
        TileFormat.bytes(s.ramUsed), TileFormat.bytes(s.ramTotal),
        TileFormat.uptime(s.uptimeMs), networkText,
    )

    val rowStyle = TextStyle(fontFamily = GhostdeckFonts.mono, fontSize = 11.sp)
    val labelStyle = TextStyle(fontFamily = GhostdeckFonts.ui, fontSize = 11.sp)
    fun rowText(r: SysRow): AnnotatedString = buildAnnotatedString {
        withStyle(SpanStyle(color = tokens.muted)) { append(labels.getValue(r)) }
        append("  ")
        withStyle(SpanStyle(color = tokens.text)) { append(values.getValue(r)) }
    }

    BoxWithConstraints(modifier.tileDescription(desc).fillMaxSize().padding(TilePad)) {
        val widthPx = with(density) { maxWidth.roundToPx() }
        val heightPx = with(density) { maxHeight.roundToPx() }
        val gapPx = with(density) { 2.dp.roundToPx() }
        fun heightOf(text: AnnotatedString, style: TextStyle) =
            measurer.measure(text, style, constraints = Constraints(maxWidth = widthPx)).size.height

        var used = heightOf(AnnotatedString(title), labelStyle)
        var fit = 0
        val wanted = if (s == null) emptyList() else rowsFor(ctx)
        for (r in wanted) {
            val next = used + gapPx + heightOf(rowText(r), rowStyle)
            if (next > heightPx) break
            used = next
            fit++
        }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
            TileLabel(title, maxLines = Int.MAX_VALUE)
            wanted.take(fit).forEach { r -> Text(rowText(r), style = rowStyle) }
        }
    }
}
