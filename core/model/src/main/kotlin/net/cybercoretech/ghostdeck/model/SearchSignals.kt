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
