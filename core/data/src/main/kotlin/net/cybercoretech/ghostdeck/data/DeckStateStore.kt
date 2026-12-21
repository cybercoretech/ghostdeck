package net.cybercoretech.ghostdeck.data

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import net.cybercoretech.ghostdeck.model.DeckState
import net.cybercoretech.ghostdeck.model.GhostdeckJson

/**
 * Persists the deck pin and switch history as `dir/deck-state.json`, apart from the config so it is never
 * exported (design M4 §2). A bad file never blocks startup: it is moved aside and the state starts empty.
 * Writes are atomic. Not thread-safe: the caller serialises access.
 */
class DeckStateStore(private val dir: File, private val clock: () -> Long = System::currentTimeMillis) {
    val file: File = File(dir, "deck-state.json")
    private val tmp: File = File(dir, "deck-state.json.tmp")

    fun load(): DeckState {
        if (!file.exists()) return DeckState()
        val state = try {
            GhostdeckJson.decodeFromString(DeckState.serializer(), file.readText())
        } catch (_: Exception) {
            null
        }
        if (state != null) return state
        val stamp = clock()
        var aside = File(dir, "deck-state.corrupt-$stamp.json")
        var n = 0
        while (aside.exists()) aside = File(dir, "deck-state.corrupt-$stamp-${++n}.json")
        if (!file.renameTo(aside)) file.delete()
        return DeckState()
    }

    fun save(state: DeckState) {
        dir.mkdirs()
        FileOutputStream(tmp).use { out ->
            out.write(GhostdeckJson.encodeToString(DeckState.serializer(), state).toByteArray())
            out.flush()
            out.fd.sync()
        }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    fun clear() {
        file.delete()
    }
}
