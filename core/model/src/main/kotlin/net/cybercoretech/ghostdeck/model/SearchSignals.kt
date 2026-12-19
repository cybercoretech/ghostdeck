package net.cybercoretech.ghostdeck.model

import kotlinx.serialization.Serializable

/**
 * What the Command Bar has learned, kept in its own app-private file (design §5.7), never in the config export.
 * [apps] is keyed by `signalKey(AppKey)`.
 */
@Serializable
data class SearchSignals(val schema: Int = 1, val apps: Map<String, AppSignal> = emptyMap())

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
