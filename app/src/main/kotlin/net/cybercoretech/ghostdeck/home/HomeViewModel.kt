package net.cybercoretech.ghostdeck.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.cybercoretech.ghostdeck.badges.BadgeCounts
import net.cybercoretech.ghostdeck.catalog.AppCatalog
import net.cybercoretech.ghostdeck.catalog.CatalogEvent
import net.cybercoretech.ghostdeck.catalog.CatalogState
import net.cybercoretech.ghostdeck.catalog.reconcile
import net.cybercoretech.ghostdeck.catalog.resolveStale
import net.cybercoretech.ghostdeck.data.ConfigStore
import net.cybercoretech.ghostdeck.data.LoadResult
import net.cybercoretech.ghostdeck.model.Deck
import net.cybercoretech.ghostdeck.model.GhostdeckConfig
import net.cybercoretech.ghostdeck.model.GridSize
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.Prefs
import net.cybercoretech.ghostdeck.model.resize
import net.cybercoretech.ghostdeck.model.resizeDock
import net.cybercoretech.ghostdeck.model.activeDeck
import net.cybercoretech.ghostdeck.model.defaultLayout
import net.cybercoretech.ghostdeck.model.updateActiveLayout
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.LayoutResult
import net.cybercoretech.ghostdeck.model.SUB
import net.cybercoretech.ghostdeck.model.allAppWidgetIds
import net.cybercoretech.ghostdeck.model.findItem
import net.cybercoretech.ghostdeck.model.firstFreeCell
import net.cybercoretech.ghostdeck.model.isOn
import net.cybercoretech.ghostdeck.model.migrateBadgeStyle
import net.cybercoretech.ghostdeck.model.migrateIconStyle
import net.cybercoretech.ghostdeck.model.place
import net.cybercoretech.ghostdeck.model.SmartGroups
import net.cybercoretech.ghostdeck.model.SmartFolderItem
import net.cybercoretech.ghostdeck.model.ItemIds
import net.cybercoretech.ghostdeck.platform.DefaultAppsResolver
import net.cybercoretech.ghostdeck.widgets.host.WidgetHostOps
import net.cybercoretech.ghostdeck.widgets.host.deleteOrphans
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Config and catalog state are touched only on [io], which must be single-threaded. */
class HomeViewModel(
    private val store: ConfigStore,
    catalog: AppCatalog,
    private val defaults: DefaultAppsResolver,
    private val io: CoroutineDispatcher,
    private val badgeCounts: StateFlow<Map<String, Int>> = BadgeCounts.counts,
    /** The AppWidget host: ids of removed widgets are deleted, and orphans once the config has loaded. */
    private val widgetHost: WidgetHostOps? = null,
    /** The bind flow's in-flight id (as a set), which is never an orphan. */
    private val inFlightWidgets: () -> Set<Int> = { emptySet() },
    /** Debug builds: told the dry-run orphan list once, before anything is deleted. */
    private val logOrphans: ((List<Int>) -> Unit)? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState(Layout(), emptyMap(), emptySet()))
    val state: StateFlow<HomeUiState> = _state

    private var config: GhostdeckConfig? = null
    private var catalogState = CatalogState()

    /** True while the original config file is unreadable: nothing may be written over it. */
    private var savesBlocked = false

    init {
        // Counts reach the UI only while the badges pref is on; publish() re-applies the gate when prefs change.
        viewModelScope.launch(io) {
            badgeCounts.collect { counts -> _state.update { it.copy(badges = gated(it.prefs.badgeStyle.isOn, counts)) } }
        }
        viewModelScope.launch(io) {
            if (load()) deleteOrphanWidgets()
            catalog.events.collect(::onCatalogEvent)
        }
    }

    /** True when [config] is the user's real layout (read, or freshly created), so orphan ids can be judged against it. */
    private fun load(): Boolean {
        when (val result = store.load()) {
            is LoadResult.Loaded -> {
                val migrated = result.config.copy(prefs = result.config.prefs.migrateIconStyle().migrateBadgeStyle())
                publish(migrated, null, save = migrated != result.config)
            }
            LoadResult.Missing -> publish(freshConfig(), null, save = true)
            // The unreadable file may still hold widgets: their ids are not orphans just because we couldn't read them.
            is LoadResult.Corrupt -> {
                publish(freshConfig(), corruptMessage(result), save = true)
                return false
            }
            // The file is untouched and must stay that way: run on defaults in memory, write nothing this session
            // (see [savesBlocked]), and let the next start try again. Onboarding is not repeated for a user who has a config.
            is LoadResult.Unreadable -> {
                savesBlocked = true
                val fresh = freshConfig()
                publish(
                    fresh.copy(prefs = fresh.prefs.copy(onboardingDone = true)),
                    "Your layout file couldn't be read right now (${result.reason}), so Ghostdeck started with defaults. " +
                        "Your saved layout was left untouched, and changes made now are not saved. Restart Ghostdeck to try again.",
                )
                return false
            }
        }
        return true
    }

    /** Host ids no deck references and no bind is holding (spec 9.0 hosting; plan Review Focus 1). */
    private fun deleteOrphanWidgets() {
        val host = widgetHost ?: return
        val live = config?.allAppWidgetIds() ?: return
        runCatching {
            val inFlight = inFlightWidgets()
            val orphans = deleteOrphans(host, live, inFlight, dryRun = true)
            if (orphans.isEmpty()) return
            logOrphans?.invoke(orphans)
            deleteOrphans(host, live, inFlight)
        }
    }

    /** Deletes the host ids of widgets the saved config no longer holds. Only after a successful save, so a failed one loses nothing. */
    private fun releaseRemovedWidgets(before: GhostdeckConfig?, after: GhostdeckConfig) {
        val host = widgetHost ?: return
        before ?: return
        (before.allAppWidgetIds() - after.allAppWidgetIds()).forEach { id -> runCatching { host.delete(id) } }
    }

    private fun corruptMessage(result: LoadResult.Corrupt): String {
        val kept = result.movedTo?.let { "The old file was kept as ${it.name}." }
            ?: "The old file couldn't be moved aside (${result.reason})."
        return "Your layout file couldn't be read, so Ghostdeck started fresh. $kept"
    }

    private fun freshConfig(): GhostdeckConfig = GhostdeckConfig(
        decks = listOf(Deck("home", "Home", "home", layout = defaultLayout(defaults.resolve()))),
        activeDeckId = "home",
        prefs = Prefs(iconStyleMigrated = true),
    )

    private fun publish(next: GhostdeckConfig, issue: String?, save: Boolean = false) {
        val previous = config
        config = next
        BadgeCounts.wanted = next.prefs.badgeStyle.isOn
        var problem = issue
        if (save && !savesBlocked) {
            runCatching { store.save(next) }
                .onSuccess { releaseRemovedWidgets(previous, next) }
                .onFailure { problem = listOfNotNull(problem, "Your layout couldn't be saved: ${it.message}").joinToString(" ") }
        }
        _state.update {
            it.copy(
                layout = next.activeDeck().layout, prefs = next.prefs, groups = next.groups, loaded = true, badges = gated(next.prefs.badgeStyle.isOn, badgeCounts.value), loadIssue = problem ?: it.loadIssue,
                apps = catalogState.entries, unavailableUsers = catalogState.unavailableUsers, profiles = catalogState.profiles,
            )
        }
    }

    private fun gated(on: Boolean, counts: Map<String, Int>) = if (on) counts else emptyMap()

    private fun onCatalogEvent(event: CatalogEvent) {
        catalogState = catalogState.reduce(event)
        val current = config
        if (current == null) return
        val before = current.activeDeck().layout
        val after = before.reconcile(event, catalogState).resolveStale(catalogState)
        if (after != before) publish(current.updateActiveLayout { after }, null, save = true)
        else _state.update { it.copy(apps = catalogState.entries, unavailableUsers = catalogState.unavailableUsers, profiles = catalogState.profiles) }
    }

    /** Applies [f] to the active deck's layout and persists it. */
    fun updateLayout(f: (Layout) -> Layout) {
        viewModelScope.launch(io) {
            val current = config ?: return@launch
            publish(current.updateActiveLayout(f), null, save = true)
        }
    }

    fun updatePrefs(f: (Prefs) -> Prefs) {
        viewModelScope.launch(io) {
            val current = config ?: return@launch
            publish(current.copy(prefs = f(current.prefs)), null, save = true)
        }
    }

    /** A Smart Folder for [groupId] at the first free cell; a full home gets a new page, as Add to home does. */
    fun putGroupOnHome(groupId: String) = updateLayout { l ->
        val (page, cell) = l.firstFreeCell()
        (l.place(SmartFolderItem(ItemIds.new(), groupId), page, cell) as? LayoutResult.Ok)?.layout ?: l
    }

    /** Smart Groups choices (design §5.10): applied to the current config and saved, like [updatePrefs]. */
    fun updateGroups(f: (SmartGroups) -> SmartGroups) {
        viewModelScope.launch(io) {
            val current = config ?: return@launch
            publish(current.copy(groups = f(current.groups)), null, save = true)
        }
    }

    /** Overflowing items move to the first free cells (see [resize]). */
    fun resizeGrid(g: GridSize) = updateLayout { it.resize(g) }

    /** [f] runs on the stored grid, so steps queued before the last save came back still compose. */
    fun resizeGrid(f: (GridSize) -> GridSize) = updateLayout { it.resize(f(it.grid)) }

    fun resizeDock(slots: Int) = updateLayout { it.resizeDock(slots) }

    fun resizeDock(f: (Int) -> Int) = updateLayout { it.resizeDock(f(it.dock.items.size)) }

    /**
     * Places a new widget in the first free cells of [spanX]×[spanY] sub-units and saves. [onCommitted] runs on the
     * main thread once the layout holding it is saved (true) or could not be (false): only then may the bind flow
     * be told `placed(id)` and a new bind start.
     */
    fun addWidget(item: Item, spanX: Int, spanY: Int, onPlaced: (page: Int) -> Unit = {}, onCommitted: (Boolean) -> Unit = {}) {
        viewModelScope.launch(io) {
            val current = config
            val ok = if (current == null || savesBlocked) false else {
                val next = current.updateActiveLayout { l ->
                    val (page, cell) = l.firstFreeCell(spanX.coerceAtMost(l.grid.cols * SUB), spanY.coerceAtMost(l.grid.rows * SUB))
                    (l.place(item, page, cell) as? LayoutResult.Ok)?.layout ?: l
                }
                runCatching { store.save(next) }.isSuccess.also { saved ->
                    if (saved) publish(next, null)
                }
            }
            // Decided here on io (the only thread that touches config), then handed to the main thread.
            val committed = ok && config?.activeDeck()?.layout?.findItem(item.id) != null
            val page = if (committed) config?.activeDeck()?.layout?.pageOf(item.id) ?: -1 else -1
            withContext(Dispatchers.Main) {
                onCommitted(committed)
                if (page >= 0) onPlaced(page)
            }
        }
    }

    fun setEditing(on: Boolean) = _state.update { it.copy(editing = on) }

    fun dismissLoadIssue() = _state.update { it.copy(loadIssue = null) }

    fun goToPage(i: Int) = _state.update { it.copy(currentPage = i) }
}

/** Every AppWidget id the config references, on every deck, stack members included. */
private fun GhostdeckConfig.allAppWidgetIds(): Set<Int> = decks.flatMapTo(HashSet()) { it.layout.allAppWidgetIds() }

/** The index of the page that holds the top-level item [id], or null. */
private fun Layout.pageOf(id: String): Int? = pages.indexOfFirst { p -> p.placed.any { it.item.id == id } }.takeIf { it >= 0 }
