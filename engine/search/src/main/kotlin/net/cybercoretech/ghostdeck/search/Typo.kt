package net.cybercoretech.ghostdeck.search

import kotlin.math.abs
import kotlin.math.min

private val ROWS = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")

/** Longer queries are pastes, not typos: skip the quadratic edit distance for them. */
private const val MAX_TYPO_LENGTH = 32

/** Each ASCII char's key as row * 16 + column, or -1: looked up per cell of the edit table, so no scanning. */
private val KEY_POS = IntArray(128) { -1 }.also { pos ->
    ROWS.forEachIndexed { r, row -> row.forEachIndexed { c, ch -> pos[ch.code] = r * 16 + c } }
}

/** Substitution cost: 0.5 for QWERTY neighbours (same row, or the staggered row above/below), else 1.0. */
internal fun keyCost(a: Char, b: Char): Double {
    if (a == b) return 0.0
    val pa = if (a.code < 128) KEY_POS[a.code] else -1
    val pb = if (b.code < 128) KEY_POS[b.code] else -1
    if (pa < 0 || pb < 0) return 1.0
    val ra = pa / 16
    val ca = pa % 16
    val rb = pb / 16
    val cb = pb % 16
    val near = when (rb - ra) {
        0 -> abs(cb - ca) == 1
        1 -> cb == ca || cb == ca - 1 // the row below sits half a key to the right
        -1 -> cb == ca || cb == ca + 1
        else -> false
    }
    return if (near) 0.5 else 1.0
}

/** Optimal-string-alignment distance: insert/delete 1, substitute [keyCost], adjacent transposition 1. */
internal fun damerau(a: String, b: String): Double {
    val d = Array(a.length + 1) { DoubleArray(b.length + 1) }
    for (i in 0..a.length) d[i][0] = i.toDouble()
    for (j in 0..b.length) d[0][j] = j.toDouble()
    for (i in 1..a.length) for (j in 1..b.length) {
        var v = min(min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + keyCost(a[i - 1], b[j - 1]))
        if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = min(v, d[i - 2][j - 2] + 1)
        d[i][j] = v
    }
    return d[a.length][b.length]
}

/**
 * [damerau] when it is at most [limit]; otherwise some value above [limit], found as soon as two rows in a row
 * are past it (a later row can only build on those, so the distance can no longer come back under the limit).
 */
internal fun damerauWithin(a: String, b: String, limit: Double): Double {
    val n = b.length
    var prev2 = DoubleArray(n + 1)
    var prev = DoubleArray(n + 1) { it.toDouble() }
    var cur = DoubleArray(n + 1)
    var prevMin = 0.0
    for (i in 1..a.length) {
        cur[0] = i.toDouble()
        var rowMin = cur[0]
        for (j in 1..n) {
            var v = min(min(prev[j] + 1, cur[j - 1] + 1), prev[j - 1] + keyCost(a[i - 1], b[j - 1]))
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = min(v, prev2[j - 2] + 1)
            cur[j] = v
            if (v < rowMin) rowMin = v
        }
        if (rowMin > limit && prevMin + 1 > limit) return rowMin
        prevMin = rowMin
        val spare = prev2
        prev2 = prev
        prev = cur
        cur = spare
    }
    return prev[n]
}

/**
 * [typoQuality] for a [query] with spaces already removed, against [candidates] prepared at index time
 * (the target's words and the target without spaces, see Prepared.typoCandidates).
 */
internal fun typoQualityPrepared(query: String, candidates: List<String>): Double? {
    if (query.isEmpty() || query.length > MAX_TYPO_LENGTH) return null
    val allowed = if (query.length <= 4) 1.0 else 2.0
    var best = Double.MAX_VALUE
    for (c in candidates) {
        if (abs(c.length - query.length) > allowed) continue
        val d = damerauWithin(query, c, allowed)
        if (d < best) best = d
    }
    if (best > allowed) return null
    return (0.39 - 0.19 * best / allowed).coerceIn(0.20, 0.39)
}

/**
 * Typo quality for normalised [q] against normalised [t], or null: the query (spaces removed) is compared
 * with each word of [t] and with [t] without spaces. Allowed distance is 1 for queries of up to 4 chars, 2
 * above (design §5.5). Quality = 0.39 - 0.19 * distance / allowed, inside the TYPO band.
 */
internal fun typoQuality(q: String, t: String): Double? {
    val query = q.replace(" ", "")
    if (query.isEmpty() || query.length > MAX_TYPO_LENGTH) return null
    val allowed = if (query.length <= 4) 1.0 else 2.0
    val candidates = t.split(' ') + t.replace(" ", "")
    val best = candidates.filter { abs(it.length - query.length) <= allowed }.minOfOrNull { damerau(query, it) } ?: return null
    if (best > allowed) return null
    return (0.39 - 0.19 * best / allowed).coerceIn(0.20, 0.39)
}
