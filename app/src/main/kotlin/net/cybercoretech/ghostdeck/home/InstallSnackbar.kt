package net.cybercoretech.ghostdeck.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.GlassSurface
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens

/** How long the snackbar stays up (design §5.10). */
internal const val INSTALL_SNACKBAR_MS = 6_000L

/**
 * "Signal installed → added to Social", with Undo and Put on home. A newer [install] replaces the one shown and
 * restarts the 6 s; TalkBack reads it politely. Each button acts and then dismisses.
 */
@Composable
fun InstallSnackbar(
    install: NewInstall?,
    onUndo: (NewInstall) -> Unit,
    onPutOnHome: (NewInstall) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    install ?: return
    val tokens = LocalTokens.current
    val latestDismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(install) {
        delay(INSTALL_SNACKBAR_MS)
        latestDismiss()
    }
    GlassSurface(
        modifier.padding(16.dp).fillMaxWidth().testTag("install-snackbar").semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        alpha = 1f,
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${install.entry.label} installed → added to ${install.groupName}",
                Modifier.weight(1f).padding(vertical = 12.dp),
                color = tokens.text, fontFamily = GhostdeckFonts.ui, fontSize = 14.sp,
            )
            Row(horizontalArrangement = Arrangement.End) {
                Button("Undo", "install-undo") { onUndo(install); onDismiss() }
                Button("Put on home", "install-home") { onPutOnHome(install); onDismiss() }
            }
        }
    }
}

@Composable
private fun Button(label: String, tag: String, onClick: () -> Unit) {
    val tokens = LocalTokens.current
    Text(
        label,
        Modifier.heightIn(min = 48.dp).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 14.dp).testTag(tag),
        color = tokens.accent, fontFamily = GhostdeckFonts.ui, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
    )
}
