package net.cybercoretech.ghostdeck.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.StackItem

/**
 * Renders a [StackItem]: swipe vertically to cycle, dots show the position (spec 9.0.1). Only the shown member and
 * one neighbour are composed, and the neighbour is told its page is hidden so it gets no updates (spec 9.0.2).
 * A pinned stack shows its [StackItem.shownIndex] member and never cycles. Members are drawn through [WidgetSlot],
 * so each keeps its own frame.
 */
class StackRenderer(
    private val registry: WidgetRegistry,
    private val onShownIndex: (stackId: String, index: Int) -> Unit,
) : WidgetRenderer {

    @Composable
    override fun Render(item: Item, ctx: WidgetContext, modifier: Modifier) {
        val stack = item as? StackItem ?: return
        val members = stack.members
        if (members.isEmpty()) return
        val count = members.size
        var index by remember(stack.id, stack.shownIndex) { mutableIntStateOf(stack.shownIndex.coerceIn(0, count - 1)) }
        val shown = index.coerceIn(0, count - 1)
        val cycles = !stack.pinned && count > 1
        val currentShown by rememberUpdatedState(shown)
        val thresholdPx = with(LocalDensity.current) { SWIPE_THRESHOLD_DP.dp.toPx() }

        fun move(by: Int) {
            val next = (currentShown + by).mod(count)
            index = next
            onShownIndex(stack.id, next)
        }

        Box(
            modifier.then(
                if (cycles) {
                    Modifier.pointerInput(count, thresholdPx) {
                        var total = 0f
                        detectVerticalDragGestures(
                            onDragStart = { total = 0f },
                            onDragEnd = {
                                if (total <= -thresholdPx) move(+1) else if (total >= thresholdPx) move(-1)
                            },
                            onDragCancel = { total = 0f },
                        ) { _, dy -> total += dy }
                    }
                } else Modifier,
            ),
        ) {
            // The neighbour sits behind the shown member, composed but invisible, so a swipe lands on a ready widget.
            val neighbour = if (cycles) (shown + 1) % count else -1
            if (neighbour >= 0) {
                val m = members[neighbour]
                key(m.id) {
                    WidgetSlot(
                        m, ctx.copy(pageVisible = false), registry,
                        Modifier.fillMaxSize().graphicsLayer { alpha = 0f }.clearAndSetSemantics { },
                    )
                }
            }
            val m = members[shown]
            key(m.id) {
                WidgetSlot(
                    m, ctx, registry,
                    Modifier.fillMaxSize().testTag("shownMember").semantics { contentDescription = m.id },
                )
            }
            if (count > 1) Dots(count, shown, Modifier.align(Alignment.CenterEnd).padding(end = 6.dp))
        }
    }

    @Composable
    private fun Dots(count: Int, shown: Int, modifier: Modifier) {
        val on = MaterialTheme.colorScheme.primary
        val off = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
        Column(
            modifier.testTag("stackDots").semantics { contentDescription = "Widget ${shown + 1} of $count" },
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
        ) {
            repeat(count) { i ->
                Box(
                    Modifier.testTag("stackDot").size(if (i == shown) 6.dp else 4.dp).clip(CircleShape)
                        .background(if (i == shown) on else off),
                )
            }
        }
    }

    private companion object {
        const val SWIPE_THRESHOLD_DP = 32
    }
}
