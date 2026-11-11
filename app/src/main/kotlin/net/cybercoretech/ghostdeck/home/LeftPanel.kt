package net.cybercoretech.ghostdeck.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import net.cybercoretech.ghostdeck.ui.theme.HAUNT_MS
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.WidgetVisibility
import net.cybercoretech.ghostdeck.model.AppWidgetItem
import net.cybercoretech.ghostdeck.model.StackItem
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.isWidget
import net.cybercoretech.ghostdeck.ui.theme.HauntEdge
import net.cybercoretech.ghostdeck.ui.theme.LocalMotionPolicy
import net.cybercoretech.ghostdeck.ui.theme.haunt
import net.cybercoretech.ghostdeck.widgets.Relevance
import net.cybercoretech.ghostdeck.widgets.WidgetContext
import net.cybercoretech.ghostdeck.widgets.WidgetRegistry
import net.cybercoretech.ghostdeck.widgets.WidgetSlot

private val SLOT_HEIGHT = 120.dp

/** Void items hide until the registry's relevance says so; stacks hide when none of their members is relevant. */
private fun Item.isVoid(): Boolean = when (this) {
    is TileItem -> visibility == WidgetVisibility.VOID
    is AppWidgetItem -> visibility == WidgetVisibility.VOID
    is StackItem -> members.any { it.isVoid() }
    else -> false
}

/**
 * Ghostdeck's own panel, one swipe right of page 1 (spec 6.4). Every widget gets a fixed slot. A Void widget that
 * is not relevant leaves its slot empty, so nothing moves when it surfaces; when it does, it haunts in with a
 * one-line reason beneath it.
 */
@Composable
fun LeftPanel(items: List<Item>, registry: WidgetRegistry, onClose: () -> Unit, modifier: Modifier = Modifier) {
    BackHandler(onBack = onClose)
    val reduceMotion = LocalMotionPolicy.current.reduceMotion
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items.filter { it.isWidget }.forEach { item ->
            key(item.id) { PanelSlot(item, registry, reduceMotion) }
        }
    }
}

@Composable
private fun PanelSlot(item: Item, registry: WidgetRegistry, reduceMotion: Boolean) {
    val void = item.isVoid()
    val relevance by remember(item, registry) { registry.relevance.relevance(item) }
        .collectAsStateWithLifecycle(if (void) Relevance(false, null) else Relevance(true, null))
    val shown = relevance.relevant || !void
    // Stay composed through the Haunt fade-out, then drop the widget; the cell is reserved either way.
    var composed by remember { mutableStateOf(shown) }
    var lastReason by remember { mutableStateOf(relevance.reason) }
    if (shown && relevance.reason != null) lastReason = relevance.reason
    LaunchedEffect(shown, reduceMotion) {
        if (shown) composed = true
        else {
            if (!reduceMotion) delay(HAUNT_MS.toLong())
            composed = false
        }
    }
    val ctx = WidgetContext(DpSize(320.dp, SLOT_HEIGHT), pageVisible = shown, reduceMotion = reduceMotion, editing = false)
    Column(Modifier.fillMaxWidth().testTag("panelSlot:${item.id}")) {
        Box(Modifier.fillMaxWidth().height(SLOT_HEIGHT)) {
            if (composed || shown) {
                val m = if (void) Modifier.haunt(shown, HauntEdge.LEFT, reduceMotion) else Modifier
                WidgetSlot(item, ctx, registry, Modifier.fillMaxSize().then(m))
            }
        }
        // The reason line always takes its height when the item can be Void, so the layout never shifts.
        if (void) {
            Text(
                if (composed || shown) lastReason.orEmpty() else "",
                Modifier.padding(top = 4.dp).height(20.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
