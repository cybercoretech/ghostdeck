package net.cybercoretech.ghostdeck.home.drawer

import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.Normalizer
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.cybercoretech.ghostdeck.badges.BadgeCounts
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.home.AppImage
import net.cybercoretech.ghostdeck.home.NotificationBadge
import net.cybercoretech.ghostdeck.home.TileEnv
import net.cybercoretech.ghostdeck.home.badgeTalkBack
import net.cybercoretech.ghostdeck.home.edit.MIN_TOUCH
import net.cybercoretech.ghostdeck.home.onAccent
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.BadgeStyle
import net.cybercoretech.ghostdeck.model.GridSize
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens

private val TILE_ICON = 44.dp
private val TILE_MIN_HEIGHT = 84.dp
/** Wide enough to be a real touch target: the strip is the only fast-scroll affordance. */
private val LETTER_STRIP_WIDTH = 48.dp
/** How far the grid has to be pulled down past its top before the drawer closes. */
private val SWIPE_CLOSE = 32.dp
private const val OTHER_LETTER = "…"
private val LETTERS: List<String> = ('A'..'Z').map(Char::toString)

/** One line of the drawer grid: a letter heading, or an app. */
internal sealed interface DrawerRow {
    data class Header(val letter: String) : DrawerRow
    data class App(val entry: AppEntry) : DrawerRow
}

/**
 * The A-Z bucket [label] files under: its first letter, accent-free and uppercased ("Émile" -> "E").
 * Anything that does not start with a letter (blank, a digit, a symbol) goes to the "…" bucket.
 */
internal fun sectionLetter(label: String): String {
    val first = label.firstOrNull { !it.isWhitespace() } ?: return OTHER_LETTER
    // Strip accents so "Émile" files under E, as the catalog's collator sorts it.
    val base = Normalizer.normalize(first.toString(), Normalizer.Form.NFD)
        .firstOrNull { Character.getType(it.code) != Character.NON_SPACING_MARK.toInt() } ?: return OTHER_LETTER
    val upper = base.uppercaseChar()
    return if (upper.isLetter()) upper.toString() else OTHER_LETTER
}

/**
 * The letter a scrub at [y] (in px, from the strip's top) selects in a strip [height] px tall showing
 * [letters]: [y] is mapped across them and clamped to the ends.
 */
internal fun letterAt(y: Float, height: Float, letters: List<String> = LETTERS): String {
    if (letters.isEmpty()) return OTHER_LETTER
    if (height <= 0f) return letters.first()
    val index = ((y / height) * letters.size).toInt().coerceIn(0, letters.lastIndex)
    return letters[index]
}

/**
 * The letters the strip offers for [rows]: A-Z always (so the strip keeps its familiar shape, and a
 * letter with no section is a no-op), plus any other section actually present - the "…" bucket, or a
 * non-Latin first letter - so every header is reachable.
 */
internal fun stripLetters(rows: List<DrawerRow>): List<String> {
    val extras = rows.filterIsInstance<DrawerRow.Header>().map { it.letter }.filter { it !in LETTERS }.distinct()
    return LETTERS + extras
}

/**
 * [apps] (already sorted by the catalog) as grid rows: one header before each letter's first app,
 * and only the matching apps (no headers) while [query] is non-blank.
 */
internal fun drawerRows(apps: List<AppEntry>, query: String): List<DrawerRow> {
    val q = query.trim()
    val matches = if (q.isEmpty()) apps else apps.filter { it.label.contains(q, ignoreCase = true) }
    if (q.isNotEmpty()) return matches.map { DrawerRow.App(it) }
    val rows = mutableListOf<DrawerRow>()
    val headed = mutableSetOf<String>()
    matches.forEach { entry ->
        val letter = sectionLetter(entry.label)
        if (headed.add(letter)) rows += DrawerRow.Header(letter)
        rows += DrawerRow.App(entry)
    }
    return rows
}

private fun List<DrawerRow>.indexOfSection(letter: String): Int =
    indexOfFirst { it is DrawerRow.Header && it.letter == letter }

/**
 * The full-screen app drawer: a search field, an A-Z grid of [apps] (minus [hidden]) and a right-edge
 * letter strip that jumps to a section. Tiles launch through [onLaunch] and long-press through
 * [onLongPress]; a tap on empty space or Back calls [onClose]. [backEnabled] is false while a layer
 * above the drawer (the item menu) owns Back.
 */
