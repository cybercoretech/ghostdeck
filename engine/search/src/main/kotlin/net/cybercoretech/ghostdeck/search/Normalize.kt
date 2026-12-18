package net.cybercoretech.ghostdeck.search

import java.text.Normalizer

private val SPACES = Regex("\\s+")

/** Lowercase, accents stripped ("Émile" -> "emile"), runs of whitespace collapsed and trimmed. */
fun normalize(text: String): String {
    val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
    val stripped = buildString(decomposed.length) {
        decomposed.forEach { if (Character.getType(it.code) != Character.NON_SPACING_MARK.toInt()) append(it) }
    }
    return stripped.lowercase().replace(SPACES, " ").trim()
}
