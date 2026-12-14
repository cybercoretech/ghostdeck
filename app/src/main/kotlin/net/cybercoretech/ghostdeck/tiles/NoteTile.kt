package net.cybercoretech.ghostdeck.tiles

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import net.cybercoretech.ghostdeck.R
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens

private const val SAVE_DEBOUNCE_MS = 600L

/** Tap to edit in place. Edits are reported after a short pause, and once more when the tile leaves composition. */
@Composable
internal fun NoteTile(item: TileItem, changed: (String, String) -> Unit, modifier: Modifier) {
    val tokens = LocalTokens.current
    var text by remember(item.id, item.note) { mutableStateOf(item.note) }
    var dirty by remember(item.id) { mutableStateOf(false) }
    val report by rememberUpdatedState { changed(item.id, text) }

    LaunchedEffect(text) {
        if (dirty) {
            delay(SAVE_DEBOUNCE_MS)
            report()
            dirty = false
        }
    }
    DisposableEffect(item.id) { onDispose { if (dirty) report() } }

    val noteLabel = stringResource(R.string.tile_note_label)
    val style = TextStyle(fontFamily = GhostdeckFonts.ui, fontSize = 14.sp, color = tokens.text)
    Box(modifier.fillMaxSize().padding(TilePad)) {
        BasicTextField(
            value = text,
            onValueChange = {
                text = it
                dirty = true
            },
            textStyle = style,
            cursorBrush = SolidColor(tokens.accent),
            modifier = Modifier.fillMaxSize().semantics { contentDescription = noteLabel },
            decorationBox = { inner ->
                if (text.isEmpty()) {
                    Text(stringResource(R.string.tile_note_hint), style = style.copy(color = tokens.muted))
                }
                inner()
            },
        )
    }
}
