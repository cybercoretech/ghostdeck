package net.cybercoretech.ghostdeck.tiles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.widgets.WidgetContext

/** Style "terminal" draws the time in JetBrains Mono in the accent colour; anything else is the display face. */
@Composable
internal fun ClockTile(item: TileItem, sources: TileSources, ctx: WidgetContext, modifier: Modifier) {
    val now by sources.clock().collectWhenVisible(System.currentTimeMillis(), ctx.pageVisible)
    val terminal = item.style == TileRenderer.STYLE_TERMINAL
    TileColumn(modifier) {
        TileValue(
            TileFormat.time(now),
            ctx.compact,
            family = if (terminal) GhostdeckFonts.mono else GhostdeckFonts.display,
            accent = terminal,
        )
        TileDetail(TileFormat.date(now))
    }
}
