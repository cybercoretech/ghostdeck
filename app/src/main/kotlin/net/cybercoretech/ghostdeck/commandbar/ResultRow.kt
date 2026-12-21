package net.cybercoretech.ghostdeck.commandbar

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.cybercoretech.ghostdeck.home.edit.MIN_TOUCH
import net.cybercoretech.ghostdeck.search.ResultKind
import net.cybercoretech.ghostdeck.search.SearchResult
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens

/** How TalkBack says each kind of row. */
internal fun ResultKind.spoken(): String = when (this) {
    ResultKind.APP -> "app"
    ResultKind.SHORTCUT -> "shortcut"
    ResultKind.CALC, ResultKind.UNIT -> "result"
    ResultKind.TIMER -> "timer"
    ResultKind.ALARM -> "alarm"
    ResultKind.SETTING -> "setting"
    ResultKind.WEB -> "web search"
    ResultKind.NOTICE -> "notice"
    ResultKind.CONTACT -> "contact"
    ResultKind.CALL -> "call"
    ResultKind.SMS -> "text message"
    ResultKind.PERMISSION -> "permission"
    ResultKind.HANDOFF -> "hand off"
    ResultKind.DECK -> "deck"
}

/** One merged description per row: "Signal, app" or "New message, shortcut, Signal". */
internal fun SearchResult.talkBack(): String =
    listOfNotNull(title, kind.spoken(), subtitle).joinToString(", ")

/** A result row in Terminal Ghost style: title, muted subtitle and a mono uppercase kind tag. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ResultRow(result: SearchResult, index: Int, selected: Boolean, onRun: () -> Unit, onLongPress: () -> Unit) {
    val tokens = LocalTokens.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = MIN_TOUCH)
            .background(if (selected) tokens.accent.copy(alpha = 0.16f) else tokens.glass.copy(alpha = 0f))
            .combinedClickable(onClick = onRun, onLongClick = onLongPress)
            .semantics(mergeDescendants = true) { contentDescription = result.talkBack() }
            .testTag("command-result-$index")
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).clearAndSetSemantics {}) {
            Text(
                result.title, color = tokens.text, fontFamily = GhostdeckFonts.mono, fontSize = 15.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            result.subtitle?.let {
                Text(it, color = tokens.muted, fontFamily = GhostdeckFonts.mono, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(
            result.kind.name, Modifier.padding(start = 8.dp).clearAndSetSemantics {},
            color = if (selected) tokens.accent else tokens.muted, fontFamily = GhostdeckFonts.mono, fontSize = 10.sp,
        )
    }
}
