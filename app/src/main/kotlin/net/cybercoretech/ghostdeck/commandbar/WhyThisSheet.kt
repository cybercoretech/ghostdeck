package net.cybercoretech.ghostdeck.commandbar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.cybercoretech.ghostdeck.search.SearchResult
import net.cybercoretech.ghostdeck.search.whyLines
import net.cybercoretech.ghostdeck.ui.theme.GlassSurface
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens

/**
 * Why this? (design §5.2, §5.8): what matched and every ranking factor, in plain words. Back or a tap outside closes it.
 */
@Composable
fun WhyThisSheet(result: SearchResult, onDismiss: () -> Unit) {
    val tokens = LocalTokens.current
    BackHandler { onDismiss() }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            Modifier.padding(24.dp).fillMaxWidth().testTag("why-this")
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            // Opaque: it is text over the bar's result rows (no wallpaper behind), so nothing may read through.
            alpha = 1f,
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "Why ${result.title}?", Modifier.semantics { heading() },
                    color = tokens.text, fontFamily = GhostdeckFonts.mono, fontSize = 16.sp,
                )
                whyLines(result).forEach { line ->
                    Text(
                        "❯ $line", Modifier.padding(top = 8.dp),
                        color = tokens.muted, fontFamily = GhostdeckFonts.mono, fontSize = 13.sp,
                    )
                }
            }
        }
    }
}
