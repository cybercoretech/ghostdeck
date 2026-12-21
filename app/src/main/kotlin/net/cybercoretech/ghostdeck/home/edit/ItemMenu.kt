package net.cybercoretech.ghostdeck.home.edit

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.home.rememberSheetAlpha
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import net.cybercoretech.ghostdeck.model.AppItem
import net.cybercoretech.ghostdeck.model.AppWidgetItem
import net.cybercoretech.ghostdeck.model.StackItem
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.WidgetVisibility
import net.cybercoretech.ghostdeck.model.FolderItem
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.ItemAction
import net.cybercoretech.ghostdeck.model.LaunchApp
import net.cybercoretech.ghostdeck.model.LaunchShortcut
import net.cybercoretech.ghostdeck.model.ShortcutItem
import net.cybercoretech.ghostdeck.model.ShowShortcuts
import net.cybercoretech.ghostdeck.platform.AppShortcut
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.GlassSurface
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens

private val LIST_MAX_HEIGHT: Dp = 360.dp

/**
 * The long-press menu of a home item (or a drawer app when [inLayout] is false): the app's shortcuts
 * (rows can be dragged onto the home screen), App info, Remove, Hide and the swipe-up action picker.
 * While a shortcut is being dragged [dragging] keeps the menu composed (so the drag gesture survives)
 * but invisible.
 */
@Composable
fun ItemMenu(
    item: Item,
    /** The catalog label (or custom label, shortcut label, folder name), never one guessed from the package. */
    title: String,
    shortcuts: List<AppShortcut>,
    apps: List<AppEntry>,
    dragging: Boolean,
    startInSwipePicker: Boolean,
    onLaunchShortcut: (AppShortcut) -> Unit,
    onShortcutDragStart: (AppShortcut, Offset) -> Unit,
    onShortcutDrag: (Offset) -> Unit,
    onShortcutDragEnd: () -> Unit,
    onAppInfo: () -> Unit,
    onRemove: () -> Unit,
    onHide: () -> Unit,
    onSwipeAction: (ItemAction?) -> Unit,
    onDismiss: () -> Unit,
    /** Widgets: always drawn, or Void (only while relevant, spec 2b.1). */
    onVisibility: (WidgetVisibility) -> Unit = {},
    /** Stacks: takes the shown member out onto the grid. */
    onUnstack: () -> Unit = {},
    /** Folders: asks for a new name. */
    onRename: () -> Unit = {},
    /**
     * Whether [item] is a real home item. A drawer app is not in the layout: Remove, Hide, the swipe-up
     * action and shortcut dragging would silently do nothing (or edit home behind the drawer), so only
     * the rows that apply are shown.
     */
    inLayout: Boolean = true,
    /** A Command Bar result: a first "Why this?" row (design §5.8). */
    onWhyThis: (() -> Unit)? = null,
    /** In the GROUPS view: "In Social (auto)", shown first and not tappable (design §5.10). */
    groupLine: String? = null,
    onMoveToGroup: (() -> Unit)? = null,
    /** Null in usage groups: they describe use, so there is nothing to remove the app from. */
    onRemoveFromGroup: (() -> Unit)? = null,
    /** True over the Command Bar: the menu is drawn fully opaque. */
    opaque: Boolean = false,
    /** Apps: dim in the active deck ([deckName]) or undim (M4a). */
    onToggleDim: (() -> Unit)? = null,
    dimmed: Boolean = false,
    deckName: String = "Home",
    /** Apps: boost in search for the active deck, or remove the boost. */
    onToggleBoost: (() -> Unit)? = null,
    boosted: Boolean = false,
) {
    val tokens = LocalTokens.current
    // Over the Command Bar's result rows (no wallpaper behind) nothing may read through, like Why this?.
    val sheetAlpha = rememberSheetAlpha()
    val alpha = if (opaque) 1f else sheetAlpha
    var picking by remember { mutableStateOf(startInSwipePicker) }
    Box(
        Modifier.fillMaxSize().alpha(if (dragging) 0f else 1f).background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        if (opaque) Box(Modifier.testTag("menu-opaque"))
        GlassSurface(
            Modifier.padding(24.dp).fillMaxWidth().testTag("item-menu")
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            alpha = alpha,
        ) {
            if (picking) {
                SwipeActionPicker(
                    owner = item, apps = apps, shortcuts = shortcuts,
                    onChoose = { onSwipeAction(it); onDismiss() },
                    onBack = { picking = false },
                )
            } else {
                // Scrolls rather than squeezing rows below 48 dp when the menu is taller than the screen
                // (landscape, large text, many shortcuts). Shortcut rows keep their own drag: the child claims it first.
                Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                    Text(
                        title, Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() }.testTag("item-menu-title"),
                        color = tokens.text, fontFamily = GhostdeckFonts.display, fontWeight = FontWeight.SemiBold, fontSize = 18.sp,
                    )
                    groupLine?.let {
                        Text(
                            it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp).testTag("menu-group-line").semantics(mergeDescendants = true) {},
                            color = tokens.muted, fontFamily = GhostdeckFonts.mono, fontSize = 12.sp,
                        )
                    }
                    onWhyThis?.let { MenuRow("Why this?", "menu-why", it) }
                    onMoveToGroup?.let { MenuRow("Move to group…", "menu-move-group", it) }
                    onRemoveFromGroup?.let { MenuRow("Remove from group", "menu-remove-group", it) }
                    if (item is AppItem && inLayout) shortcuts.take(MAX_SHORTCUTS).forEach { shortcut ->
                        ShortcutRow(shortcut, onLaunchShortcut, onShortcutDragStart, onShortcutDrag, onShortcutDragEnd)
                    }
                    if (item is AppItem) MenuRow("App info", "menu-app-info", onAppInfo)
                    if (item is AppItem) onToggleDim?.let { MenuRow(if (dimmed) "Undim" else "Dim in $deckName", "menu-dim", it) }
                    if (item is AppItem) onToggleBoost?.let { MenuRow(if (boosted) "Remove boost" else "Boost in search", "menu-boost", it) }
                    if (inLayout && (item is AppItem || item is ShortcutItem)) MenuRow("Swipe-up action…", "menu-swipe", { picking = true })
                    // Hide works from the drawer too: it hides the app everywhere, like the picker's Hide.
                    if (item is AppItem) MenuRow("Hide", "menu-hide", onHide)
                    val visibility = when (item) {
                        is TileItem -> item.visibility
                        is AppWidgetItem -> item.visibility
                        else -> null
                    }
                    if (visibility != null) {
                        ChoiceRow("Always visible", "menu-always", visibility == WidgetVisibility.ALWAYS) { onVisibility(WidgetVisibility.ALWAYS) }
                        ChoiceRow("Only when relevant (Void)", "menu-void", visibility == WidgetVisibility.VOID) { onVisibility(WidgetVisibility.VOID) }
                    }
                    if (item is StackItem) MenuRow("Take this widget out", "menu-unstack", onUnstack)
                    if (item is FolderItem) MenuRow("Rename", "menu-rename", onRename)
                    if (inLayout) MenuRow("Remove", "menu-remove", onRemove, danger = true)
                }
            }
        }
    }
}

