package net.cybercoretech.ghostdeck.home

import net.cybercoretech.ghostdeck.model.ShowDeckWhy
import net.cybercoretech.ghostdeck.model.Unpin
import net.cybercoretech.ghostdeck.model.PinDeck
import net.cybercoretech.ghostdeck.model.SwitchDeck
import net.cybercoretech.ghostdeck.search.DeckRef
import android.app.WallpaperManager
import android.content.Context
import android.os.IBinder
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.PointerEventPass
import net.cybercoretech.ghostdeck.model.TileKind
import net.cybercoretech.ghostdeck.model.WidgetVisibility
import net.cybercoretech.ghostdeck.widgets.WidgetRegistry
import kotlinx.coroutines.flow.Flow
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import net.cybercoretech.ghostdeck.catalog.CatalogState
import net.cybercoretech.ghostdeck.edit.DragSource
import net.cybercoretech.ghostdeck.edit.DropOutcome
import net.cybercoretech.ghostdeck.edit.placeFirstFree
import net.cybercoretech.ghostdeck.edit.setHidden
import net.cybercoretech.ghostdeck.home.edit.AppPickerSheet
import net.cybercoretech.ghostdeck.home.edit.WidgetPickerSheet
import net.cybercoretech.ghostdeck.model.SUB
import net.cybercoretech.ghostdeck.widgets.host.ProviderEntry
import net.cybercoretech.ghostdeck.widgets.host.WidgetProviderSource
import net.cybercoretech.ghostdeck.widgets.host.clampToProviderMin
import net.cybercoretech.ghostdeck.widgets.host.pickableProviders
import net.cybercoretech.ghostdeck.home.edit.DragLayer
import net.cybercoretech.ghostdeck.home.edit.EditBar
import net.cybercoretech.ghostdeck.home.edit.EditCallbacks
import net.cybercoretech.ghostdeck.home.edit.EditSession
import net.cybercoretech.ghostdeck.home.edit.ItemMenu
import net.cybercoretech.ghostdeck.home.edit.MIN_TOUCH
import net.cybercoretech.ghostdeck.home.edit.editGestures
import net.cybercoretech.ghostdeck.commandbar.CommandBar
import net.cybercoretech.ghostdeck.commandbar.CommandBarDeps
import net.cybercoretech.ghostdeck.commandbar.CommandBarState
import net.cybercoretech.ghostdeck.model.OpenApp
import net.cybercoretech.ghostdeck.commandbar.WhyThisSheet
import net.cybercoretech.ghostdeck.model.AllowContactsSearch
import net.cybercoretech.ghostdeck.model.OpenSettings
import net.cybercoretech.ghostdeck.search.SearchResult
import net.cybercoretech.ghostdeck.model.SettingsTarget
import net.cybercoretech.ghostdeck.search.SearchContext
import net.cybercoretech.ghostdeck.search.SearchEngine
import net.cybercoretech.ghostdeck.search.recent
import kotlinx.coroutines.flow.emptyFlow
import net.cybercoretech.ghostdeck.model.AppItem
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.ItemIds
import net.cybercoretech.ghostdeck.model.allAppKeys
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.LayoutResult
import net.cybercoretech.ghostdeck.model.Page
import net.cybercoretech.ghostdeck.model.ShortcutItem
import net.cybercoretech.ghostdeck.model.SmartFolderItem
import net.cybercoretech.ghostdeck.model.StackItem
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.addPage
import net.cybercoretech.ghostdeck.model.remove
import net.cybercoretech.ghostdeck.model.removePage
import net.cybercoretech.ghostdeck.model.renameFolder
import net.cybercoretech.ghostdeck.model.setSpan
import net.cybercoretech.ghostdeck.model.setStackShown
import net.cybercoretech.ghostdeck.model.takeOutOfFolder
import net.cybercoretech.ghostdeck.model.setWidgetVisibility
import net.cybercoretech.ghostdeck.model.unstack
import net.cybercoretech.ghostdeck.model.setSwipeUp
import net.cybercoretech.ghostdeck.platform.AppShortcut
import net.cybercoretech.ghostdeck.model.AppWidgetItem
import net.cybercoretech.ghostdeck.model.FolderItem
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.findItem
import net.cybercoretech.ghostdeck.platform.AppLauncher
import net.cybercoretech.ghostdeck.icons.IconProvider
import net.cybercoretech.ghostdeck.theme.Contrast
import net.cybercoretech.ghostdeck.theme.ThemePack
import net.cybercoretech.ghostdeck.ui.theme.AmbientOrbs
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckTokens
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckTheme
import net.cybercoretech.ghostdeck.ui.theme.GlassSurface
import net.cybercoretech.ghostdeck.ui.theme.LocalMotionPolicy
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens
import net.cybercoretech.ghostdeck.model.updateRule
import net.cybercoretech.ghostdeck.model.removeRule
import net.cybercoretech.ghostdeck.model.rename
import net.cybercoretech.ghostdeck.model.pin
import net.cybercoretech.ghostdeck.model.move
import net.cybercoretech.ghostdeck.model.exclude
import net.cybercoretech.ghostdeck.model.addRule
import net.cybercoretech.ghostdeck.model.SmartGroups
import net.cybercoretech.ghostdeck.commandbar.membership
import net.cybercoretech.ghostdeck.commandbar.moveTargets
import net.cybercoretech.ghostdeck.commandbar.GroupEditorSheet
import net.cybercoretech.ghostdeck.commandbar.GroupPickerSheet
import net.cybercoretech.ghostdeck.commandbar.GroupHeaderMenu
import net.cybercoretech.ghostdeck.commandbar.GroupCallbacks
import net.cybercoretech.ghostdeck.search.GroupKind
import net.cybercoretech.ghostdeck.search.AppGroup

private const val PAGE_SWIPE_DP = 32
private const val EDGE_DP = 40
private const val EDGE_TICK_MS = 100L
private const val EDGE_HOLD_MS = 500L

/** What the item menu is open on: a home item (looked up in the layout) or a Command Bar app (which is not in it). */
private sealed interface MenuTarget {
    data class Home(val itemId: String) : MenuTarget
    /** An app from the Command Bar; [why] is set when it came from a result row, so the menu offers Why this?. */
    data class Drawer(val item: Item, val why: SearchResult? = null, val group: AppGroup? = null) : MenuTarget
}

