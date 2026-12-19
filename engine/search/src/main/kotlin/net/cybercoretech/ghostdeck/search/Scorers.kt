package net.cybercoretech.ghostdeck.search

import java.time.Instant
import kotlin.math.abs
import kotlin.math.ln
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.Correction
import net.cybercoretech.ghostdeck.model.correctionWeight
import net.cybercoretech.ghostdeck.model.signalKey

private const val TIME_MIN_LAUNCHES = 5
private const val TIME_MIN_SHARE = 0.3
private const val MAX_CORRECTION_BOOST = 2.0
private const val USAGE_HALF_LIFE_MS: Long = 7L * 24 * 60 * 60 * 1000

/** Boosts apps you usually open around this hour: the share of launches within ±1 hour of now (design §5.7). */
class TimeOfDayScorer : ResultScorer {
    override fun factor(result: SearchResult, ctx: SearchContext): Reason? {
        if (result.kind != ResultKind.APP) return null
        val app = result.app ?: return null
        val launches = ctx.signals.apps[signalKey(app.key)]?.launches ?: return null
        if (launches.size < TIME_MIN_LAUNCHES) return null
        val now = hourOf(ctx.nowMillis, ctx)
        val near = launches.count { val d = abs(hourOf(it, ctx) - now); minOf(d, 24 - d) <= 1 }
        val share = near.toDouble() / launches.size
        if (share < TIME_MIN_SHARE) return null
        return Reason("time", "opened %d of %d times around %02d:00".format(near, launches.size, now), 1 + share)
    }

    private fun hourOf(millis: Long, ctx: SearchContext): Int = Instant.ofEpochMilli(millis).atZone(ctx.zone).hour
}

/** Boosts the row you picked below the top for this exact (normalised) query before: 1 + min(2, weight). */
class CorrectionScorer : ResultScorer {
    private class Memo(val query: String, val corrections: List<Correction>, val now: Long, val q: String, val weights: Map<String, Double>)
    // One search scores thousands of rows: normalise and index the query's corrections once per search, not per row.
    @Volatile private var memo: Memo? = null

    override fun factor(result: SearchResult, ctx: SearchContext): Reason? {
        val m = memo?.takeIf { it.query == ctx.query && it.corrections === ctx.signals.corrections && it.now == ctx.nowMillis }
            ?: run {
                val q = normalize(ctx.query)
                val weights = ctx.signals.corrections.filter { it.query == q }.associate { it.target to correctionWeight(it, ctx.nowMillis) }
                Memo(ctx.query, ctx.signals.corrections, ctx.nowMillis, q, weights).also { memo = it }
            }
        val w = m.weights[result.id] ?: return null
        if (m.q.isEmpty() || w <= 0.0) return null
        return Reason("correction", "picked for \"${m.q}\" before", 1 + minOf(MAX_CORRECTION_BOOST, w))
    }
}

/** Boosts personal-profile apps by the days Usage Access saw them used, fading over 7 days. */
class UsageAccessScorer : ResultScorer {
    override fun factor(result: SearchResult, ctx: SearchContext): Reason? {
        if (result.kind != ResultKind.APP) return null
        val app = result.app ?: return null
        // Usage stats cover the calling user only.
        if (app.profile != ProfileKind.PERSONAL) return null
        val days = ctx.signals.usage[app.key.packageName]?.days?.takeIf { it.isNotEmpty() } ?: return null
        val w = days.sumOf { d -> Math.pow(0.5, (ctx.nowMillis - d).coerceAtLeast(0).toDouble() / USAGE_HALF_LIFE_MS) }
        return Reason("usage", "used on %d days lately (Usage Access)".format(days.size), 1 + 0.5 * ln(1 + w))
    }
}
