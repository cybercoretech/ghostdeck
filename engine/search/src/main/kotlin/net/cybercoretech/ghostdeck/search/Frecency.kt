package net.cybercoretech.ghostdeck.search

import kotlin.math.ln
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.model.frecency
import net.cybercoretech.ghostdeck.model.signalKey

/** Boosts apps you launch often and lately: factor 1 + ln(1 + frecency), explained as "used N× recently". */
class FrecencyScorer : ResultScorer {
    override fun factor(result: SearchResult, ctx: SearchContext): Reason? {
        if (result.kind != ResultKind.APP) return null
        val app = result.app ?: return null
        val launches = ctx.signals.apps[signalKey(app.key)]?.launches ?: return null
        val f = frecency(launches, ctx.nowMillis)
        if (f <= 0.0) return null
        return Reason("frecency", "used ${launches.size}× recently", 1 + ln(1 + f))
    }
}

/** Indexed apps you have launched, most frecent first: the empty bar's Recent row. Apps no longer indexed never show; learning off shows none. */
fun SearchEngine.recent(ctx: SearchContext, limit: Int): List<AppEntry> =
    if (!ctx.learning) emptyList() else indexedApps.mapNotNull { app ->
        val launches = ctx.signals.apps[signalKey(app.key)]?.launches ?: return@mapNotNull null
        (app to frecency(launches, ctx.nowMillis)).takeIf { it.second > 0.0 }
    }.sortedByDescending { it.second }.take(limit).map { it.first }