/** The group editor's job: a new rule group ([group] null), a rename, or a rule edit. */
private data class GroupEdit(val group: AppGroup?, val rename: Boolean)

/**
 * The home screen. It paints no opaque ground: the window shows the wallpaper and the orbs sit translucently over it.
 * Page swipes that no icon consumed go to [onSwipeUp] / [onSwipeDown].
 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    pack: ThemePack,
    launcher: AppLauncher,
    icons: IconProvider,
    homePresses: Flow<Unit>,
    onPageChanged: (Int) -> Unit,
    onSwipeUp: () -> Unit,
    onSwipeDown: () -> Unit,
    onDismissIssue: () -> Unit = {},
    /** The one trigger for edit mode (M5 replaces the long-press with the radial menu's "Edit home"). */
    onEmptyLongPress: () -> Unit = {},
    onDoneEditing: () -> Unit = {},
    /** Edits are transforms applied to the current layout, never snapshots, so concurrent catalog changes survive. */
    onLayoutChange: ((Layout) -> Layout) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    /** Where page positions are sent for the wallpaper parallax; defaults to the system WallpaperManager. */
    wallpaperOffsets: WallpaperOffsets? = null,
    /** Test hook: called each time a tile composes (recomposition counting). */
    onTileComposed: ((String) -> Unit)? = null,
    /** Renderers and Void relevance for widgets; AppContainer's in the app. */
    widgets: WidgetRegistry? = null,
    /** Builds the provider source for the real cell size in dp; null means no Android widgets are offered. */
    widgetProviders: ((cellWidthDp: Int, cellHeightDp: Int) -> WidgetProviderSource)? = null,
    /** A built-in tile was chosen in the widget picker. */
    onAddTile: (TileKind) -> Unit = {},
    /** An Android widget was chosen in the widget picker; the activity runs the bind flow. */
    onPickProvider: (ProviderEntry) -> Unit = {},
    /** True while a bind is in flight: the picker's Android widget rows are disabled. */
    widgetBusy: Boolean = false,
    /** The Command Bar's engine and runners; null gives a plain engine that only opens apps (tests). */
    commandBar: CommandBarDeps? = null,
    /** Printable keys typed on home (a hardware keyboard): each opens the bar with that character. */
    typedKeys: Flow<Char> = emptyFlow(),
    /** Smart Groups edits (design §5.10): transforms of the config's choices, like [onLayoutChange]. */
    onGroupsChange: ((SmartGroups) -> SmartGroups) -> Unit = {},
    /** "Put on home" on a group header: home gets a Smart Folder for that group. */
    onPutGroupOnHome: (String) -> Unit = {},
    /** Packages installed while Ghostdeck runs: each shows the "installed → added to" snackbar. */
    newInstalls: Flow<NewInstall> = emptyFlow(),
    onUndoInstall: (NewInstall) -> Unit = {},
    onPutInstallOnHome: (NewInstall) -> Unit = {},
    /** Context Decks (M4a): switching, pins and deck edits. */
    decks: DeckCallbacks = DeckCallbacks(),
) {
    GhostdeckTheme(pack) {
        val registry = widgets ?: remember { WidgetRegistry() }
        val tokens = LocalTokens.current
        val reduceMotion = LocalMotionPolicy.current.reduceMotion
        val layoutPageCount = state.layout.pages.size.coerceAtLeast(1)
        val scope = rememberCoroutineScope()
        var openFolderId by remember { mutableStateOf<String?>(null) }
        var openSmartFolderId by remember { mutableStateOf<String?>(null) }
        var menu by remember { mutableStateOf<MenuTarget?>(null) }
        var whyResult by remember { mutableStateOf<SearchResult?>(null) }
        var groupMenu by remember { mutableStateOf<AppGroup?>(null) }
        var groupPicker by remember { mutableStateOf<Pair<AppKey, AppGroup>?>(null) }
        var deckSheetOpen by remember { mutableStateOf(false) }
        var deckSwitcherOpen by remember { mutableStateOf(false) }
        var groupEdit by remember { mutableStateOf<GroupEdit?>(null) }
        var shownInstall by remember { mutableStateOf<NewInstall?>(null) }
        LaunchedEffect(newInstalls) { newInstalls.collect { shownInstall = it } }
        var renaming by remember { mutableStateOf<FolderItem?>(null) }
        var showPicker by remember { mutableStateOf(false) }
        var showWidgetPicker by remember { mutableStateOf(false) }
        var rootWidth by remember { mutableIntStateOf(0) }
        var panelOpen by remember { mutableStateOf(false) }
        var barOpen by rememberSaveable { mutableStateOf(false) }
        // A-Z or GROUPS: kept here, not in the bar, so closing the bar does not reset it.
        val barGroupsMode = rememberSaveable { mutableStateOf(false) }
        var barInitial by remember { mutableStateOf("") }
        val barApps = remember(state.apps, state.unavailableUsers) { CatalogState(state.apps, state.unavailableUsers).visibleApps() }
        val hiddenApps = state.layout.hidden
        val fallbackDeps = remember(launcher, barApps, hiddenApps) {
            if (commandBar != null) null
            else CommandBarDeps(
                engine = SearchEngine().apply { index(barApps.filter { it.key !in hiddenApps }, emptyList()) },
                context = { SearchContext(System.currentTimeMillis(), webSearchAvailable = false) },
                run = { action, bounds -> if (action is OpenApp) { launcher.launch(action.app, bounds); true } else false },
                refreshShortcuts = {},
            )
        }
        val barDeps = commandBar ?: fallbackDeps!!
        // The bar's deck verbs and the deck boost need the decks as home has them now (M4a).
        val latestDecks by rememberUpdatedState(state)
        val withDecks = { c: SearchContext ->
            c.copy(
                decks = latestDecks.decks.map { DeckRef(it.id, it.name, it.icon) },
                activeDeckName = latestDecks.decks.firstOrNull { it.id == latestDecks.activeDeckId }?.name ?: "Home",
                boosted = latestDecks.boosted,
            )
        }
        val panelEnabled = state.prefs.leftPanel && !state.editing
        if (!panelEnabled && panelOpen) panelOpen = false
        // One source of truth for "a layer is open over home": every gesture and edit path asks this
        // instead of repeating (and drifting from) its own list.
        val overlayOpen = {
            menu != null || showPicker || showWidgetPicker || openFolderId != null || openSmartFolderId != null ||
                panelOpen || renaming != null || barOpen || groupMenu != null || deckSheetOpen || deckSwitcherOpen
        }

        // isSystemApp is a binder call: it is answered from a cache that fills off the main thread when editing starts.
        // Until an app is known it counts as not uninstallable (the safe answer).
        val systemApps = remember(launcher) { ConcurrentHashMap<AppKey, Boolean>() }
        var systemAppsVersion by remember(launcher) { mutableIntStateOf(0) }
        val canUninstall = remember(launcher) { { key: AppKey -> systemAppsVersion >= 0 && systemApps[key] == false } }
        val session = remember(canUninstall) { EditSession(state.layout, canUninstall) }
        val layoutAppKeys = remember(state.layout) { state.layout.allAppKeys() }
        LaunchedEffect(launcher, layoutAppKeys, state.editing, session.isDragging) {
            if (!state.editing && !session.isDragging) return@LaunchedEffect
            val missing = layoutAppKeys.filter { !systemApps.containsKey(it) }
            if (missing.isEmpty()) return@LaunchedEffect
            withContext(Dispatchers.Default) { missing.forEach { systemApps[it] = launcher.isSystemApp(it) } }
            systemAppsVersion++
        }
        LaunchedEffect(state.layout, session.isDragging) { session.sync(state.layout) }

        // Android widget providers: read off the main thread when edit mode starts or the picker opens, at the real cell size.
        val density = LocalDensity.current
        val previewPx = with(density) { 48.dp.roundToPx() }
        var providerSource by remember { mutableStateOf<WidgetProviderSource?>(null) }
        var providers by remember { mutableStateOf<List<ProviderEntry>>(emptyList()) }
        val latestProviders by rememberUpdatedState(providers)
        LaunchedEffect(widgetProviders, state.editing, showWidgetPicker) {
            val factory = widgetProviders ?: return@LaunchedEffect
            if (!state.editing && !showWidgetPicker) return@LaunchedEffect
            val grid = state.layout.grid
            val rect = session.geometry.grids.values.firstOrNull()
            val cellW = rect?.let { (it.width / grid.cols / density.density).toInt() }?.takeIf { it > 0 } ?: 80
            val cellH = rect?.let { (it.height / grid.rows / density.density).toInt() }?.takeIf { it > 0 } ?: 100
            val source = factory(cellW, cellH)
            providerSource = source
            providers = withContext(Dispatchers.IO) { runCatching { source.list() }.getOrDefault(emptyList()) }
        }
        // While dragging, one extra empty page at the end is a drop target for a new page.
        val pageCount = layoutPageCount + if (session.isDragging) 1 else 0
        val pagerState = rememberPagerState(initialPage = state.currentPage.coerceIn(0, pageCount - 1)) { pageCount }

        fun handle(commit: EditSession.Commit) {
            when (val outcome = commit.outcome) {
                is DropOutcome.Updated -> onLayoutChange(commit.transform)
                is DropOutcome.UninstallRequested -> launcher.uninstall(outcome.key)
                is DropOutcome.Rejected, DropOutcome.Cancelled -> Unit
            }
        }
        val callbacks = rememberUpdatedState(
            EditCallbacks(
                enabled = !overlayOpen(),
                allowEmptyLongPress = !overlayOpen(),
                grid = state.layout.grid,
                fineByDefault = state.prefs.fineGrid,
                resolve = { state.layout.findItem(it) },
                onItemLongPress = { menu = MenuTarget.Home(it.id) },
                onDragStart = {
                    menu = null
                    openFolderId = null
                    if (!state.editing) onEmptyLongPress()
                },
                onEmptyLongPress = onEmptyLongPress,
                onDragFinished = ::handle,
            ),
        )

        val edgePx = with(LocalDensity.current) { EDGE_DP.dp.toPx() }
        // Long-lived effects read "Remove animations" live, not as it was when they started.
        val latestReduceMotion by rememberUpdatedState(reduceMotion)
        LaunchedEffect(session.isDragging) {
            if (!session.isDragging) return@LaunchedEffect
            var held = 0L
            var lastSide = 0
            while (true) {
                delay(EDGE_TICK_MS)
                val x = session.pointer.x
                val side = if (x < edgePx) -1 else if (x > rootWidth - edgePx) 1 else 0
                held = if (side != 0 && side == lastSide) held + EDGE_TICK_MS else 0L
                lastSide = side
                if (side != 0 && held >= EDGE_HOLD_MS) {
                    held = 0L
                    val target = (pagerState.currentPage + side).coerceIn(0, pagerState.pageCount - 1)
                    if (target != pagerState.currentPage) {
                        if (latestReduceMotion) pagerState.scrollToPage(target) else pagerState.animateScrollToPage(target)
                    }
                }
            }
        }

        // The effect outlives recompositions, so it reads the latest editing flag, callback and motion policy.
        val latestEditing by rememberUpdatedState(state.editing)
        val latestDoneEditing by rememberUpdatedState(onDoneEditing)
        LaunchedEffect(homePresses) {
            homePresses.collect {
                openFolderId = null
                menu = null
                whyResult = null
                groupMenu = null
                groupPicker = null
                groupEdit = null
                openSmartFolderId = null
                showPicker = false
                showWidgetPicker = false
                panelOpen = false
                barOpen = false
                if (latestEditing) latestDoneEditing()
                if (latestReduceMotion) pagerState.scrollToPage(0) else pagerState.animateScrollToPage(0)
            }
        }
        val latestBarDeps by rememberUpdatedState(barDeps)
        fun openBar(initial: String) {
            barInitial = initial
            barOpen = true
            latestBarDeps.refreshShortcuts()
        }
        // A key typed on home opens the bar with it, unless something else is open (spec 5.8).
        LaunchedEffect(typedKeys) {
            typedKeys.collect { c -> if (!latestEditing && !overlayOpen()) openBar(c.toString()) }
        }
        LaunchedEffect(pagerState) { snapshotFlow { pagerState.settledPage }.collect(onPageChanged) }
        // The view model moved the current page (a widget was added on another page): follow it. Swipes report to the
        // view model after they settle, so they never trigger this.
        LaunchedEffect(state.currentPage, pageCount) {
            val target = state.currentPage
            if (target in 0 until pageCount && target != pagerState.settledPage) {
                if (latestReduceMotion) pagerState.scrollToPage(target) else pagerState.animateScrollToPage(target)
            }
        }
        // Back closes the topmost layer: item menu, rename dialog, picker, folder sheet, then edit mode.
        // The Command Bar owns Back itself (its BackHandler), disabled while the menu is over it.
        BackHandler(enabled = renaming != null || menu != null || showPicker || showWidgetPicker || openFolderId != null || openSmartFolderId != null || state.editing) {
            when {
                menu != null -> menu = null
                renaming != null -> renaming = null
                showPicker -> showPicker = false
                showWidgetPicker -> showWidgetPicker = false
                openFolderId != null -> openFolderId = null
                openSmartFolderId != null -> openSmartFolderId = null
                else -> onDoneEditing()
            }
        }

        val context = LocalContext.current
        val view = LocalView.current
        val sender = remember(wallpaperOffsets, context) { wallpaperOffsets ?: SystemWallpaperOffsets(context) }
        // The window token only exists once the view is attached: re-send the offset on attach.
        val attached = rememberAttached(view)
        LaunchedEffect(layoutPageCount, attached, sender) {
            if (!attached) return@LaunchedEffect
            snapshotFlow { pagerState.currentPage + pagerState.currentPageOffsetFraction }.collect { position ->
                val token = view.windowToken ?: return@collect
                sender.send(token, position, layoutPageCount)
            }
        }

        // Tiles that have appeared once do not materialize again when their page is revisited.
        val shownTiles = remember { HashSet<String>() }
        // Remembered on its inputs: an unrelated recomposition (page change, edit chrome) must not recompose every tile.
        val draggingId = session.dragItem?.id
        val latestLayoutChange by rememberUpdatedState(onLayoutChange)
        val barGroups by barDeps.groups.collectAsState()
        // Smart Folders show a group's apps minus any hidden since it was grouped (design §5.10).
        val homeGroups = remember(barGroups, hiddenApps) {
            barGroups.associate { g -> g.id to g.copy(members = g.members.filter { it.entry.key !in hiddenApps }) }
        }
        val env = remember(
            homeGroups,
            state.apps, state.unavailableUsers, state.profiles, state.prefs.swipeMarks, state.prefs.debugGridBounds, state.badges,
            state.prefs.badgeStyle, state.dimmed,
            launcher, icons, session, draggingId, shownTiles, onTileComposed, registry, state.editing, reduceMotion,
        ) {
            TileEnv(
                apps = state.apps, unavailableUsers = state.unavailableUsers, profiles = state.profiles, swipeMarks = state.prefs.swipeMarks, gridBounds = state.prefs.debugGridBounds, badges = state.badges,
                badgeStyle = state.prefs.badgeStyle,
                launcher = launcher, icons = icons,
                openFolder = { openFolderId = it.id }, showShortcuts = { menu = MenuTarget.Home(it.id) },
                geometry = session.geometry, draggingId = draggingId,
                shownTiles = shownTiles, onTileComposed = onTileComposed,
                widgets = registry, editing = state.editing, reduceMotion = reduceMotion,
                groups = homeGroups, openSmartFolder = { openSmartFolderId = it.id }, dimmed = state.dimmed,
                onResize = if (!state.editing) null else { id, sx, sy ->
                    latestLayoutChange { l ->
                        // An Android widget can't be made smaller than its provider allows.
                        val min = (l.findItem(id) as? AppWidgetItem)?.let { w ->
                            latestProviders.firstOrNull { it.provider.flattenToString() == w.provider && it.userSerial == w.userSerial }?.minResizeCells
                        }
                        val (cols, rows) = if (min == null) sx / SUB to sy / SUB else clampToProviderMin(sx / SUB, sy / SUB, min)
                        (l.setSpan(id, cols * SUB, rows * SUB) as? LayoutResult.Ok)?.layout ?: l
                    }
                },
                onStackShown = { stackId, memberId ->
                    latestLayoutChange { l ->
                        val i = (l.findItem(stackId) as? StackItem)?.members?.indexOfFirst { it.id == memberId } ?: -1
                        if (i < 0) l else (l.setStackShown(stackId, i) as? LayoutResult.Ok)?.layout ?: l
                    }
                },
            )
        }
        val thresholdPx = with(LocalDensity.current) { PAGE_SWIPE_DP.dp.toPx() }
        Box(
            Modifier.fillMaxSize().onSizeChanged { rootWidth = it.width }.editGestures(session, callbacks)
                .leftPanelSwipe(enabled = panelEnabled && !overlayOpen(), thresholdPx = thresholdPx * 2) {
                    // Only from the first page, at rest: elsewhere a right swipe pages back as usual.
                    if (pagerState.currentPage == 0 && pagerState.currentPageOffsetFraction == 0f) panelOpen = true
                }
                .pointerInput(onSwipeUp, onSwipeDown) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        if (barOpen) {
                            // A downward drag on the open bar closes it, and must not reach home's
                            // swipe-down. The menu over it owns its own gestures.
                            if (menu == null && total >= thresholdPx) barOpen = false
                        } else if (total <= -thresholdPx) {
                            // Nothing else open: the upward page swipe opens the Command Bar.
                            if (!latestEditing && !overlayOpen()) openBar("")
                            onSwipeUp()
                        } else if (total >= thresholdPx) onSwipeDown()
                    },
                ) { change, dy ->
                    total += dy
                    change.consume()
                }
            },
        ) {
            AmbientOrbs(Modifier.fillMaxSize())
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
                if (state.editing) EditBar(
                    session,
                    onAddApps = { showPicker = true },
                    onAddWidgets = { showWidgetPicker = true },
                    onDone = onDoneEditing,
                    onSettings = onOpenSettings,
                    onAddPage = {
                        onLayoutChange { it.addPage() }
                        scope.launch {
                            // The pager follows the layout on the next recomposition; scrolling before that clamps to the last page.
                            withTimeoutOrNull(2_000) { snapshotFlow { pagerState.pageCount }.first { it > layoutPageCount } }
                            pagerState.animateScrollToPage(layoutPageCount)
                        }
                    },
                    onRemovePage = if (state.layout.pages.size > 1 && state.layout.pages.getOrNull(pagerState.currentPage)?.placed?.isEmpty() == true) {
                        { onLayoutChange { l -> (l.removePage(pagerState.currentPage) as? LayoutResult.Ok)?.layout ?: l } }
                    } else null,
                )
                if (state.showsDeckChip()) {
                    state.decks.firstOrNull { it.id == state.activeDeckId }?.let { deck ->
                        DeckChip(deck, state.deckReason) { deckSheetOpen = true }
                    }
                }
                HorizontalPager(
                    pagerState,
                    Modifier.weight(1f).fillMaxWidth()
                        .pinchOut(enabled = !state.editing && !deckSheetOpen && !deckSwitcherOpen) { deckSwitcherOpen = true },
                ) { page ->
                    val shown = state.layout.pages.getOrNull(page) ?: Page().takeIf { page == layoutPageCount }
                    // Read here, so a page change recomposes only the pages, not the whole screen.
                    val visible = pagerState.settledPage == page && !panelOpen
                    shown?.let { PageGrid(it, state.layout.grid, env, pageIndex = page, pageVisible = visible) }
                }
                if (pageCount > 1) PageDots(pagerState, pageCount, tokens)
                if (state.prefs.dockSearchPill) DockSearchPill(onOpen = { openBar("") })
                Dock(state.layout.dock, env)
            }
            if (barOpen) {
                val barScope = rememberCoroutineScope()
                val barState = remember {
                    CommandBarState({ q -> withContext(Dispatchers.Default) { latestBarDeps.engine.search(q, withDecks(latestBarDeps.context())) } }, barScope)
                }
                val recent = remember(barDeps, barApps) { barDeps.engine.recent(withDecks(barDeps.context()), state.layout.grid.cols) }
                val recentQueries = remember(barDeps) { barDeps.recentQueries() }
                // What the bar searches changed under it (a contacts grant): the same text, searched again.
                LaunchedEffect(barDeps) { barDeps.refreshes.collect { barState.onQuery(barState.query) } }
                // Why this? is about one result: a new query closes it.
                LaunchedEffect(barState.query) { whyResult = null }
                CommandBar(
                    state = barState,
                    apps = barApps,
                    hidden = hiddenApps,
                    recent = recent,
                    env = env,
                    grid = state.layout.grid,
                    onRun = { result, index, bounds ->
                        val action = result.action
                        // A notice (a verb that comes later) explains itself and keeps the bar up.
                        if (action != null) {
                            // Reported before the action runs, so a pick is never lost to a closing bar.
                            if (index >= 0) barDeps.onPicked(barState.query, index, result)
                            when {
                                // Asks for the permission; the bar stays so the person sees their contacts appear.
                                action == AllowContactsSearch -> barDeps.allowContacts()
                                // Our own settings are a screen of this activity, not an intent.
                                action is OpenSettings && action.target == SettingsTarget.GHOSTDECK -> { barOpen = false; onOpenSettings() }
                                // Deck verbs act on home itself, never through the activity's ActionRunner.
                                action is SwitchDeck -> { barOpen = false; decks.onSwitch(action.deckId) }
                                action is PinDeck -> { barOpen = false; decks.onPin(action.deckId, action.until) }
                                action == Unpin -> { barOpen = false; decks.onUnpin() }
                                action == ShowDeckWhy -> { barOpen = false; deckSheetOpen = true }
                                else -> { barOpen = false; barDeps.run(action, bounds) }
                            }
                        }
                    },
                    onLongPressApp = { menu = MenuTarget.Drawer(AppItem(ItemIds.new(), it.key)) },
                    onLongPressResult = { r -> r.app?.let { menu = MenuTarget.Drawer(AppItem(ItemIds.new(), it.key), why = r) } },
                    onClose = { barOpen = false },
                    backEnabled = menu == null && whyResult == null && groupMenu == null && groupPicker == null && groupEdit == null,
                    initialText = barInitial,
                    recentQueries = recentQueries,
                    groups = barGroups,
                    textures = state.prefs.textures,
                    groupsModeState = barGroupsMode,
                    usageAccessOn = remember(barDeps) { barDeps.usageAccessOn() },
                    groupCallbacks = GroupCallbacks(
                        onAppLongPress = { e, g -> menu = MenuTarget.Drawer(AppItem(ItemIds.new(), e.key), group = g) },
                        onHeaderLongPress = { groupMenu = it },
                        onNewGroup = { groupEdit = GroupEdit(null, rename = false) },
                    ),
                )
            }
            state.loadIssue?.let { LoadIssueBanner(it, onDismissIssue, Modifier.align(Alignment.TopCenter)) }
            InstallSnackbar(
                shownInstall, onUndo = onUndoInstall, onPutOnHome = onPutInstallOnHome, onDismiss = { shownInstall = null },
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp),
            )
            (openFolderId?.let { state.layout.findItem(it) } as? FolderItem)?.let { folder ->
                // When its profile locks and every child goes hidden, the sheet must not stay up empty.
                if (env.visibleChildren(folder).isEmpty()) LaunchedEffect(folder.id) { openFolderId = null }
                else FolderSheet(
                    folder, env,
                    onMoveOut = { id -> onLayoutChange { (it.takeOutOfFolder(id) as? LayoutResult.Ok)?.layout ?: it } },
                    onDismiss = { openFolderId = null },
                )
            }
            menu?.let { target ->
                val item = when (target) {
                    is MenuTarget.Home -> state.layout.findItem(target.itemId)
                    is MenuTarget.Drawer -> target.item
                }
                if (item == null) {
                    LaunchedEffect(target) { menu = null }
                } else {
                    ItemMenuHost(
                        item = item, state = state, launcher = launcher, session = session,
                        dragging = session.isDragging, fineByDefault = state.prefs.fineGrid,
                        onLayoutChange = onLayoutChange, onOutcome = ::handle, onClose = { menu = null },
                        onStartEditing = { if (!state.editing) onEmptyLongPress() },
                        onRename = { renaming = item as? FolderItem; menu = null },
                        // A Command Bar app is not in the layout: the menu must not offer home-only actions.
                        inLayout = target is MenuTarget.Home,
                        onWhyThis = (target as? MenuTarget.Drawer)?.why?.let { r -> { whyResult = r; menu = null } },
                        group = (target as? MenuTarget.Drawer)?.group,
                        opaque = barOpen,
                        smartFolderName = (item as? SmartFolderItem)?.let { homeGroups[it.groupId]?.name ?: GROUP_REMOVED },
                        onMoveToGroup = { key, g -> groupPicker = key to g; menu = null },
                        onRemoveFromGroup = { key, g -> onGroupsChange { it.exclude(g.id, key) }; menu = null },
                        decks = decks,
                    )
                }
            }
            if (deckSwitcherOpen) DeckSwitcherSheet(state, decks, onDismiss = { deckSwitcherOpen = false })
            if (deckSheetOpen) {
                DeckSheet(state, decks, onOpenSwitcher = { deckSheetOpen = false; deckSwitcherOpen = true }, onDismiss = { deckSheetOpen = false })
            }
            state.announcement?.let { DeckAnnouncement(it, decks.onAnnounced) }
            (openSmartFolderId?.let { state.layout.findItem(it) } as? SmartFolderItem)?.let { folder ->
                SmartFolderSheet(
                    folder, env.groups[folder.groupId], env,
                    onLongPressApp = { menu = MenuTarget.Drawer(AppItem(ItemIds.new(), it.key)) },
                    onEditGroup = { g -> groupMenu = g; openSmartFolderId = null },
                    onRemove = { onLayoutChange { it.remove(folder.id) }; openSmartFolderId = null },
                    onDismiss = { openSmartFolderId = null },
                )
            }
            whyResult?.let { WhyThisSheet(it) { whyResult = null } }
            groupMenu?.let { g ->
                GroupHeaderMenu(
                    g,
                    onRename = { groupEdit = GroupEdit(g, rename = true); groupMenu = null },
                    onMove = { by ->
                        val shown = barGroups.filter { it.kind != GroupKind.USAGE }.map { it.id }
                        onGroupsChange { it.move(g.id, by, shown) }
                        groupMenu = null
                    },
                    onPutOnHome = { onPutGroupOnHome(g.id); groupMenu = null },
                    onEditRule = { groupEdit = GroupEdit(g, rename = false); groupMenu = null },
                    onDelete = { onGroupsChange { it.removeRule(g.id) }; groupMenu = null },
                    onDismiss = { groupMenu = null },
                )
            }
            groupPicker?.let { (key, from) ->
                GroupPickerSheet(
                    moveTargets(state.groups, from.id),
                    onPick = { to -> onGroupsChange { it.pin(to, key) }; groupPicker = null },
                    onDismiss = { groupPicker = null },
                )
            }
            groupEdit?.let { edit ->
                val g = edit.group
                GroupEditorSheet(
                    title = when { g == null -> "New group"; edit.rename -> "Rename group"; else -> "Edit rule" },
                    initialName = g?.name.orEmpty(),
                    initialRule = when {
                        g == null -> ""
                        edit.rename -> null
                        else -> state.groups.rules.firstOrNull { it.id == g.id }?.rule.orEmpty()
                    },
                    count = barDeps.ruleCount,
                    onSave = { name, rule ->
                        onGroupsChange { c ->
                            when {
                                g == null -> c.addRule(name, rule.orEmpty(), "r-" + ItemIds.new())
                                edit.rename -> c.rename(g.id, name)
                                // The editor's name is the group's name now: drop an older rename so it shows.
                                else -> c.updateRule(g.id, name, rule.orEmpty()).rename(g.id, null)
                            }
                        }
                        groupEdit = null
                    },
                    onDismiss = { groupEdit = null },
                )
            }
            renaming?.let { folder ->
                RenameFolderDialog(
                    name = folder.name,
                    onSave = { name ->
                        onLayoutChange { (it.renameFolder(folder.id, name) as? LayoutResult.Ok)?.layout ?: it }
                        renaming = null
                    },
                    onDismiss = { renaming = null },
                )
            }
            if (showPicker) {
                AppPickerSheet(
                    apps = remember(state.apps, state.unavailableUsers) { CatalogState(state.apps, state.unavailableUsers).visibleApps() },
                    hidden = state.layout.hidden,
                    icons = icons,
                    onPick = { entry ->
                        val item = AppItem(ItemIds.new(), entry.key)
                        onLayoutChange { it.placeFirstFree(item) }
                        showPicker = false
                    },
                    // Decided inside the transform, on the layout that is current when it runs.
                    onToggleHidden = { key -> onLayoutChange { l -> l.setHidden(key, key !in l.hidden) } },
                    onDismiss = { showPicker = false },
                )
            }
            if (showWidgetPicker) {
                val pickable = remember(providers, state.unavailableUsers) { pickableProviders(providers, state.unavailableUsers) }
                WidgetPickerSheet(
                    providers = pickable,
                    profiles = state.profiles,
                    busy = widgetBusy,
                    onPickTile = { kind -> showWidgetPicker = false; onAddTile(kind) },
                    onPickProvider = { entry -> showWidgetPicker = false; onPickProvider(entry) },
                    onDismiss = { showWidgetPicker = false },
                    loadPreview = { entry -> providerSource?.preview(entry, previewPx) },
                )
            }
            if (panelOpen) {
                LeftPanelHost(registry, onClose = { panelOpen = false })
            }
            DragLayer(session, env, state.layout.grid)
        }
    }
}

