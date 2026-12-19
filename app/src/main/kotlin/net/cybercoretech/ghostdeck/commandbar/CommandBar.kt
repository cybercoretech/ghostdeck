package net.cybercoretech.ghostdeck.commandbar

import android.app.Activity
import android.graphics.Rect
import android.view.WindowManager
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.home.TileEnv
import net.cybercoretech.ghostdeck.home.edit.MIN_TOUCH
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.GridSize
import net.cybercoretech.ghostdeck.model.OpenApp
import net.cybercoretech.ghostdeck.search.ResultKind
import net.cybercoretech.ghostdeck.search.AppGroup
import net.cybercoretech.ghostdeck.search.SearchResult
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens
import android.os.Build
import net.cybercoretech.ghostdeck.ui.theme.LocalMotionPolicy
import net.cybercoretech.ghostdeck.ui.theme.terminalTexture
import net.cybercoretech.ghostdeck.ui.theme.textureMode

/** How long typing must pause before TalkBack hears the result count. */
private const val ANNOUNCE_DELAY_MS = 300L

/** An app tile in the apps view or Recent, as a result row would run it. */
internal fun appResult(entry: AppEntry) = SearchResult(
    id = "app:${entry.key.packageName}/${entry.key.className}/${entry.key.userSerial}",
    title = entry.label, subtitle = null, kind = ResultKind.APP, action = OpenApp(entry.key), app = entry,
    score = 1.0, reasons = emptyList(),
)

/**
 * The Command Bar (design §5.8): the input at the bottom, by the thumb; above it Recent + the A-Z apps view
 * while nothing is typed (or `apps`), otherwise the results with the best one nearest the input.
 * Enter or Go runs the selected row, ↑/↓ move, Tab or → accepts the hint, Esc and Back close.
 */
