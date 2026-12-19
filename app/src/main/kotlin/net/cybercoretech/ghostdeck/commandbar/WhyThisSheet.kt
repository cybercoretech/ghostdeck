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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.delay
import net.cybercoretech.ghostdeck.ui.theme.LocalMotionPolicy
import net.cybercoretech.ghostdeck.ui.theme.streamDelayMs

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
                val lines = remember(result) { whyLines(result) }
                // Terminal stream: one line at a time, all at once when motion is reduced or the battery saver is on.
                val motion = LocalMotionPolicy.current
                val instant = motion.reduceMotion || motion.powerSave
                var shown by remember(result) { mutableIntStateOf(if (instant) lines.size else minOf(1, lines.size)) }
                LaunchedEffect(result, instant) {
                    if (instant) shown = lines.size
                    else while (shown < lines.size) {
                        delay(streamDelayMs(lines.size))
                        shown++
                    }
                }
                lines.take(shown).forEachIndexed { i, line ->
                    Text(
                        "❯ $line", Modifier.padding(top = 8.dp).testTag("why-line-$i"),
                        color = tokens.muted, fontFamily = GhostdeckFonts.mono, fontSize = 13.sp,
                    )
                }
            }
        }
    }
}
