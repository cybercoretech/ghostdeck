package net.cybercoretech.ghostdeck.search

import kotlin.math.abs
import kotlin.math.min

private val ROWS = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")

/** Longer queries are pastes, not typos: skip the quadratic edit distance for them. */
private const val MAX_TYPO_LENGTH = 32

private fun position(c: Char): Pair<Int, Int>? {
    ROWS.forEachIndexed { r, row -> row.indexOf(c).takeIf { it >= 0 }?.let { return r to it } }
    return null
}

/** Substitution cost: 0.5 for QWERTY neighbours (same row, or the staggered row above/below), else 1.0. */
internal fun keyCost(a: Char, b: Char): Double {
    if (a == b) return 0.0
    val (ra, ca) = position(a) ?: return 1.0
    val (rb, cb) = position(b) ?: return 1.0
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
