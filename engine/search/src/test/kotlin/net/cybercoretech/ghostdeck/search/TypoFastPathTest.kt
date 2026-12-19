package net.cybercoretech.ghostdeck.search

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

/** The per-keystroke typo path (prepared candidates, early exit) must answer exactly as the plain reference does. */
class TypoFastPathTest {
    private val alphabet = "abcdefghijklmnopqrstuvwxyz0123456789*-"

    private fun word(r: Random, min: Int, max: Int) = (0 until r.nextInt(min, max + 1)).map { alphabet[r.nextInt(alphabet.length)] }.joinToString("")

    @Test fun preparedTypoQualityMatchesTheReference() {
        val r = Random(42)
        val vocab = listOf("photo", "maps", "music", "spotify", "signal", "camera", "notes", "calendar", "clock", "chat")
        repeat(20_000) {
            val label = (0 until r.nextInt(1, 4)).joinToString(" ") { if (r.nextBoolean()) vocab[r.nextInt(vocab.size)] else word(r, 1, 9) }
            val q = when (r.nextInt(3)) {
                0 -> word(r, 1, 8)
                1 -> vocab[r.nextInt(vocab.size)].let { v -> v.substring(0, r.nextInt(1, v.length + 1)) + word(r, 0, 2) }
                else -> label.replace(" ", "").let { s -> if (s.length > 2) s.substring(1) else s }
            }
            val t = normalize(label)
            assertEquals("q=$q t=$t", typoQuality(q, t), typoQualityPrepared(q.replace(" ", ""), Prepared(label).typoCandidates))
        }
    }

    @Test fun boundedDistanceAgreesWithinTheLimit() {
        val r = Random(7)
        repeat(20_000) {
            val a = word(r, 1, 8)
            val b = word(r, 1, 10)
            val full = damerau(a, b)
            for (limit in listOf(1.0, 2.0)) {
                val bounded = damerauWithin(a, b, limit)
                if (full <= limit) assertEquals("a=$a b=$b", full, bounded, 0.0)
                else assertEquals("a=$a b=$b limit=$limit", true, bounded > limit)
            }
        }
    }
}
