package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.Lexicon
import net.cybercoretech.ghostdeck.model.LexiconEntry
import net.cybercoretech.ghostdeck.model.SearchSignals
import net.cybercoretech.ghostdeck.model.mergeUsage
import net.cybercoretech.ghostdeck.model.recordCorrection
import net.cybercoretech.ghostdeck.model.recordLaunch
import org.junit.Assert.assertTrue
import org.junit.Test

class LatencyTest {
    private val queries0 = listOf("p", "ph", "pho", "m", "ma", "mus", "c", "ch", "b", "ba", "n", "no", "x", "zz", "spotfiy", "gm", "14*23")

    @Test fun keystrokeStaysUnderBudget() {
        val words = listOf("photo", "map", "music", "chat", "bank", "note", "mail", "cloud", "game", "shop", "news", "fit")
        val apps = (0 until 600).map { i ->
            val label = "${words[i % words.size].replaceFirstChar(Char::uppercase)} ${words[(i / 12) % words.size]} $i"
            AppEntry(AppKey("com.vendor$i.app${words[i % words.size]}", "Main", 0), label, ProfileKind.PERSONAL)
        }
        val shortcuts = (0 until 3000).map { i -> SearchShortcut(apps[i % 600].key.packageName, "s$i", "Open ${words[i % words.size]} $i", 0) }
        val caps = (0 until 21).map { "cap$it" }
        val lexicon = Lexicon(entries = caps.mapIndexed { i, c -> LexiconEntry(c, (0 until 15).map { j -> "${words[(i + j) % words.size]}word$i$j" }) })
        val capabilities = apps.mapIndexed { i, a -> a.key to setOf(caps[i % caps.size]) }.toMap()
        val contacts = (0 until 1000).map { i ->
            SearchContact(i.toLong(), "${words[i % words.size].replaceFirstChar(Char::uppercase)} Person$i",
                listOf(ContactNumber("555 01$i", "Mobile"), ContactNumber("555 02$i", "Work")))
        }
        val now = 400L * 24 * 60 * 60 * 1000
        var signals = SearchSignals()
        (0 until 300).forEach { i -> repeat(8) { j -> signals = signals.recordLaunch(apps[i].key, now - j * 3_600_000L * 7) } }
        (0 until 300).forEach { i -> signals = signals.recordCorrection(queries0[i % queries0.size], "app:${apps[i].key.packageName}/Main/0", now) }
        signals = signals.mergeUsage(apps.take(300).associate { it.key.packageName to listOf(now - 86_400_000L, now) }, now)
        val engine = SearchEngine(listOf(FrecencyScorer(), TimeOfDayScorer(), CorrectionScorer(), UsageAccessScorer())).apply {
            index(apps, shortcuts, lexicon, capabilities, handoffTargets = apps.take(20).map { HandoffTarget(it, processText = false) })
            indexContacts(contacts)
        }
        val ctx = SearchContext(nowMillis = now, signals = signals, contactsAccess = true)
        val queries = queries0 + listOf("call ma", "text no hi", "selfie", "photowor", "@app1 summarise this", "@")
        repeat(50) { engine.search(queries[it % queries.size], ctx) }
        val times = (0 until 200).map { i ->
            val start = System.nanoTime()
            engine.search(queries[i % queries.size], ctx)
            (System.nanoTime() - start) / 1_000_000.0
        }.sorted()
        val p50 = times[times.size / 2]
        val p95 = times[(times.size * 95) / 100]
        println("LatencyTest: p50=%.2f ms p95=%.2f ms (600 apps, 3000 shortcuts, 1000 contacts, lexicon, 4 scorers, 20 handoff targets)".format(p50, p95))
        assertTrue("p95 $p95 ms", p95 < 16.0)
    }
}
