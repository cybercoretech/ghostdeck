package net.cybercoretech.ghostdeck.widgets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

/** Test-only semantics: the applied frame is otherwise not observable. */
internal val WidgetOpacityKey = SemanticsPropertyKey<Float>("WidgetOpacity")
internal val WidgetCornerKey = SemanticsPropertyKey<Int>("WidgetCornerDp")
internal val WidgetPlateKey = SemanticsPropertyKey<Boolean>("WidgetPlate")
private var SemanticsPropertyReceiver.widgetOpacity by WidgetOpacityKey
private var SemanticsPropertyReceiver.widgetCorner by WidgetCornerKey
private var SemanticsPropertyReceiver.widgetPlate by WidgetPlateKey

/** Stacks add no plate: their members are rendered through their own [WidgetSlot]s with their own frames. */
private fun Item.frameOrDefault(): WidgetFrame = when (this) {
    is AppWidgetItem -> frame
    is TileItem -> frame
    else -> WidgetFrame(plate = false)
}

/**
 * Applies the item's [WidgetFrame] in a framing box that takes [modifier]: opacity, corner clip, then the glass
 * plate when `frame.plate`. The renderer fills the box, so the frame holds even if it ignores its modifier.
 */
@Composable
fun WidgetSlot(item: Item, ctx: WidgetContext, registry: WidgetRegistry, modifier: Modifier = Modifier) {
    val frame = item.frameOrDefault()
    val shape = RoundedCornerShape(frame.cornerDp.dp)
    val renderer = registry.renderer(item)
    Box(
        modifier
            .graphicsLayer { alpha = frame.opacity }
            .clip(shape)
            .semantics {
                widgetOpacity = frame.opacity
                widgetCorner = frame.cornerDp
                widgetPlate = frame.plate
            },
    ) {
        if (frame.plate) {
            GlassSurface(Modifier.fillMaxSize(), shape) { renderer.Render(item, ctx, Modifier.fillMaxSize()) }
        } else {
            renderer.Render(item, ctx, Modifier.fillMaxSize())
        }
    }
}