/**
 * What the left panel shows until it can be arranged (spec 6.4): the System tile, plus Void tiles for the next
 * event, the next alarm and the battery, which haunt in only when relevant. Tiles, not AppWidgets, so no
 * AppWidget is ever inflated twice.
 */
internal val LEFT_PANEL_ITEMS: List<Item> = listOf(
    TileItem("panel-system", TileKind.SYSTEM),
    TileItem("panel-event", TileKind.NEXT_EVENT, visibility = WidgetVisibility.VOID),
    TileItem("panel-alarm", TileKind.NEXT_ALARM, visibility = WidgetVisibility.VOID),
    TileItem("panel-battery", TileKind.BATTERY, visibility = WidgetVisibility.VOID),
)

/** The left panel over home: a near-opaque ground, closed by Back, Home or a swipe to the left. */
@Composable
private fun LeftPanelHost(registry: WidgetRegistry, onClose: () -> Unit) {
    val tokens = LocalTokens.current
    val thresholdPx = with(LocalDensity.current) { (PAGE_SWIPE_DP * 2).dp.toPx() }
    Box(
        Modifier.fillMaxSize().background(tokens.ground.copy(alpha = PANEL_GROUND_ALPHA)).testTag("left-panel")
            .pointerInput(Unit) {
                var total = 0f
                detectHorizontalDragGestures(onDragStart = { total = 0f }, onDragEnd = { if (total <= -thresholdPx) onClose() }) { change, dx ->
                    total += dx
                    change.consume()
                }
            },
    ) {
        LeftPanel(LEFT_PANEL_ITEMS, registry, onClose, Modifier.windowInsetsPadding(WindowInsets.systemBars))
    }
}