@Composable
fun AppDrawer(
    apps: List<AppEntry>,
    hidden: Set<AppKey>,
    env: TileEnv,
    onLaunch: (AppEntry, Rect?) -> Unit,
    onLongPress: (AppEntry) -> Unit,
    onClose: () -> Unit,
    backEnabled: Boolean = true,
    /** The home grid: the drawer follows its column count (spec Non-goals: no separate drawer grid size). */
    grid: GridSize = GridSize(),
) {
    val tokens = LocalTokens.current
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(apps, hidden) { apps.filter { it.key !in hidden } }
    val rows = remember(shown, query) { drawerRows(shown, query) }
    val gridState = rememberLazyGridState()
    BackHandler(enabled = backEnabled) { onClose() }
    // A downward drag past the top of the grid closes too (spec Goal: swipe down closes the drawer).
    val closeThreshold = with(LocalDensity.current) { SWIPE_CLOSE.toPx() }
    val pulledDown = remember { floatArrayOf(0f) }
    val fired = remember { booleanArrayOf(false) }
    val latestOnClose = rememberUpdatedState(onClose)
    val closeOnOverscroll = remember(gridState, closeThreshold) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Scrolling back up re-arms the pull.
                if (available.y < 0f) {
                    pulledDown[0] = 0f
                    fired[0] = false
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || fired[0]) return Offset.Zero
                if (available.y <= 0f) {
                    if (consumed.y < 0f) pulledDown[0] = 0f
                    return Offset.Zero
                }
                val atTop = gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0
                if (!atTop) {
                    pulledDown[0] = 0f
                    return Offset.Zero
                }
                pulledDown[0] += available.y
                if (pulledDown[0] >= closeThreshold) {
                    pulledDown[0] = 0f
                    fired[0] = true
                    latestOnClose.value()
                }
                return Offset.Zero
            }
        }
    }
    // Typing can shrink the list under the scroll position: go back to the top instead of past the end.
    LaunchedEffect(rows.size) {
        if (rows.isNotEmpty() && gridState.firstVisibleItemIndex > rows.lastIndex) gridState.scrollToItem(0)
    }
    Box(
        Modifier.fillMaxSize().testTag("app-drawer")
            .background(tokens.glass.copy(alpha = tokens.glassAlpha))
            .nestedScroll(closeOnOverscroll)
            // A tap on empty space (the scrim) closes. Taps on the field, tiles or letters are consumed first.
            .pointerInput(Unit) { detectTapGestures { onClose() } },
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(12.dp)) {
            DrawerSearch(query, onChange = { query = it })
            Box(Modifier.fillMaxWidth().weight(1f)) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(grid.cols),
                    state = gridState,
                    contentPadding = PaddingValues(end = LETTER_STRIP_WIDTH, bottom = 24.dp),
                    modifier = Modifier.fillMaxSize().testTag("drawer-grid"),
                ) {
                    rows.forEach { row ->
                        when (row) {
                            is DrawerRow.Header -> item(key = "header-${row.letter}", span = { GridItemSpan(maxLineSpan) }) {
                                DrawerHeader(row.letter)
                            }
                            is DrawerRow.App -> item(key = "app-${row.entry.key.packageName}-${row.entry.key.className}-${row.entry.key.userSerial}") {
                                DrawerAppTile(row.entry, env, onLaunch, onLongPress)
                            }
                        }
                    }
                }
                var scrubLetter by remember { mutableStateOf<String?>(null) }
                LetterStrip(
                    Modifier.align(Alignment.CenterEnd),
                    rows = rows,
                    gridState = gridState,
                    scrubLetter = scrubLetter,
                    onScrub = { scrubLetter = it },
                )
                // The letter the finger is on, so a scrub across a 48 dp strip stays legible.
                scrubLetter?.let { letter ->
                    Box(
                        Modifier.align(Alignment.Center).size(72.dp).testTag("drawer-scrub-bubble")
                            .background(tokens.glass.copy(alpha = tokens.glassAlpha), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(letter, color = tokens.accent, fontFamily = GhostdeckFonts.display, fontWeight = FontWeight.Bold, fontSize = 30.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerSearch(query: String, onChange: (String) -> Unit) {
    val tokens = LocalTokens.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = MIN_TOUCH)
            .background(tokens.border.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = tokens.text, fontFamily = GhostdeckFonts.ui, fontSize = 16.sp),
            cursorBrush = SolidColor(tokens.accent),
            modifier = Modifier.weight(1f).heightIn(min = MIN_TOUCH).testTag("drawer-search")
                .semantics { contentDescription = "Search apps" },
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth()) {
                    // The field's own description names it; the placeholder is only visual.
                    if (query.isEmpty()) Text(
                        "Search apps", Modifier.clearAndSetSemantics {},
                        color = tokens.muted, fontFamily = GhostdeckFonts.ui, fontSize = 16.sp,
                    )
                    field()
                }
            },
        )
        if (query.isNotEmpty()) {
            Box(
                Modifier.size(MIN_TOUCH).testTag("drawer-search-clear")
                    .clickable { onChange("") }
                    .semantics { contentDescription = "Clear search" },
                contentAlignment = Alignment.Center,
            ) {
                Text("×", Modifier.clearAndSetSemantics {}, color = tokens.muted, fontFamily = GhostdeckFonts.ui, fontSize = 22.sp)
            }
        }
    }
}

/**
 * The right-edge fast-scroll strip. The whole 48 dp column is one scrub area: pressing or dragging
 * maps the finger's Y to a letter and jumps there (a no-op for a letter with no section), and the
 * letter under the finger is reported through [onScrub] so the drawer can show it. Each letter keeps
 * its own tag and a TalkBack click action, so the strip stays usable without a precise touch.
 */
