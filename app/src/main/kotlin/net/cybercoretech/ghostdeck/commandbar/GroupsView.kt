package net.cybercoretech.ghostdeck.commandbar

import android.graphics.Rect
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.home.TileEnv
import net.cybercoretech.ghostdeck.search.AppGroup
import net.cybercoretech.ghostdeck.search.GroupKind
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens

/** The id the "BY USE" block collapses under; it starts collapsed. */
internal const val BY_USE = "by-use"

internal const val BY_USE_LAUNCHES_ONLY = "Only launches from Ghostdeck. Turn on Usage Access for more."

/** What the GROUPS view calls back with. Long-presses default to nothing until home wires them. */
class GroupCallbacks(
    val onAppLongPress: (AppEntry, AppGroup) -> Unit = { _, _ -> },
    val onHeaderLongPress: (AppGroup) -> Unit = {},
    val onNewGroup: () -> Unit = {},
)

/** "in Social (auto)": what TalkBack adds to a tile in the GROUPS view. */
internal fun membership(group: AppGroup, auto: Boolean): String = "in ${group.name} (${if (auto) "auto" else "yours"})"

/**
 * The GROUPS view's rows inside the apps grid (design §5.10): rule and purpose groups with collapsible headers,
 * then the BY USE block (collapsed at first), then "+ NEW GROUP".
 */
internal fun LazyGridScope.groupItems(
    groups: List<AppGroup>,
    collapsed: Set<String>,
    onToggle: (String) -> Unit,
    usageAccessOn: Boolean,
    env: TileEnv,
    onLaunch: (AppEntry, Rect?) -> Unit,
    callbacks: GroupCallbacks,
) {
    val (usage, chosen) = groups.partition { it.kind == GroupKind.USAGE }
    fun section(g: AppGroup) {
        item(key = "group-${g.id}", span = { GridItemSpan(maxLineSpan) }) {
            GroupHeader(g, g.id in collapsed, { onToggle(g.id) }, { callbacks.onHeaderLongPress(g) })
        }
        if (g.id !in collapsed) g.members.forEach { m ->
            val k = m.entry.key
            item(key = "g-${g.id}-${k.packageName}-${k.className}-${k.userSerial}") {
                DrawerAppTile(
                    m.entry, env, onLaunch, { callbacks.onAppLongPress(it, g) },
                    tileTag = "group-${g.id}-app-${k.packageName}-${k.userSerial}",
                    extraTalkBack = membership(g, m.auto),
                )
            }
        }
    }
    chosen.forEach(::section)
    if (usage.isNotEmpty()) {
        item(key = "group-$BY_USE", span = { GridItemSpan(maxLineSpan) }) {
            ByUseHeader(BY_USE in collapsed, usageAccessOn) { onToggle(BY_USE) }
        }
        if (BY_USE !in collapsed) usage.forEach(::section)
    }
    item(key = "group-new", span = { GridItemSpan(maxLineSpan) }) { NewGroupRow(callbacks.onNewGroup) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupHeader(group: AppGroup, collapsed: Boolean, onToggle: () -> Unit, onLongPress: () -> Unit) {
    val tokens = LocalTokens.current
    val auto = group.members.any { it.auto }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("group-header-${group.id}")
            .combinedClickable(onClick = onToggle, onLongClick = onLongPress)
            .semantics(mergeDescendants = true) { heading() }
            .padding(start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(if (collapsed) "▸" else "▾", color = tokens.muted, fontFamily = GhostdeckFonts.mono, fontSize = 12.sp)
        Text(
            group.name.uppercase() + if (auto) " · auto" else "",
            color = tokens.accent, fontFamily = GhostdeckFonts.mono, fontSize = 12.sp,
        )
        group.error?.let { Text("rule error", color = tokens.muted, fontFamily = GhostdeckFonts.mono, fontSize = 11.sp) }
    }
}

@Composable
private fun ByUseHeader(collapsed: Boolean, usageAccessOn: Boolean, onToggle: () -> Unit) {
    val tokens = LocalTokens.current
    Column(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("group-header-$BY_USE").clickable(onClick = onToggle)
            .semantics(mergeDescendants = true) { heading() }
            .padding(start = 4.dp, end = 4.dp, top = 12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (collapsed) "▸" else "▾", color = tokens.muted, fontFamily = GhostdeckFonts.mono, fontSize = 12.sp)
            Text("BY USE · 60 DAYS", color = tokens.accent, fontFamily = GhostdeckFonts.mono, fontSize = 12.sp)
        }
        if (!usageAccessOn) Text(BY_USE_LAUNCHES_ONLY, color = tokens.muted, fontSize = 12.sp)
    }
}

@Composable
private fun NewGroupRow(onNewGroup: () -> Unit) {
    val tokens = LocalTokens.current
    Box(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("group-new").clickable(onClick = onNewGroup).padding(start = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text("+ NEW GROUP", color = tokens.accent, fontFamily = GhostdeckFonts.mono, fontSize = 12.sp)
    }
}

/** The `A-Z | GROUPS` toggle beside the ALL APPS label: two 48 dp segments. */
@Composable
internal fun AppsToggle(groupsMode: Boolean, onGroupsMode: (Boolean) -> Unit) {
    val tokens = LocalTokens.current
    val shape = RoundedCornerShape(8.dp)
    Row(Modifier.border(1.dp, tokens.accent.copy(alpha = 0.5f), shape)) {
        listOf(false to "A-Z", true to "GROUPS").forEach { (mode, label) ->
            val on = mode == groupsMode
            Box(
                Modifier.heightIn(min = 48.dp).testTag(if (mode) "apps-toggle-groups" else "apps-toggle-az")
                    .background(if (on) tokens.accent.copy(alpha = 0.2f) else tokens.ground.copy(alpha = 0f), shape)
                    .clickable { onGroupsMode(mode) }
                    .semantics { role = Role.Tab; selected = on }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (on) tokens.accent else tokens.muted, fontFamily = GhostdeckFonts.mono, fontSize = 11.sp)
            }
        }
    }
}
