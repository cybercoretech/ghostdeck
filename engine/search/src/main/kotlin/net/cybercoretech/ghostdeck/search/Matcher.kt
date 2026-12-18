package net.cybercoretech.ghostdeck.search

/** How a query matched a label, best first. */
enum class MatchKind { EXACT, PREFIX, WORD_PREFIX, INITIALS, SUBSEQUENCE, TYPO }

/**
 * A match of a query against a label or one of its aliases. [quality] is in (0, 1] and stays inside its
 * kind's band (design §5.5), so ranking can rely on EXACT > PREFIX > WORD_PREFIX > INITIALS > SUBSEQUENCE > TYPO.
 * [matched] is the label or alias text that matched.
 */
data class Match(val quality: Double, val kind: MatchKind, val matched: String)

/** An alias match scores its band times this, so the real label wins a tie. */
internal const val ALIAS_DISCOUNT = 0.9

object Matcher {
    /** The best match of [query] against [label] or any of [aliases]; null when nothing matches. */
    fun match(query: String, label: String, aliases: List<String> = emptyList()): Match? {
        val q = normalize(query)
        if (q.isEmpty()) return null
        var best = matchOne(q, label)
        for (alias in aliases) {
            val m = matchOne(q, alias) ?: continue
            val discounted = m.copy(quality = m.quality * ALIAS_DISCOUNT)
            if (best == null || discounted.quality > best.quality) best = discounted
        }
        return best
    }

    private fun matchOne(q: String, target: String): Match? {
        val t = normalize(target)
        if (t.isEmpty()) return null
        if (q == t) return Match(1.0, MatchKind.EXACT, target)
        if (t.startsWith(q)) return Match(0.90 + 0.09 * q.length / t.length, MatchKind.PREFIX, target)
        val words = t.split(' ')
        words.drop(1).filter { it.startsWith(q) }.maxByOrNull { q.length.toDouble() / it.length }?.let {
            return Match(0.80 + 0.09 * q.length / it.length, MatchKind.WORD_PREFIX, target)
        }
        if (words.size >= 2 && q.length >= 2 && !q.contains(' ')) {
            val initials = words.joinToString("") { it.take(1) }
            if (initials.startsWith(q)) return Match(0.75, MatchKind.INITIALS, target)
        }
        subsequence(q.replace(" ", ""), t)?.let { return Match(it, MatchKind.SUBSEQUENCE, target) }
        return typo(q, t)?.let { Match(it, MatchKind.TYPO, target) }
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

    /** Typo fallback (Task 2); none yet. */
    @Suppress("UNUSED_PARAMETER")
    private fun typo(q: String, t: String): Double? = null
}
