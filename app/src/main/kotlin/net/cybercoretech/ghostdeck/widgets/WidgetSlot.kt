package net.cybercoretech.ghostdeck.widgets

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import net.cybercoretech.ghostdeck.model.AppWidgetItem
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.WidgetFrame
import net.cybercoretech.ghostdeck.ui.theme.GlassSurface

/** Exposes the frame opacity to semantics so tests can check it (alpha is not otherwise observable). */
internal val WidgetOpacityKey = SemanticsPropertyKey<Float>("WidgetOpacity")
private var SemanticsPropertyReceiver.widgetOpacity by WidgetOpacityKey

private fun Item.frameOrDefault(): WidgetFrame = when (this) {
    is AppWidgetItem -> frame
    is TileItem -> frame
    else -> WidgetFrame()
}

/** Applies the item's [WidgetFrame] (glass plate, corner radius, opacity), then hands the interior to its renderer. */
@Composable
fun WidgetSlot(item: Item, ctx: WidgetContext, registry: WidgetRegistry, modifier: Modifier = Modifier) {
    val frame = item.frameOrDefault()
    val framed = modifier
        .graphicsLayer { alpha = frame.opacity }
        .semantics { widgetOpacity = frame.opacity }
    val renderer = registry.renderer(item)
    if (frame.plate) {
        GlassSurface(framed, RoundedCornerShape(frame.cornerDp.dp)) { renderer.Render(item, ctx, Modifier) }
    } else {
        renderer.Render(item, ctx, framed)
    }
}
