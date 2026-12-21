package net.cybercoretech.ghostdeck.home

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import net.cybercoretech.ghostdeck.decks.DeckTemplate
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.PinUntil
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens

/** Everything home's deck UI can ask for (M4a); the activity routes each to [HomeViewModel]. */
data class DeckCallbacks(
    val onSwitch: (String) -> Unit = {},
    val onPin: (String, PinUntil) -> Unit = { _, _ -> },
    val onUnpin: () -> Unit = {},
    val onCreate: (DeckTemplate?, String?) -> Unit = { _, _ -> },
    val onEdit: (String, String, String, Long?) -> Unit = { _, _, _, _ -> },
    val onMove: (String, Int) -> Unit = { _, _ -> },
    val onDelete: (String) -> Unit = {},
    val onToggleDim: (AppKey) -> Unit = {},
    val onToggleBoost: (AppKey) -> Unit = {},
    val onAnnounced: () -> Unit = {},
)

/** The row above home's pages: shown only with more than one deck and the chip pref on (design M4 §5.3). */
fun HomeUiState.showsDeckChip(): Boolean = prefs.deckChip && decks.size > 1 && !editing

/** "🚗 Car", accent-bordered; a tap opens the deck sheet. */
@Composable
fun DeckChip(deck: DeckSummary, reason: String, onOpen: () -> Unit) {
    val tokens = LocalTokens.current
    val accent = deck.accentArgb?.let { Color(it) } ?: tokens.accent
    val shape = RoundedCornerShape(20.dp)
    Box(Modifier.fillMaxWidth().height(CHIP_ROW).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
        Box(
            Modifier.heightIn(min = 48.dp).clickable(onClick = onOpen)
                .semantics(mergeDescendants = true) { contentDescription = "${deck.name} deck. $reason. Opens deck details" }
                .testTag("deck-chip"),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "${deck.icon} ${deck.name}",
                Modifier.border(1.dp, accent, shape).padding(horizontal = 12.dp, vertical = 4.dp).testTag("deck-chip-label"),
                color = tokens.text, fontFamily = GhostdeckFonts.mono, fontSize = 13.sp,
            )
        }
    }
}

/** Said once by TalkBack after a switch, then cleared once it has had time to be read. */
@Composable
fun DeckAnnouncement(text: String, onAnnounced: () -> Unit) {
    val done by rememberUpdatedState(onAnnounced)
    Text(
        text,
        Modifier.alpha(0f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("deck-announce"),
        fontSize = 1.sp,
    )
    LaunchedEffect(text) {
        delay(ANNOUNCE_HOLD_MS)
        done()
    }
}

private val CHIP_ROW = 48.dp
private const val ANNOUNCE_HOLD_MS = 1_500L

/** Two fingers spreading to [PINCH_OUT_RATIO]× their starting distance (parent §6: pinch out opens the deck switcher). */
fun Modifier.pinchOut(enabled: Boolean, onPinchOut: () -> Unit): Modifier = if (!enabled) this else pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var start = 0f
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val down = event.changes.filter { it.pressed }
            if (down.isEmpty()) break
            if (down.size < 2) continue
            val distance = (down[0].position - down[1].position).getDistance()
            if (start == 0f) start = distance
            if (start > 0f && distance >= start * PINCH_OUT_RATIO) {
                event.changes.forEach { it.consume() }
                onPinchOut()
                break
            }
        }
    }
}

private const val PINCH_OUT_RATIO = 1.4f
