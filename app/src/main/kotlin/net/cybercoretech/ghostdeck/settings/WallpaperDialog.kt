package net.cybercoretech.ghostdeck.settings

import android.app.WallpaperManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.GlassSurface
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens

/**
 * The picked wallpaper, previewed, with Home / Lock screen / Both / Cancel rows.
 * [onSet] gets `WallpaperManager` flags; the dialog stays open on a set so the caller decides when to dismiss.
 */
@Composable
fun WallpaperDialog(preview: ImageBitmap?, onSet: (flags: Int) -> Unit, onDismiss: () -> Unit) {
    val tokens = LocalTokens.current
    BackHandler { onDismiss() }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            Modifier.padding(24.dp).fillMaxWidth().testTag("wallpaper-dialog")
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            // Scrollable so every row stays reachable on a short screen.
            Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "Wallpaper", Modifier.semantics { heading() },
                    color = tokens.text, fontFamily = GhostdeckFonts.display, fontWeight = FontWeight.SemiBold, fontSize = 20.sp,
                )
                Box(
                    Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 120.dp, max = 240.dp)
                        .background(tokens.ground.copy(alpha = 0.35f), RoundedCornerShape(12.dp)).testTag("wallpaper-preview"),
                    contentAlignment = Alignment.Center,
                ) {
                    if (preview != null) {
                        Image(
                            preview, contentDescription = "Wallpaper preview",
                            modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit,
                        )
                    } else {
                        Muted("Preview unavailable")
                    }
                }
                Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DialogRow("Home screen", "wallpaper-home", tokens.text) { onSet(WallpaperManager.FLAG_SYSTEM) }
                    DialogRow("Lock screen", "wallpaper-lock", tokens.text) { onSet(WallpaperManager.FLAG_LOCK) }
                    DialogRow("Both", "wallpaper-both", tokens.accent) {
                        onSet(WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
                    }
                    DialogRow("Cancel", "wallpaper-cancel", tokens.muted, onDismiss)
                }
            }
        }
    }
}

@Composable
private fun DialogRow(label: String, tag: String, color: Color, onClick: () -> Unit) {
    Text(
        label,
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp).testTag(tag),
        color = color, fontFamily = GhostdeckFonts.ui, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
    )
}
