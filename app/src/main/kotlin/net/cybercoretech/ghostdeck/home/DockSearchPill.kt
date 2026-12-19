package net.cybercoretech.ghostdeck.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.cybercoretech.ghostdeck.home.edit.MIN_TOUCH
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.GlassSurface
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens

/** The optional search pill above the dock (design §5.8, off by default): a tap opens the Command Bar. */
@Composable
fun DockSearchPill(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = LocalTokens.current
    GlassSurface(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp)) {
        Box(
            Modifier.fillMaxWidth().heightIn(min = MIN_TOUCH).testTag("dock-search-pill")
                .clickable(role = Role.Button, onClick = onOpen)
                .semantics { contentDescription = "Open the Command Bar" }
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text("❯ search", Modifier.clearAndSetSemantics {}, color = tokens.muted, fontFamily = GhostdeckFonts.mono, fontSize = 14.sp)
        }
    }
}