@Composable
private fun LetterStrip(
    modifier: Modifier,
    rows: List<DrawerRow>,
    gridState: LazyGridState,
    scrubLetter: String?,
    onScrub: (String?) -> Unit,
) {
    val tokens = LocalTokens.current
    val scope = rememberCoroutineScope()
    val letters = remember(rows) { stripLetters(rows) }
    var jump by remember { mutableStateOf<Job?>(null) }
    fun jumpTo(letter: String) {
        // Cancel first, even for a letter with no section: an earlier glide must not keep running.
        jump?.cancel()
        val index = rows.indexOfSection(letter)
        if (index < 0) return
        // A fast scrub changes letter many times: the newest jump wins over the one still gliding.
        jump = scope.launch { gridState.animateScrollToItem(index) }
    }
    Column(
        modifier.width(LETTER_STRIP_WIDTH).fillMaxHeight().padding(vertical = 8.dp)
            .pointerInput(rows) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    try {
                        var letter = letterAt(down.position.y, size.height.toFloat(), letters)
                        onScrub(letter)
                        jumpTo(letter)
                        down.consume()
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val next = letterAt(change.position.y, size.height.toFloat(), letters)
                            if (next != letter) {
                                letter = next
                                onScrub(next)
                                jumpTo(next)
                            }
                            change.consume()
                        }
                    } finally {
                        // A cancelled gesture still owes the caller the end of the scrub.
                        onScrub(null)
                    }
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Each letter gets an equal slot: 26 fixed-height rows would overflow a short screen.
        letters.forEach { letter ->
            Box(
                Modifier.weight(1f).width(LETTER_STRIP_WIDTH).testTag("drawer-letter-$letter")
                    .semantics(mergeDescendants = true) { onClick(label = "Jump to $letter") { jumpTo(letter); true } },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    letter,
                    color = if (scrubLetter == letter) tokens.accent else tokens.muted,
                    fontFamily = GhostdeckFonts.mono, fontSize = 10.sp,
                )
            }
        }
    }
}

@Composable
private fun DrawerHeader(letter: String) {
    val tokens = LocalTokens.current
    Text(
        letter,
        Modifier.fillMaxWidth().testTag("drawer-header-$letter").padding(start = 4.dp, top = 10.dp, bottom = 4.dp),
        color = tokens.accent, fontFamily = GhostdeckFonts.display, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
    )
}

@Composable
private fun DrawerAppTile(entry: AppEntry, env: TileEnv, onLaunch: (AppEntry, Rect?) -> Unit, onLongPress: (AppEntry) -> Unit) {
    val tokens = LocalTokens.current
    val tag = "${entry.key.packageName}-${entry.key.userSerial}"
    val count = env.badges[BadgeCounts.key(entry.key.packageName, entry.key.userSerial)] ?: 0
    var bounds: Rect? by remember { mutableStateOf(null) }
    Column(
        Modifier.fillMaxWidth().heightIn(min = TILE_MIN_HEIGHT)
            .testTag("drawer-app-$tag")
            .onGloballyPositioned {
                bounds = it.boundsInWindow().let { r -> Rect(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt()) }
            }
            .combinedClickable(onClick = { onLaunch(entry, bounds) }, onLongClick = { onLongPress(entry) })
            .semantics(mergeDescendants = true) { contentDescription = drawerTalkBack(entry, env.badgeStyle, count) }
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.size(TILE_ICON)) {
            AppImage(entry.key, TILE_ICON, env.icons)
            profileMark(entry.profile)?.let { mark ->
                Text(
                    mark,
                    Modifier.align(Alignment.BottomStart).testTag("drawer-profile-$tag")
                        .background(tokens.accentAlt, CircleShape).padding(horizontal = 4.dp)
                        // The tile's description already says the profile: this mark is only a picture of it.
                        .clearAndSetSemantics {},
                    color = onAccent(tokens.accentAlt), fontFamily = GhostdeckFonts.mono, fontSize = 9.sp,
                )
            }
            Box(Modifier.align(Alignment.TopEnd).clearAndSetSemantics {}) {
                NotificationBadge(
                    style = env.badgeStyle, count = count, iconSize = TILE_ICON, tag = "drawer-badge-$tag",
                )
            }
        }
        Text(
            entry.label,
            Modifier.fillMaxWidth().clearAndSetSemantics {},
            color = tokens.text, fontFamily = GhostdeckFonts.ui, fontSize = 11.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}

/** The letter shown on a profile mark; null for personal apps. The tile's description speaks it. */
private fun profileMark(kind: ProfileKind): String? = when (kind) {
    ProfileKind.WORK -> "W"
    ProfileKind.PRIVATE -> "P"
    else -> null
}

private fun drawerTalkBack(entry: AppEntry, badgeStyle: BadgeStyle, count: Int): String {
    val base = badgeTalkBack(entry.label, badgeStyle, count) ?: entry.label
    val profile = when (entry.profile) {
        ProfileKind.WORK -> "work"
        ProfileKind.PRIVATE -> "private"
        else -> null
    }
    return if (profile == null) base else "$base, $profile"
}