private const val PANEL_GROUND_ALPHA = 0.92f

/**
 * Watches (never consumes) every gesture for a mostly horizontal swipe to the right of [thresholdPx], so the pager
 * and the icons still get their input. [onSwipe] decides whether it opens the panel.
 */
private fun Modifier.leftPanelSwipe(enabled: Boolean, thresholdPx: Float, onSwipe: () -> Unit): Modifier =
    if (!enabled) this else pointerInput(thresholdPx) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var last = down.position
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                last = change.position
                if (!change.pressed) break
            }
            val d = last - down.position
            if (d.x >= thresholdPx && abs(d.x) > abs(d.y) * 2) onSwipe()
        }
    }

/** Shown when the layout file was unreadable (or could not be saved). Stays until dismissed. */
@Composable
private fun LoadIssueBanner(message: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = LocalTokens.current
    GlassSurface(
        modifier.windowInsetsPadding(WindowInsets.statusBars).padding(12.dp).fillMaxWidth().testTag("load-issue-banner"),
        shape = RoundedCornerShape(16.dp),
        alpha = Contrast.sheetAlpha(tokens.glassAlpha, blurAvailable = false),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, Modifier.weight(1f), color = tokens.text, fontFamily = GhostdeckFonts.ui, fontSize = 13.sp)
            TextButton(onDismiss, Modifier.testTag("load-issue-dismiss")) {
                Text("Dismiss", color = tokens.accent, fontFamily = GhostdeckFonts.ui)
            }
        }
    }
}

