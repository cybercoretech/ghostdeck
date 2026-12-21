package net.cybercoretech.ghostdeck.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.cybercoretech.ghostdeck.decks.DeckTemplate
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens

/**
 * The deck switcher, which is also the deck manager (M4a plan call 3): tap a deck to switch, long-press to edit it,
 * New deck for a template or a copy. Decks are listed in priority order, Home last.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DeckSwitcherSheet(state: HomeUiState, decks: DeckCallbacks, onDismiss: () -> Unit) {
    val tokens = LocalTokens.current
    var picking by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<DeckSummary?>(null) }
    editing?.let { deck ->
        DeckEditorSheet(deck, isFirst = state.decks.firstOrNull()?.id == deck.id, decks = decks, onDone = { editing = null })
        return
    }
    DeckSheetFrame("deck-switcher", onDismiss) {
        if (picking) {
            DeckSheetTitle("New deck")
            DeckTemplate.entries.forEach { t ->
                DeckSheetRow("${t.icon} ${t.label}", "deck-template-${t.name.lowercase()}") { decks.onCreate(t, null); onDismiss() }
            }
            state.decks.forEach { d ->
                DeckSheetRow("Copy of ${d.icon} ${d.name}", "deck-template-copy-${d.id}") { decks.onCreate(null, d.id); onDismiss() }
            }
            return@DeckSheetFrame
        }
        DeckSheetTitle("Decks")
        state.decks.forEach { d ->
            val active = d.id == state.activeDeckId
            Text(
                "${d.icon} ${d.name}" + if (active) "  ·  active" else "",
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .combinedClickable(onLongClick = { editing = d }, onLongClickLabel = "Edit deck") { decks.onSwitch(d.id); onDismiss() }
                    .padding(vertical = 12.dp).testTag("deck-row-${d.id}"),
                color = d.accentArgb?.let { Color(it) }.takeIf { active } ?: tokens.text, fontFamily = GhostdeckFonts.mono, fontSize = 15.sp,
            )
        }
        DeckSheetRow("+ New deck", "deck-new") { picking = true }
    }
}
