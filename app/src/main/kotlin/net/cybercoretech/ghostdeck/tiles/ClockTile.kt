package net.cybercoretech.ghostdeck.tiles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import net.cybercoretech.ghostdeck.R
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.widgets.WidgetContext

/** Style "terminal" draws the time in JetBrains Mono in the accent colour; anything else is the display face. */
@Composable
internal fun ClockTile(item: TileItem, sources: TileSources, ctx: WidgetContext, modifier: Modifier) {
    // clock() builds a new Flow per call; keep one so the producer is never keyed on a fresh instance.
    val clock = remember(sources) { sources.clock() }
    val now by clock.collectWhenVisible(System.currentTimeMillis(), ctx.pageVisible)
    val terminal = item.style == TileRenderer.STYLE_TERMINAL
    TileColumn(modifier.tileDescription(stringResource(R.string.tile_desc_clock, TileFormat.time(now), TileFormat.date(now)))) {
        TileValue(
            TileFormat.time(now),
            ctx.compact,
            family = if (terminal) GhostdeckFonts.mono else GhostdeckFonts.display,
            accent = terminal,
        )
        TileDetail(TileFormat.date(now))
    }
}