/** Looks up the item's shortcuts off the main thread and wires the menu's actions to the layout and launcher. */
@Composable
private fun ItemMenuHost(
    item: Item,
    state: HomeUiState,
    launcher: AppLauncher,
    session: EditSession,
    dragging: Boolean,
    fineByDefault: Boolean,
    onLayoutChange: ((Layout) -> Layout) -> Unit,
    onOutcome: (EditSession.Commit) -> Unit,
    onClose: () -> Unit,
    onStartEditing: () -> Unit,
    onRename: () -> Unit,
    inLayout: Boolean = true,
    onWhyThis: (() -> Unit)? = null,
    /** Set for an app long-pressed in the GROUPS view: the menu says which group and offers the group rows. */
    group: AppGroup? = null,
    onMoveToGroup: (AppKey, AppGroup) -> Unit = { _, _ -> },
    onRemoveFromGroup: (AppKey, AppGroup) -> Unit = { _, _ -> },
    opaque: Boolean = false,
    /** A Smart Folder's menu title: its group's name, or "Group removed". */
    smartFolderName: String? = null,
    decks: DeckCallbacks = DeckCallbacks(),
) {
    val layout = state.layout
    val ownerKey = when (item) {
        is AppItem -> item.app
        is ShortcutItem -> item.ownerKey(state.apps)
        // Widgets have no app shortcuts to look up.
        is FolderItem, is AppWidgetItem, is TileItem, is StackItem, is SmartFolderItem -> null
    }
    val title = when (item) {
        is AppItem -> item.customLabel ?: state.apps[item.app]?.label ?: item.app.packageName.substringAfterLast('.')
        is ShortcutItem -> item.label
        is FolderItem -> item.name
        is SmartFolderItem -> smartFolderName ?: GROUP_REMOVED
        is AppWidgetItem, is TileItem, is StackItem -> widgetTitle(item, state.apps)
    }
    val shortcuts by produceState(emptyList<AppShortcut>(), item.id) {
        value = ownerKey?.let { withContext(Dispatchers.Default) { launcher.shortcuts(it) } }.orEmpty()
    }
    val apps = remember(state.apps, state.unavailableUsers, layout.hidden) {
        CatalogState(state.apps, state.unavailableUsers).visibleApps().filter { it.key !in layout.hidden }
    }
    ItemMenu(
        item = item, title = title, shortcuts = shortcuts, apps = apps, dragging = dragging, startInSwipePicker = false,
        onLaunchShortcut = { s ->
            launcher.launchShortcut(ShortcutItem(ItemIds.new(), s.packageName, s.id, s.userSerial, s.label), null)
            onClose()
        },
        onShortcutDragStart = { s, at ->
            val dragged = ShortcutItem(ItemIds.new(), s.packageName, s.id, s.userSerial, s.label)
            onStartEditing()
            session.start(DragSource.New(dragged), dragged, at)
            session.move(at, fineByDefault, layout.grid)
        },
        onShortcutDrag = { session.move(it, fineByDefault, layout.grid) },
        onShortcutDragEnd = {
            if (session.isDragging) onOutcome(session.finish())
            onClose()
        },
        onAppInfo = { if (item is AppItem) launcher.appInfo(item.app); onClose() },
        onRemove = { onLayoutChange { it.remove(item.id) }; onClose() },
        onHide = { if (item is AppItem) onLayoutChange { it.setHidden(item.app, true) }; onClose() },
        onSwipeAction = { action -> onLayoutChange { (it.setSwipeUp(item.id, action) as? LayoutResult.Ok)?.layout ?: it } },
        onVisibility = { v ->
            onLayoutChange { (it.setWidgetVisibility(item.id, v) as? LayoutResult.Ok)?.layout ?: it }
            onClose()
        },
        onUnstack = {
            // Takes out the member the stack is showing, decided on the layout current when the edit runs.
            onLayoutChange { l ->
                val stack = l.findItem(item.id) as? StackItem
                val member = stack?.members?.getOrNull(stack.shownIndex.coerceIn(0, stack.members.size - 1))
                if (member == null) l else (l.unstack(item.id, member.id) as? LayoutResult.Ok)?.layout ?: l
            }
            onClose()
        },
        onDismiss = onClose,
        onRename = onRename,
        inLayout = inLayout,
        onWhyThis = onWhyThis,
        groupLine = group?.let { g ->
            val auto = (item as? AppItem)?.let { a -> g.members.firstOrNull { it.entry.key == a.app }?.auto } ?: true
            "In " + membership(g, auto).removePrefix("in ")
        },
        onMoveToGroup = group?.let { g -> (item as? AppItem)?.let { a -> { onMoveToGroup(a.app, g) } } },
        // Usage groups describe use, and Other is where removed apps go: neither has anything to remove from.
        onRemoveFromGroup = group?.takeIf { it.kind != GroupKind.USAGE && it.id != "other" }
            ?.let { g -> (item as? AppItem)?.let { a -> { onRemoveFromGroup(a.app, g) } } },
        opaque = opaque,
        onToggleDim = (item as? AppItem)?.let { a -> { decks.onToggleDim(a.app); onClose() } },
        dimmed = (item as? AppItem)?.app in state.dimmed,
        deckName = state.decks.firstOrNull { it.id == state.activeDeckId }?.name ?: "Home",
        onToggleBoost = (item as? AppItem)?.let { a -> { decks.onToggleBoost(a.app); onClose() } },
        boosted = (item as? AppItem)?.app in state.boosted,
    )
}

