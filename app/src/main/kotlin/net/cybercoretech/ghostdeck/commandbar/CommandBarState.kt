package net.cybercoretech.ghostdeck.commandbar

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.cybercoretech.ghostdeck.search.ParsedQuery
import net.cybercoretech.ghostdeck.search.QueryParser
import net.cybercoretech.ghostdeck.search.SearchResult

/**
 * The bar's text, results and selection. [search] runs per keystroke (production: the engine on
 * Dispatchers.Default); a newer keystroke cancels the older search, so results only ever match the latest text.
 */
class CommandBarState(private val search: suspend (String) -> List<SearchResult>, private val scope: CoroutineScope) {
    var query by mutableStateOf("")
        private set
    var results by mutableStateOf<List<SearchResult>>(emptyList())
        private set
    var selected by mutableIntStateOf(0)
        private set
    private var job: Job? = null

    /** The rest of the verb being typed ("tim" -> "er "), drawn as ghost text. */
    val hint: String? get() = QueryParser.hint(query)

    /** Blank text or the `apps` verb show Recent + the apps view instead of results. */
    val showsAppsView: Boolean get() = query.isBlank() || QueryParser.parse(query) == ParsedQuery.AppsView

    fun onQuery(text: String) {
        query = text
        selected = 0
        job?.cancel()
        if (text.isBlank()) {
            results = emptyList()
            return
        }
        job = scope.launch {
            val found = search(text)
            if (query == text) results = found
        }
    }

    fun move(delta: Int) {
        selected = (selected + delta).coerceIn(0, (results.size - 1).coerceAtLeast(0))
    }

    fun acceptHint() {
        hint?.let { onQuery(query + it) }
    }
}
