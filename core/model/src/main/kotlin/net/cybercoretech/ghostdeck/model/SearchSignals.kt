package net.cybercoretech.ghostdeck.model

import kotlinx.serialization.Serializable

/**
 * What the Command Bar has learned, kept in its own app-private file (design §5.7), never in the config export.
 * [apps] is keyed by `signalKey(AppKey)`.
 */
@Serializable
data class SearchSignals(
    /** Stays 1: every field after [apps] is additive with a default, so an M3a file loads unchanged. */
    val schema: Int = 1,
    val apps: Map<String, AppSignal> = emptyMap(),
    /** Results picked below the top for a query (design §5.7), boosted for that query. */
    val corrections: List<Correction> = emptyList(),
    /** Kept searches, newest last, only while Keep history is on. Never `call`/`text` phrases. */
    val queries: List<String> = emptyList(),
    /** Usage Access days per package (source `usage-access`); dropped whole when access goes. */
    val usage: Map<String, UsageSignal> = emptyMap(),
)

/** [query] is normalised; [target] is the picked result's id; [picks] are epoch millis, newest last (at most 10). */
@Serializable
data class Correction(val query: String, val target: String, val picks: List<Long>)

/** Start-of-day millis of the days a package was used, newest last, none older than 60 days. */
@Serializable
data class UsageSignal(val days: List<Long> = emptyList())

/** Launch times (epoch millis), newest last. */
@Serializable
data class AppSignal(val launches: List<Long> = emptyList())

/** Frecency half-life (parent spec §8.3). */
const val FRECENCY_HALF_LIFE_MS: Long = 7L * 24 * 60 * 60 * 1000
private const val MAX_LAUNCHES_PER_APP = 50
private const val MAX_APPS = 500

/** The signals key of [key]: package, activity and profile, so the same app in two profiles counts apart. */
fun signalKey(key: AppKey): String = "${key.packageName}/${key.className}/${key.userSerial}"

/** Σ 0.5^((now − t) / half-life) over [launches]; a launch in the future (clock change) counts as now. */
fun frecency(launches: List<Long>, now: Long): Double =
    launches.sumOf { t -> Math.pow(0.5, (now - t).coerceAtLeast(0).toDouble() / FRECENCY_HALF_LIFE_MS) }

/** Adds a launch of [key] at [now], keeping the newest 50 per app and at most 500 apps (the least frecent go). */
fun SearchSignals.recordLaunch(key: AppKey, now: Long): SearchSignals {
    val k = signalKey(key)
    val launches = ((apps[k]?.launches ?: emptyList()) + now).takeLast(MAX_LAUNCHES_PER_APP)
    var updated = apps + (k to AppSignal(launches))
    if (updated.size > MAX_APPS) {
        val drop = updated.entries.filter { it.key != k }.minByOrNull { frecency(it.value.launches, now) }?.key
        if (drop != null) updated = updated - drop
    }
    return copy(apps = updated)
}

/** Corrections fade over 30 days (design §5.7). */
const val CORRECTION_HALF_LIFE_MS: Long = 30L * 24 * 60 * 60 * 1000
private const val MAX_CORRECTIONS = 500
private const val MAX_PICKS = 10
private const val MAX_QUERIES = 100
private const val USAGE_KEEP_MS: Long = 60L * 24 * 60 * 60 * 1000
/** First words of phrases that carry names or messages: never kept. */
private val PHRASE_VERBS = setOf("call", "text")

/** Σ 0.5^((now − t) / 30 d) over the picks; a pick in the future counts as now. */
fun correctionWeight(c: Correction, now: Long): Double =
    c.picks.sumOf { t -> Math.pow(0.5, (now - t).coerceAtLeast(0).toDouble() / CORRECTION_HALF_LIFE_MS) }

/** Adds a pick of [target] for [query] at [now]; past 500 corrections the lightest goes. */
fun SearchSignals.recordCorrection(query: String, target: String, now: Long): SearchSignals {
    val existing = corrections.firstOrNull { it.query == query && it.target == target }
    val updated = Correction(query, target, ((existing?.picks ?: emptyList()) + now).takeLast(MAX_PICKS))
    var list = corrections.filterNot { it === existing } + updated
    if (list.size > MAX_CORRECTIONS) {
        val drop = list.filter { it !== updated }.minByOrNull { correctionWeight(it, now) }
        list = list.filterNot { it === drop }
    }
    return copy(corrections = list)
}

fun SearchSignals.removeCorrection(query: String, target: String): SearchSignals =
    copy(corrections = corrections.filterNot { it.query == query && it.target == target })

/** Keeps [text] trimmed as the newest search (a repeat moves to the end), at most 100; blank and call/text phrases are never kept. */
fun SearchSignals.recordQuery(text: String): SearchSignals {
    val t = text.trim()
    // Phrases carry names and messages, handoffs carry what you asked an app: neither is kept.
    if (t.isEmpty() || t.startsWith("@") || t.substringBefore(' ').lowercase() in PHRASE_VERBS) return this
    return copy(queries = (queries.filter { it != t } + t).takeLast(MAX_QUERIES))
}

fun SearchSignals.clearQueries(): SearchSignals = copy(queries = emptyList())

/** Unites [days] per package with what is stored, sorted, dropping days older than 60 days before [now]. */
fun SearchSignals.mergeUsage(days: Map<String, List<Long>>, now: Long): SearchSignals {
    val oldest = now - USAGE_KEEP_MS
    val merged = (usage.keys + days.keys).associateWith { pkg ->
        UsageSignal(((usage[pkg]?.days ?: emptyList()) + (days[pkg] ?: emptyList())).filter { it >= oldest }.distinct().sorted())
    }.filterValues { it.days.isNotEmpty() }
    return copy(usage = merged)
}

fun SearchSignals.dropUsage(): SearchSignals = copy(usage = emptyMap())