@Composable
fun CommandBar(
    state: CommandBarState,
    apps: List<AppEntry>,
    hidden: Set<AppKey>,
    recent: List<AppEntry>,
    env: TileEnv,
    grid: GridSize,
    /** A row run, with its index in the results; apps-view taps pass -1. */
    onRun: (SearchResult, Int, Rect?) -> Unit,
    onLongPressApp: (AppEntry) -> Unit,
    onClose: () -> Unit,
    backEnabled: Boolean = true,
    initialText: String = "",
    /** Kept searches (Keep history), newest first; up to 3 show as chips while nothing is typed. */
    recentQueries: List<String> = emptyList(),
    /** A long-press on an app result (home adds Why this? to the app menu); other rows open Why this? here. */
    onLongPressResult: (SearchResult) -> Unit = { r -> r.app?.let(onLongPressApp) },
    /** Smart Groups for the GROUPS view (design §5.10). */
    groups: List<AppGroup> = emptyList(),
    usageAccessOn: Boolean = false,
    groupCallbacks: GroupCallbacks = GroupCallbacks(onAppLongPress = { e, _ -> onLongPressApp(e) }),
    /** Prefs.textures: "on", "subtle" or "off" (design §6). */
    textures: String = "subtle",
    /** A-Z (false) or GROUPS (true). Home owns it so the choice survives closing the bar (design §5.8). */
    groupsModeState: MutableState<Boolean> = rememberSaveable { mutableStateOf(false) },
) {
    val tokens = LocalTokens.current
    var why by remember { mutableStateOf<SearchResult?>(null) }
    // Why this? is about one result: a new query closes it.
    LaunchedEffect(state.query) { why = null }
    var groupsMode by groupsModeState
    BackHandler(enabled = backEnabled && why == null) { onClose() }
    ResizeForKeyboard()
    LaunchedEffect(Unit) { if (initialText.isNotEmpty()) state.onQuery(initialText) }
    val runSelected: () -> Unit = { state.results.getOrNull(state.selected)?.let { onRun(it, state.selected, null) } }
    Box(
        Modifier.fillMaxSize().testTag("command-bar")
            // Opaque: on a device home's tiles and labels read through any translucency and muddle the grid.
            .background(tokens.ground.copy(alpha = 1f))
            .terminalTexture(
                LocalMotionPolicy.current.let { textureMode(Build.VERSION.SDK_INT, textures, it.reduceMotion, it.powerSave) },
                subtle = textures != "on",
            ),
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(12.dp)) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                if (state.showsAppsView) {
                    AppsView(
                        apps, hidden, env, grid,
                        onLaunch = { entry, bounds -> onRun(appResult(entry), -1, bounds) },
                        onLongPress = onLongPressApp,
                        onPullDown = onClose,
                        modifier = Modifier.fillMaxSize(),
                        groups = if (groupsMode) groups else null,
                        usageAccessOn = usageAccessOn,
                        groupCallbacks = groupCallbacks,
                        header = {
                            val searches = recentQueries.take(MAX_SEARCH_CHIPS)
                            if (searches.isNotEmpty()) {
                                item(key = "label-searches", span = { GridItemSpan(maxLineSpan) }) { SectionLabel("SEARCHES") }
                                item(key = "searches", span = { GridItemSpan(maxLineSpan) }) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        searches.forEachIndexed { i, q -> SearchChip(q, i) { state.onQuery(q) } }
                                    }
                                }
                            }
                            val shown = recent.filter { it.key !in hidden }.take(grid.cols)
                            if (shown.isNotEmpty()) {
                                item(key = "label-recent", span = { GridItemSpan(maxLineSpan) }) { SectionLabel("RECENT") }
                                item(key = "recent", span = { GridItemSpan(maxLineSpan) }) {
                                    Row(Modifier.fillMaxWidth().testTag("command-recent")) {
                                        shown.forEach { entry ->
                                            Box(Modifier.weight(1f)) {
                                                DrawerAppTile(entry, env, { e, b -> onRun(appResult(e), -1, b) }, onLongPressApp)
                                            }
                                        }
                                        repeat(grid.cols - shown.size) { Box(Modifier.weight(1f)) }
                                    }
                                }
                            }
                            item(key = "label-all", span = { GridItemSpan(maxLineSpan) }) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f)) { SectionLabel("ALL APPS") }
                                    AppsToggle(groupsMode) { groupsMode = it }
                                }
                            }
                        },
                    )
                } else {
                    LazyColumn(Modifier.fillMaxSize().testTag("command-results"), reverseLayout = true) {
                        itemsIndexed(state.results, key = { _, r -> r.id }) { index, r ->
                            ResultRow(
                                r, index, selected = index == state.selected,
                                onRun = { onRun(r, index, null) },
                                onLongPress = { if (r.app != null) onLongPressResult(r) else why = r },
                            )
                        }
                    }
                }
            }
            ResultCount(state)
            Box(Modifier.fillMaxWidth().height(1.dp).background(tokens.accent))
            CommandInput(state, runSelected, onClose)
        }
        why?.let { WhyThisSheet(it) { why = null } }
    }
}

/** The empty bar shows at most this many kept searches. */
private const val MAX_SEARCH_CHIPS = 3

/** A kept search as a mono chip; a tap types it into the bar. */
@Composable
private fun SearchChip(text: String, index: Int, onClick: () -> Unit) {
    val tokens = LocalTokens.current
    Box(
        Modifier.heightIn(min = MIN_TOUCH).background(tokens.accent.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).testTag("recent-search-$index").padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = tokens.text, fontFamily = GhostdeckFonts.mono, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Home pans for a keyboard (manifest adjustPan, so home never resizes). While the bar is up the window resizes
 * instead, so imePadding lifts the input exactly onto the keyboard; the old mode comes back when the bar closes.
 */
@Composable
private fun ResizeForKeyboard() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
            ?: (view.parent as? DialogWindowProvider)?.window
        val before = window?.attributes?.softInputMode
        window?.setSoftInputMode(
            (before ?: 0) and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv() or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
        )
        onDispose { if (before != null) window.setSoftInputMode(before) }
    }
}