/**
 * Asks for a folder's new name on a glass panel: a text field prefilled with [name], and Save / Cancel rows,
 * each at least 48 dp. The scrim dismisses on a tap outside.
 */
@Composable
fun RenameFolderDialog(name: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val tokens = LocalTokens.current
    val alpha = rememberSheetAlpha()
    var text by remember(name) { mutableStateOf(name) }
    BackHandler { onDismiss() }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            Modifier.padding(24.dp).fillMaxWidth().testTag("rename-folder-dialog")
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            alpha = alpha,
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "Rename folder", Modifier.semantics { heading() },
                    color = tokens.text, fontFamily = GhostdeckFonts.display, fontWeight = FontWeight.SemiBold, fontSize = 20.sp,
                )
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("rename-folder-field"),
                    textStyle = TextStyle(color = tokens.text, fontFamily = GhostdeckFonts.ui, fontSize = 16.sp),
                    singleLine = true,
                    cursorBrush = SolidColor(tokens.accent),
                    decorationBox = { inner ->
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = MIN_TOUCH).background(tokens.ground.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (text.isEmpty()) Text("Folder name", color = tokens.muted, fontFamily = GhostdeckFonts.ui, fontSize = 16.sp)
                            inner()
                        }
                    },
                )
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    DialogRow("Cancel", "rename-folder-cancel", tokens.muted, onDismiss)
                    DialogRow("Save", "rename-folder-save", tokens.accent) { onSave(text) }
                }
            }
        }
    }
}

