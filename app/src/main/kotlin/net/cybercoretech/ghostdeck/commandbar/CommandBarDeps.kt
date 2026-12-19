package net.cybercoretech.ghostdeck.commandbar

import android.graphics.Rect
import net.cybercoretech.ghostdeck.model.Action
import net.cybercoretech.ghostdeck.search.SearchContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import net.cybercoretech.ghostdeck.search.AppGroup
import net.cybercoretech.ghostdeck.search.GroupRule
import net.cybercoretech.ghostdeck.search.SearchEngine
import net.cybercoretech.ghostdeck.search.SearchResult

/**
 * What home needs to run the Command Bar: the [engine] (indexed elsewhere, off the main thread), the per-search
 * [context] (clock, signals, web search, contacts), the [run]ner for actions, and [refreshShortcuts], called each
 * time the bar opens to refresh what the bar searches (shortcuts, contacts, Usage Access). [onPicked] hears every
 * row run with its index (corrections, kept searches); [recentQueries] are the kept searches to offer, newest first;
 * [allowContacts] asks for the contacts permission.
 */
class CommandBarDeps(
    val engine: SearchEngine,
    val context: () -> SearchContext,
    val run: (Action, Rect?) -> Boolean,
    val refreshShortcuts: () -> Unit,
    val onPicked: (query: String, index: Int, result: SearchResult) -> Unit = { _, _, _ -> },
    val recentQueries: () -> List<String> = { emptyList() },
    val allowContacts: () -> Unit = {},
    /** Each emission re-runs the open bar's query: what it searches changed under it (a contacts grant). */
    val refreshes: Flow<Unit> = emptyFlow(),
    /** Smart Groups for the GROUPS view, re-grouped off the main thread on package or signal changes. */
    val groups: StateFlow<List<AppGroup>> = MutableStateFlow(emptyList()),
    /** Usage Access is on and allowed: BY USE then covers every app's use, not just launches through Ghostdeck. */
    val usageAccessOn: () -> Boolean = { false },
    /** How many visible apps a rule matches now, for the group editor's live preview. */
    val ruleCount: (GroupRule) -> Int = { 0 },
)