@Composable
private fun SectionLabel(text: String) {
    val tokens = LocalTokens.current
    Text(
        "❯ $text", Modifier.padding(start = 4.dp, top = 10.dp, bottom = 4.dp),
        color = tokens.muted, fontFamily = GhostdeckFonts.mono, fontSize = 11.sp,
    )
}

/** A polite live region: "3 results", once typing pauses. Invisible; only TalkBack reads it. */
@Composable
private fun ResultCount(state: CommandBarState) {
    var spoken by remember { mutableStateOf("") }
    LaunchedEffect(state.results, state.showsAppsView) {
        delay(ANNOUNCE_DELAY_MS)
        spoken = if (state.showsAppsView) "" else "${state.results.size} results"
    }
    Box(
        Modifier.size(1.dp).alpha(0f).testTag("command-count")
            .semantics { liveRegion = LiveRegionMode.Polite; contentDescription = spoken },
    )
}

@Composable
private fun CommandInput(state: CommandBarState, runSelected: () -> Unit, onClose: () -> Unit) {
    val tokens = LocalTokens.current
    val focus = remember { FocusRequester() }
    var field by remember { mutableStateOf(TextFieldValue(state.query, TextRange(state.query.length))) }
    // Text set from outside (the hint, a typed key from home) moves the caret to the end.
    if (field.text != state.query) field = TextFieldValue(state.query, TextRange(state.query.length))
    LaunchedEffect(Unit) { focus.requestFocus() }
    val style = TextStyle(color = tokens.text, fontFamily = GhostdeckFonts.mono, fontSize = 16.sp)
    Row(Modifier.fillMaxWidth().heightIn(min = MIN_TOUCH).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("❯ ", Modifier.clearAndSetSemantics {}, color = tokens.accent, fontFamily = GhostdeckFonts.mono, fontSize = 16.sp)
        BasicTextField(
            value = field,
            onValueChange = { field = it; if (it.text != state.query) state.onQuery(it.text) },
            singleLine = true,
            textStyle = style,
            cursorBrush = SolidColor(tokens.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { runSelected() }),
            modifier = Modifier.weight(1f).heightIn(min = MIN_TOUCH).focusRequester(focus).testTag("command-input")
                .semantics { contentDescription = "Command bar" }
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        Key.Enter, Key.NumPadEnter -> { runSelected(); true }
                        // The best result sits at the bottom: up goes to the next one.
                        Key.DirectionUp -> { state.move(1); true }
                        Key.DirectionDown -> { state.move(-1); true }
                        Key.Tab -> { if (state.hint != null) state.acceptHint(); true }
                        Key.DirectionRight -> if (state.hint != null && field.selection.end == field.text.length) { state.acceptHint(); true } else false
                        Key.Escape -> { onClose(); true }
                        else -> false
                    }
                },
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                    state.hint?.let { hint ->
                        // The typed text, invisible, then the hint in muted mono: it lines up after the caret.
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = Color.Transparent)) { append(state.query) }
                                withStyle(SpanStyle(color = tokens.muted)) { append(hint) }
                            },
                            Modifier.testTag("command-hint").clearAndSetSemantics {},
                            style = style,
                        )
                    }
                    if (state.query.isEmpty()) {
                        Text("Search apps, type a sum, timer 10m…", Modifier.clearAndSetSemantics {}, style = style.copy(color = tokens.muted))
                    }
                    inner()
                }
            },
        )
        if (state.query.isNotEmpty()) {
            Box(
                Modifier.size(MIN_TOUCH).testTag("command-clear").clickable { state.onQuery("") }
                    .semantics { contentDescription = "Clear" },
                contentAlignment = Alignment.Center,
            ) {
                Text("×", Modifier.clearAndSetSemantics {}, color = tokens.muted, fontFamily = GhostdeckFonts.mono, fontSize = 20.sp)
            }
        }
    }
}
