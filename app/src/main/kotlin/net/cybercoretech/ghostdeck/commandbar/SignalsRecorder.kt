package net.cybercoretech.ghostdeck.commandbar

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.cybercoretech.ghostdeck.data.SignalsStore
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.SearchSignals
import net.cybercoretech.ghostdeck.model.recordLaunch

/** The live launch log: loaded once on [io], updated on each launch and saved on [io] (one thread, so writes stay ordered). */
class SignalsRecorder(
    private val store: SignalsStore,
    private val io: CoroutineDispatcher,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val state = MutableStateFlow(SearchSignals())
    val signals: StateFlow<SearchSignals> = state.asStateFlow()
    @Volatile private var loaded = false
    private val pending = mutableListOf<Pair<AppKey, Long>>()

    init {
        scope.launch(io) {
            val stored = store.load()
            synchronized(pending) {
                var merged = stored
                pending.forEach { (k, t) -> merged = merged.recordLaunch(k, t) }
                pending.clear()
                state.value = merged
                loaded = true
            }
            store.save(state.value)
        }
    }

    fun record(key: AppKey) {
        val now = clock()
        synchronized(pending) {
            // Launches before the file is read are replayed onto it, so none are lost or overwritten.
            if (!loaded) { pending += key to now; return }
            state.update { it.recordLaunch(key, now) }
        }
        scope.launch(io) { store.save(state.value) }
    }
}
