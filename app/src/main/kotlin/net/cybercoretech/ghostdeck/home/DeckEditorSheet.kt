package net.cybercoretech.ghostdeck.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.cybercoretech.ghostdeck.model.HOME_DECK_ID
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens

/** The deck icons to pick from (M4a plan call 1): emoji, no assets. */
val DECK_ICONS = listOf("🏠", "👤", "💼", "🚗", "🌙", "🏋️", "🎮", "✈️", "📚", "🎵", "☕", "🏖️", "🛒", "🧪", "🌿", "👻")

/** Deck accents, the template accents first. */
val DECK_ACCENTS = listOf(
    0xFFA78BFAL, 0xFF60A5FAL, 0xFFFF4FD8L, 0xFF818CF8L, 0xFF34D399L, 0xFFF87171L, 0xFFFBBF24L, 0xFF22D3EEL,
)

/**
 * Rename a deck and pick its icon and accent; Move up/down and Delete (asked once) for every deck but Home,
 * which keeps its place last and can't be deleted (design M4 §5.2).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeckEditorSheet(deck: DeckSummary, isFirst: Boolean, decks: DeckCallbacks, onDone: () -> Unit) {
    val tokens = LocalTokens.current
    var name by remember { mutableStateOf(deck.name) }
    var icon by remember { mutableStateOf(deck.icon) }
    var accent by remember { mutableStateOf(deck.accentArgb) }
    var confirming by remember { mutableStateOf(false) }
    val isHome = deck.id == HOME_DECK_ID
    val canSave = name.isNotBlank()
    DeckSheetFrame("deck-editor", onDone) {
        DeckSheetTitle("Edit deck")
        BasicTextField(
            value = name, onValueChange = { name = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("deck-editor-name"),
            textStyle = TextStyle(color = tokens.text, fontFamily = GhostdeckFonts.ui, fontSize = 15.sp),
            cursorBrush = SolidColor(tokens.accent),
            decorationBox = { inner ->
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).background(tokens.ground.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (name.isEmpty()) Text("Deck name", color = tokens.muted, fontSize = 15.sp)
                    inner()
                }
            },
        )
        FlowRow {
            DECK_ICONS.forEachIndexed { i, glyph ->
                Box(
                    Modifier.size(48.dp).clickable { icon = glyph }
                        .then(if (glyph == icon) Modifier.border(1.dp, tokens.accent, RoundedCornerShape(12.dp)) else Modifier)
                        .semantics { selected = glyph == icon }.testTag("deck-editor-icon-$i"),
                    contentAlignment = Alignment.Center,
                ) { Text(glyph, fontSize = 22.sp) }
            }
        }
        FlowRow {
            DECK_ACCENTS.forEachIndexed { i, argb ->
                Box(
                    Modifier.size(48.dp).clickable { accent = argb }
                        .semantics { selected = argb == accent; contentDescription = "Accent ${i + 1}" }.testTag("deck-editor-accent-$i"),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(28.dp).background(Color(argb), CircleShape)
                            .then(if (argb == accent) Modifier.border(2.dp, tokens.text, CircleShape) else Modifier),
                    )
                }
            }
        }
        if (!isHome) {
            if (!isFirst) DeckSheetRow("Move up", "deck-editor-up") { decks.onMove(deck.id, -1) }
            DeckSheetRow("Move down", "deck-editor-down") { decks.onMove(deck.id, 1) }
            if (confirming) {
                DeckSheetRow("Delete ${deck.name}? Its home layout goes with it.", "deck-editor-delete-confirm", danger = true) {
                    decks.onDelete(deck.id); onDone()
                }
            } else {
                DeckSheetRow("Delete deck", "deck-editor-delete", danger = true) { confirming = true }
            }
        }
        Text(
            "Save",
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(enabled = canSave) { decks.onEdit(deck.id, name.trim(), icon, accent); onDone() }
                .semantics { if (!canSave) disabled() }
                .padding(vertical = 12.dp).testTag("deck-editor-save"),
            color = if (canSave) tokens.accent else tokens.muted, fontFamily = GhostdeckFonts.ui, fontSize = 15.sp,
        )
    }
}
