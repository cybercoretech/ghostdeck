package net.cybercoretech.ghostdeck.data

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import net.cybercoretech.ghostdeck.model.GhostdeckJson
import net.cybercoretech.ghostdeck.model.SearchSignals

/**
 * Persists the Command Bar's learned [SearchSignals] as `dir/search-signals.json`, apart from the config so
 * it is never exported (design §5.7). A bad file never blocks startup: it is moved aside and history starts
 * empty. Writes are atomic. Not thread-safe: the caller serialises access.
 */
class SignalsStore(private val dir: File, private val clock: () -> Long = System::currentTimeMillis) {
    val file: File = File(dir, "search-signals.json")
    private val tmp: File = File(dir, "search-signals.json.tmp")

    fun load(): SearchSignals {
        if (!file.exists()) return SearchSignals()
        val signals = try {
            GhostdeckJson.decodeFromString(SearchSignals.serializer(), file.readText()).takeIf { it.schema == 1 }
        } catch (_: Exception) {
            null
        }
        if (signals != null) return signals
        val stamp = clock()
        var aside = File(dir, "search-signals.corrupt-$stamp.json")
        var n = 0
        while (aside.exists()) aside = File(dir, "search-signals.corrupt-$stamp-${++n}.json")
        if (!file.renameTo(aside)) file.delete()
        return SearchSignals()
    }

    fun save(signals: SearchSignals) {
        dir.mkdirs()
        FileOutputStream(tmp).use { out ->
            out.write(GhostdeckJson.encodeToString(SearchSignals.serializer(), signals).toByteArray())
            out.flush()
            out.fd.sync()
        }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    fun clear() {
        file.delete()
    }
}
