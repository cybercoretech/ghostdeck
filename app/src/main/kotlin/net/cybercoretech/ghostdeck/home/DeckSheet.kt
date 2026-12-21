package net.cybercoretech.ghostdeck.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import net.cybercoretech.ghostdeck.model.PinAt
import net.cybercoretech.ghostdeck.model.PinForever
import net.cybercoretech.ghostdeck.model.PinNextChange
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.GlassSurface
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens

private const val HOUR_MS = 3_600_000L
private val HHMM = DateTimeFormatter.ofPattern("HH:mm")

/** A centred glass sheet over home; a tap outside or Back dismisses it. Shared by the deck sheets. */
@Composable
internal fun DeckSheetFrame(tag: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val alpha = rememberSheetAlpha()
    BackHandler { onDismiss() }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            Modifier.padding(24.dp).fillMaxWidth().testTag(tag)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            alpha = alpha,
        ) {
            Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
        }
    }
}

@Composable
internal fun DeckSheetTitle(text: String) {
    val tokens = LocalTokens.current
    Text(
        text, Modifier.semantics { heading() },
        color = tokens.text, fontFamily = GhostdeckFonts.display, fontWeight = FontWeight.SemiBold, fontSize = 20.sp,
    )
}

@Composable
internal fun DeckSheetRow(label: String, tag: String, danger: Boolean = false, onClick: () -> Unit) {
    val tokens = LocalTokens.current
    Text(
        label,
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(vertical = 12.dp).testTag(tag),
        color = if (danger) tokens.error else tokens.text, fontFamily = GhostdeckFonts.mono, fontSize = 13.sp,
    )
}

/**
 * Why the active deck is active (parent §7.4): the reason, Pin / Unpin, the last 50 switches, and a note when the
 * deck has rules that M4b will start evaluating. "Switch" opens the switcher ([onOpenSwitcher]).
 */
@Composable
fun DeckSheet(state: HomeUiState, decks: DeckCallbacks, onOpenSwitcher: () -> Unit, onDismiss: () -> Unit) {
    val tokens = LocalTokens.current
    val active = state.decks.firstOrNull { it.id == state.activeDeckId } ?: return
    val names = state.decks.associate { it.id to it.name }
    val zone = ZoneId.systemDefault()
    DeckSheetFrame("deck-sheet", onDismiss) {
        DeckSheetTitle("${active.icon} ${active.name}")
        Text(state.deckReason, Modifier.testTag("deck-reason"), color = tokens.muted, fontFamily = GhostdeckFonts.mono, fontSize = 13.sp)
        if (active.hasRules) {
            Text(
                "Rules switch this deck automatically from the next update.",
                Modifier.testTag("deck-rules-note"), color = tokens.muted, fontSize = 13.sp,
            )
        }
        DeckSheetRow("Pin for 1 h", "deck-pin-1h") { decks.onPin(active.id, PinAt(System.currentTimeMillis() + HOUR_MS)); onDismiss() }
        DeckSheetRow("Pin until next change", "deck-pin-next") { decks.onPin(active.id, PinNextChange(emptySet())); onDismiss() }
        DeckSheetRow("Pin until you unpin", "deck-pin-forever") { decks.onPin(active.id, PinForever); onDismiss() }
        if (state.pinned != null) DeckSheetRow("Unpin", "deck-unpin") { decks.onUnpin(); onDismiss() }
        DeckSheetRow("Switch deck", "deck-switch", onClick = onOpenSwitcher)
        if (state.deckHistory.isNotEmpty()) {
            Text("History", Modifier.padding(top = 8.dp).testTag("deck-history").semantics { heading() }, color = tokens.text, fontSize = 15.sp)
            state.deckHistory.forEachIndexed { i, h ->
                val time = HHMM.format(Instant.ofEpochMilli(h.atMillis).atZone(zone))
                Text(
                    "$time ${names[h.fromId] ?: h.fromId} → ${names[h.toId] ?: h.toId} · ${h.reason}",
                    Modifier.testTag("deck-history-$i"), color = tokens.muted, fontFamily = GhostdeckFonts.mono, fontSize = 12.sp,
                )
            }
        }
    }
}
