package net.cybercoretech.ghostdeck.search

import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import net.cybercoretech.ghostdeck.model.Correction
import net.cybercoretech.ghostdeck.model.SearchSignals
import net.cybercoretech.ghostdeck.model.correctionWeight
import net.cybercoretech.ghostdeck.model.frecency

/** The Why this? sheet (design §5.8): one line per reason, then the score. Numbers ignore the phone's locale. */
fun whyLines(result: SearchResult): List<String> =
    result.reasons.map { r ->
        when (r.label) {
            "match", "lexicon" -> "Match: ${r.detail} · ${"%.2f".format(Locale.ROOT, r.factor)}"
            "command" -> "Command: ${r.detail}"
            "handoff" -> "Handoff: ${r.detail}"
            else -> "${r.detail.replaceFirstChar { it.uppercase() }} · ×${"%.2f".format(Locale.ROOT, r.factor)}"
        }
    } + "Score ${"%.2f".format(Locale.ROOT, result.score)}"

/** Parts of the day for What Ghostdeck knows: morning 5–11, afternoon 12–17, evening 18–22, night 23 and 0–4. */
enum class DayPart {
    MORNING, AFTERNOON, EVENING, NIGHT;

    companion object {
        fun of(hour: Int): DayPart = when (hour) {
            in 5..11 -> MORNING
            in 12..17 -> AFTERNOON
            in 18..22 -> EVENING
            else -> NIGHT
        }
    }
}

/** An app in What Ghostdeck knows: its signal key, label and a count or frecency. */
data class KnownApp(val key: String, val label: String, val value: Double)

/** The search slice of What Ghostdeck knows (design §5.9, parent §11a.3). */
data class SearchKnowledge(
    val byDayPart: Map<DayPart, List<KnownApp>>,
    val frecent: List<KnownApp>,
    val corrections: List<Correction>,
    val queries: List<String>,
    val usagePackages: Int,
    /** A readable name for each correction's target ("Signal", "Ghostdeck settings"), never its id. */
    val targetLabels: Map<String, String> = emptyMap(),
)

private const val TOP_PER_PART = 3
private const val TOP_FRECENT = 10

/** Builds What Ghostdeck knows from [signals]; [labels] maps signal keys to app labels, and apps without one (gone) are left out. */
fun searchKnowledge(signals: SearchSignals, labels: Map<String, String>, now: Long, zone: ZoneId): SearchKnowledge {
    val known = signals.apps.filterKeys { it in labels }
    val byPart = DayPart.entries.associateWith { part ->
        known.mapNotNull { (key, s) ->
            val n = s.launches.count { DayPart.of(Instant.ofEpochMilli(it).atZone(zone).hour) == part }
            if (n == 0) null else KnownApp(key, labels.getValue(key), n.toDouble())
        }.sortedWith(compareByDescending<KnownApp> { it.value }.thenBy { it.label.lowercase() }).take(TOP_PER_PART)
    }
    val frecent = known.map { (key, s) -> KnownApp(key, labels.getValue(key), frecency(s.launches, now)) }
        .filter { it.value > 0.0 }
        .sortedWith(compareByDescending<KnownApp> { it.value }.thenBy { it.label.lowercase() }).take(TOP_FRECENT)
    return SearchKnowledge(
        byDayPart = byPart,
        frecent = frecent,
        corrections = signals.corrections.sortedByDescending { correctionWeight(it, now) },
        queries = signals.queries.reversed(),
        usagePackages = signals.usage.size,
        targetLabels = signals.corrections.map { it.target }.distinct().associateWith { targetLabel(it, labels) },
    )
}

/** Result ids are `app:<signalKey>`, `setting:<TARGET>` and `shortcut:<package>/<id>/<user>` (SearchEngine). */
private fun targetLabel(target: String, labels: Map<String, String>): String {
    val rest = target.substringAfter(':')
    val pkg = rest.substringBefore('/')
    val appLabel = labels.entries.firstOrNull { it.key.substringBefore('/') == pkg }?.value
    return when (target.substringBefore(':')) {
        "app" -> labels[rest] ?: pkg
        "setting" -> rest.lowercase().replaceFirstChar { it.titlecase(Locale.ROOT) } + " settings"
        "shortcut" -> appLabel?.let { "$it shortcut" } ?: pkg
        else -> rest
    }
}
