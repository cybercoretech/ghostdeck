package net.cybercoretech.ghostdeck.commandbar

import android.graphics.Rect
import net.cybercoretech.ghostdeck.model.Action
import net.cybercoretech.ghostdeck.search.SearchContext
import net.cybercoretech.ghostdeck.search.SearchEngine

/**
 * What home needs to run the Command Bar: the [engine] (indexed elsewhere, off the main thread), the per-search
 * [context] (clock, launch log, web search), the [run]ner for actions, and [refreshShortcuts], called each time
 * the bar opens.
 */
class CommandBarDeps(
    val engine: SearchEngine,
    val context: () -> SearchContext,
    val run: (Action, Rect?) -> Boolean,
    val refreshShortcuts: () -> Unit,
)