@Composable
private fun DialogRow(label: String, tag: String, color: Color, onClick: () -> Unit) {
    Text(
        label,
        Modifier.heightIn(min = MIN_TOUCH).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp).testTag(tag),
        color = color, fontFamily = GhostdeckFonts.ui, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
    )
}

/** The page indicator. Reads the pager position here, so a page change recomposes only the dots. */
@Composable
private fun PageDots(pagerState: PagerState, count: Int, tokens: GhostdeckTokens) {
    val current = pagerState.currentPage
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.Center) {
        repeat(count) { i ->
            val color = if (i == current) tokens.text else tokens.muted.copy(alpha = 0.5f)
            // A dark ring keeps the dots visible on light wallpapers.
            Box(
                Modifier.padding(2.dp).size(8.dp).background(HomeShadowColor.copy(alpha = 0.35f), CircleShape)
                    .padding(1.dp).background(color, CircleShape),
            )
        }
    }
}

/** Wallpaper offset (0..1) for a pager [position] over [pageCount] pages. */
internal fun wallpaperOffset(position: Float, pageCount: Int): Float =
    if (pageCount <= 1) 0f else (position / (pageCount - 1)).coerceIn(0f, 1f)

/** Receives the wallpaper parallax position; tests substitute a fake. */
fun interface WallpaperOffsets {
    fun send(token: IBinder, position: Float, pageCount: Int)
}

private class SystemWallpaperOffsets(private val context: Context) : WallpaperOffsets {
    override fun send(token: IBinder, position: Float, pageCount: Int) {
        runCatching {
            val wallpaper = WallpaperManager.getInstance(context)
            if (pageCount > 1) wallpaper.setWallpaperOffsetSteps(1f / (pageCount - 1), 0f)
            wallpaper.setWallpaperOffsets(token, wallpaperOffset(position, pageCount), 0f)
        }
    }
}

/** Whether [view] is attached to a window (and so has a window token). */
@Composable
private fun rememberAttached(view: View): Boolean {
    var attached by remember(view) { mutableStateOf(view.isAttachedToWindow) }
    DisposableEffect(view) {
        val listener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { attached = true }
            override fun onViewDetachedFromWindow(v: View) { attached = false }
        }
        view.addOnAttachStateChangeListener(listener)
        attached = view.isAttachedToWindow
        onDispose { view.removeOnAttachStateChangeListener(listener) }
    }
    return attached
}
