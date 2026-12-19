package net.cybercoretech.ghostdeck.model

import kotlinx.serialization.Serializable

/**
 * Everyday words mapped to what an app can do (design §5.6 intent lexicon), bundled as `assets/lexicon/en.json`.
 * A capability ("camera") resolves to installed apps by probing their intent filters and category.
 */
@Serializable
data class Lexicon(val schema: Int = 1, val entries: List<LexiconEntry> = emptyList())

@Serializable
data class LexiconEntry(val capability: String, val words: List<String>)
