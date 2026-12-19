package net.cybercoretech.ghostdeck.commandbar

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import net.cybercoretech.ghostdeck.data.SignalsStore
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.SearchSignals
import net.cybercoretech.ghostdeck.model.clearQueries
import net.cybercoretech.ghostdeck.model.dropUsage
import net.cybercoretech.ghostdeck.model.mergeUsage
import net.cybercoretech.ghostdeck.model.recordCorrection
import net.cybercoretech.ghostdeck.model.recordLaunch
import net.cybercoretech.ghostdeck.model.recordQuery
import net.cybercoretech.ghostdeck.model.removeCorrection
import net.cybercoretech.ghostdeck.search.ResultKind
import net.cybercoretech.ghostdeck.search.SearchResult
import net.cybercoretech.ghostdeck.search.normalize

/** Row kinds whose picks may become corrections: their ids never hold contact data. */
private val CORRECTABLE = setOf(ResultKind.APP, ResultKind.SHORTCUT, ResultKind.SETTING)
/** Rows about people (and the row asking to search them): their queries are never kept. */
private val PERSON_KINDS = setOf(ResultKind.CONTACT, ResultKind.CALL, ResultKind.SMS, ResultKind.PERMISSION)

/**
 * The live learned signals (design §5.7): loaded once on [io], changed in memory and saved on [io] (one thread, so
 * writes stay ordered). With [learning] off nothing is recorded; stored signals are kept. Queries are kept only while
 * [keepHistory] is on.
 */
class SignalsRecorder(
    private val store: SignalsStore,
    private val io: CoroutineDispatcher,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val learning: () -> Boolean = { true },
    private val keepHistory: () -> Boolean = { false },
) {
    private val state = MutableStateFlow(SearchSignals())
    val signals: StateFlow<SearchSignals> = state.asStateFlow()
    @Volatile private var loaded = false
    private val pending = mutableListOf<(SearchSignals) -> SearchSignals>()
    private val lock = Any()

    init {
        scope.launch(io) {
            val stored = store.load()
            synchronized(lock) {
                state.value = pending.fold(stored) { s, f -> f(s) }
                pending.clear()
                loaded = true
            }
            store.save(state.value)
        }
    }

    /** Applies [change] now, or replays it onto the file once loaded, so nothing is lost or overwritten; then saves. */
    private fun mutate(change: (SearchSignals) -> SearchSignals) {
        synchronized(lock) {
            if (!loaded) { pending += change; return }
            state.value = change(state.value)
        }
        scope.launch(io) { store.save(state.value) }
    }

    fun record(key: AppKey) {
        if (!learning()) return
        val now = clock()
        mutate { it.recordLaunch(key, now) }
    }

    /** A row run from the bar: a correction when it wasn't the top row (apps, shortcuts, settings only), and the query when kept. */
    fun recordPick(query: String, index: Int, result: SearchResult) {
        if (!learning()) return
        val now = clock()
        val correct = index > 0 && result.kind in CORRECTABLE
        // "Searches for people are never kept" (Settings): a query that ran a person's row stays off disk.
        val keep = keepHistory() && result.kind !in PERSON_KINDS
        if (!correct && !keep) return
        val q = normalize(query)
        mutate { s ->
            val c = if (correct && q.isNotEmpty()) s.recordCorrection(q, result.id, now) else s
            if (keep) c.recordQuery(query) else c
        }
    }

    fun mergeUsage(days: Map<String, List<Long>>) {
        val now = clock()
        mutate { it.mergeUsage(days, now) }
    }

    fun dropUsage() = mutate { if (it.usage.isEmpty()) it else it.dropUsage() }

    fun removeCorrection(query: String, target: String) = mutate { it.removeCorrection(query, target) }

    fun clearQueries() = mutate { it.clearQueries() }

    /** Forget everything (design §5.7): an empty state, and the file deleted after any queued save. */
    fun forgetEverything() {
        mutate { SearchSignals() }
        scope.launch(io) { store.clear() }
    }
}
