package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.AppKey
import org.junit.Assert.assertTrue
import org.junit.Test

class LatencyTest {
    @Test fun keystrokeStaysUnderBudget() {
        val words = listOf("photo", "map", "music", "chat", "bank", "note", "mail", "cloud", "game", "shop", "news", "fit")
        val apps = (0 until 600).map { i ->
            val label = "${words[i % words.size].replaceFirstChar(Char::uppercase)} ${words[(i / 12) % words.size]} $i"
            AppEntry(AppKey("com.vendor$i.app${words[i % words.size]}", "Main", 0), label, ProfileKind.PERSONAL)
        }
        val shortcuts = (0 until 3000).map { i -> SearchShortcut(apps[i % 600].key.packageName, "s$i", "Open ${words[i % words.size]} $i", 0) }
        val engine = SearchEngine(emptyList()).apply { index(apps, shortcuts) }
        val ctx = SearchContext(nowMillis = 0)
        val queries = listOf("p", "ph", "pho", "m", "ma", "mus", "c", "ch", "b", "ba", "n", "no", "x", "zz", "spotfiy", "gm", "14*23")
        repeat(50) { engine.search(queries[it % queries.size], ctx) }
        val times = (0 until 200).map { i ->
            val start = System.nanoTime()
            engine.search(queries[i % queries.size], ctx)
            (System.nanoTime() - start) / 1_000_000.0
        }.sorted()
        val p50 = times[times.size / 2]
        val p95 = times[(times.size * 95) / 100]
        println("LatencyTest: p50=%.2f ms p95=%.2f ms (600 apps, 3000 shortcuts)".format(p50, p95))
        assertTrue("p95 $p95 ms", p95 < 16.0)
    }
}
