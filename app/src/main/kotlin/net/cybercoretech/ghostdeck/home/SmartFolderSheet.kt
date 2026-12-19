package net.cybercoretech.ghostdeck.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.commandbar.DrawerAppTile
import net.cybercoretech.ghostdeck.model.SmartFolderItem
import net.cybercoretech.ghostdeck.search.AppGroup
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.GlassSurface
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens

private const val COLUMNS = 4

/**
 * A Smart Folder opened (design §5.10): its group's apps, live. Membership is the group's, so there is no
 * "move out"; "Edit group" opens the group's menu instead. A deleted group says so and offers Remove.
 */
@Composable
fun SmartFolderSheet(
    folder: SmartFolderItem,
    group: AppGroup?,
    env: TileEnv,
    onLongPressApp: (AppEntry) -> Unit,
    onEditGroup: (AppGroup) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = LocalTokens.current
    val alpha = rememberSheetAlpha()
    BackHandler { onDismiss() }
    val members = remember(group, env.apps) {
        val shown = env.smartMembers(folder).toSet()
        group?.members?.map { it.entry }?.filter { it.key in shown }.orEmpty()
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            Modifier.padding(24.dp).fillMaxWidth().testTag("smart-folder-sheet")
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            alpha = alpha,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    group?.name ?: GROUP_REMOVED, Modifier.semantics { heading() },
                    color = tokens.text, fontFamily = GhostdeckFonts.display, fontWeight = FontWeight.SemiBold, fontSize = 20.sp,
                )
                when {
                    group == null -> {
                        Text("This folder's group was deleted.", color = tokens.muted, fontSize = 14.sp)
                        Action("Remove from home", "smart-folder-remove", tokens.error, onRemove)
                    }
                    members.isEmpty() -> Text("No apps", color = tokens.muted, fontSize = 14.sp)
                    else -> members.chunked(COLUMNS).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { e ->
                                Box(Modifier.weight(1f)) {
                                    DrawerAppTile(
                                        e, env,
                                        onLaunch = { app, bounds -> env.launcher.launch(app.key, bounds); onDismiss() },
                                        onLongPress = onLongPressApp,
                                        tileTag = "smart-folder-app-${e.key.packageName}-${e.key.userSerial}",
                                    )
                                }
                            }
                            repeat(COLUMNS - row.size) { Box(Modifier.weight(1f)) }
                        }
                    }
                }
                if (group != null) Action("Edit group", "smart-folder-edit", tokens.accent) { onEditGroup(group) }
            }
        }
    }
}

@Composable
private fun Action(label: String, tag: String, color: Color, onClick: () -> Unit) {
    Text(
        label,
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(vertical = 12.dp).testTag(tag),
        color = color, fontFamily = GhostdeckFonts.mono, fontSize = 13.sp,
    )
}
