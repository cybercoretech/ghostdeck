package net.cybercoretech.ghostdeck.search

/** How a query matched a label, best first. */
enum class MatchKind { EXACT, PREFIX, WORD_PREFIX, INITIALS, SUBSEQUENCE, TYPO, LEXICON }

/**
 * A match of a query against a label or one of its aliases. [quality] is in (0, 1] and stays inside its
 * kind's band (design §5.5), so ranking can rely on EXACT > PREFIX > WORD_PREFIX > INITIALS > SUBSEQUENCE > TYPO.
 * [matched] is the label or alias text that matched.
 */
data class Match(val quality: Double, val kind: MatchKind, val matched: String)

/** An alias match scores its band times this, so the real label wins a tie. */
internal const val ALIAS_DISCOUNT = 0.9

/** A label or alias normalised once at index time, so a keystroke only compares strings. */
internal class Prepared(val text: String) {
    val normalized: String = normalize(text)
    val words: List<String> = normalized.split(' ')
    val initials: String = words.joinToString("") { it.take(1) }
    /** What a typo is measured against: each word, and the whole text without spaces (see [typoQuality]). */
    val typoCandidates: List<String> = (words + normalized.replace(" ", "")).distinct()
}

object Matcher {
    /** The best match of [query] against [label] or any of [aliases]; null when nothing matches. */
    fun match(query: String, label: String, aliases: List<String> = emptyList()): Match? =
        matchPrepared(normalize(query), Prepared(label), aliases.map(::Prepared))

    /** [q] is already normalised; the engine calls this with targets prepared at index time. */
    internal fun matchPrepared(q: String, label: Prepared, aliases: List<Prepared> = emptyList()): Match? {
        if (q.isEmpty()) return null
        var best = matchOne(q, label)
        for (alias in aliases) {
            val m = matchOne(q, alias) ?: continue
            val discounted = m.copy(quality = m.quality * ALIAS_DISCOUNT)
            if (best == null || discounted.quality > best.quality) best = discounted
        }
        return best
    }

    private fun matchOne(q: String, target: Prepared): Match? {
        val t = target.normalized
        if (t.isEmpty()) return null
        if (q == t) return Match(1.0, MatchKind.EXACT, target.text)
        if (t.startsWith(q)) return Match(0.90 + 0.09 * q.length / t.length, MatchKind.PREFIX, target.text)
        val words = target.words
        words.drop(1).filter { it.startsWith(q) }.maxByOrNull { q.length.toDouble() / it.length }?.let {
            return Match(0.80 + 0.09 * q.length / it.length, MatchKind.WORD_PREFIX, target.text)
        }
        if (words.size >= 2 && q.length >= 2 && !q.contains(' ') && target.initials.startsWith(q)) {
            return Match(0.75, MatchKind.INITIALS, target.text)
        }
        // Most queries have no space: skip the copy, it runs for every target that got this far.
        val compact = if (' ' in q) q.replace(" ", "") else q
        subsequence(compact, t)?.let { return Match(it, MatchKind.SUBSEQUENCE, target.text) }
        return typoQualityPrepared(compact, target.typoCandidates)?.let { Match(it, MatchKind.TYPO, target.text) }
    }

    /**
     * fzf-style: every query char found in order (leftmost). Scored in 0.40..0.74 from coverage of the
     * target, how many matched chars start a word, and how tightly they sit together.
     */
    private fun subsequence(q: String, t: String): Double? {
        if (q.isEmpty() || q.length > t.length) return null
        var ti = 0
        var wordStarts = 0
        var first = -1
        var last = -1
        for (c in q) {
            while (ti < t.length && t[ti] != c) ti++
            if (ti == t.length) return null
            if (ti == 0 || t[ti - 1] == ' ') wordStarts++
            if (first < 0) first = ti
            last = ti
            ti++
        }
        val coverage = q.length.toDouble() / t.length
        val starts = wordStarts.toDouble() / q.length
        val tightness = q.length.toDouble() / (last - first + 1)
        val s = (0.5 * coverage + 0.3 * starts + 0.2 * tightness).coerceIn(0.0, 1.0)
        return 0.40 + 0.34 * s
    }
}