private const val MAX_SHORTCUTS = 5

/** Minimum touch target (spec section 13). */
internal val MIN_TOUCH: Dp = 48.dp

@Composable
private fun MenuRow(label: String, tag: String, onClick: () -> Unit, danger: Boolean = false) {
    val tokens = LocalTokens.current
    Text(
        label,
        Modifier.fillMaxWidth().heightIn(min = MIN_TOUCH).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp).testTag(tag),
        color = if (danger) tokens.error else tokens.text, fontFamily = GhostdeckFonts.ui, fontSize = 15.sp,
    )
}

/** A radio-style row: the selected one is marked and announced as selected. */
@Composable
private fun ChoiceRow(label: String, tag: String, selected: Boolean, onClick: () -> Unit) {
    val tokens = LocalTokens.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = MIN_TOUCH)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(10.dp).clip(CircleShape)
                .background(if (selected) tokens.accent else tokens.muted.copy(alpha = 0.35f)),
        )
        Text(label, Modifier.padding(start = 12.dp), color = tokens.text, fontFamily = GhostdeckFonts.ui, fontSize = 15.sp)
    }
}

@Composable
private fun ShortcutRow(
    shortcut: AppShortcut,
    onLaunch: (AppShortcut) -> Unit,
    onDragStart: (AppShortcut, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
) {
    val tokens = LocalTokens.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    Text(
        shortcut.label,
        Modifier.fillMaxWidth().heightIn(min = MIN_TOUCH)
            .onGloballyPositioned { origin = it.positionInRoot() }
            .pointerInput(shortcut) {
                detectDragGestures(
                    onDragStart = { onDragStart(shortcut, origin + it) },
                    onDrag = { change, _ -> change.consume(); onDrag(origin + change.position) },
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd,
                )
            }
            .clickable { onLaunch(shortcut) }
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("menu-shortcut-${shortcut.id}"),
        color = tokens.accentAlt, fontFamily = GhostdeckFonts.ui, fontSize = 15.sp,
    )
}

/**
 * Chooses what swiping up on [owner] does: nothing, open the owner's shortcut list (apps only),
 * one of the owner's shortcuts, or launch another app. [onChoose] gets `null` for "None".
 */
@Composable
fun SwipeActionPicker(
    owner: Item,
    apps: List<AppEntry>,
    shortcuts: List<AppShortcut>,
    onChoose: (ItemAction?) -> Unit,
    onBack: () -> Unit,
) {
    val tokens = LocalTokens.current
    Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        // The header is the way back: a full-width, at least 48 dp button that TalkBack announces as "Back".
        Text(
            "Swipe-up action",
            Modifier.fillMaxWidth().heightIn(min = MIN_TOUCH)
                .clickable(onClickLabel = "Back", role = Role.Button, onClick = onBack)
                .padding(horizontal = 16.dp, vertical = 12.dp).testTag("swipe-back"),
            color = tokens.text, fontFamily = GhostdeckFonts.display, fontWeight = FontWeight.SemiBold, fontSize = 18.sp,
        )
        LazyColumn(Modifier.heightIn(max = LIST_MAX_HEIGHT)) {
            item { MenuRow("None", "swipe-none", { onChoose(null) }) }
            if (owner is AppItem) item { MenuRow("Show shortcuts", "swipe-show-shortcuts", { onChoose(ShowShortcuts) }) }
            items(shortcuts, key = { "s-${it.id}" }) { s ->
                MenuRow(s.label, "swipe-shortcut-${s.id}", { onChoose(LaunchShortcut(s.packageName, s.id, s.userSerial)) })
            }
            item {
                Text(
                    "Open app", Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                    color = tokens.muted, fontFamily = GhostdeckFonts.mono, fontSize = 11.sp,
                )
            }
            items(apps, key = { "a-${it.key.userSerial}/${it.key.packageName}/${it.key.className}" }) { entry ->
                // The same app can exist in two profiles: say which one this row is.
                val badge = entry.profile.badge()
                MenuRow(
                    if (badge == null) entry.label else "${entry.label} ($badge)",
                    "swipe-app-${entry.key.packageName}-${entry.key.userSerial}",
                    { onChoose(LaunchApp(entry.key)) },
                )
            }
        }
    }
}
