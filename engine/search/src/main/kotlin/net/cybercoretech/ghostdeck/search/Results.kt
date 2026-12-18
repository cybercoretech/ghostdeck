package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.model.Action
import net.cybercoretech.ghostdeck.model.SearchSignals

/** The most rows one search returns (the WEB fallback row included). */
const val MAX_RESULTS = 12

enum class ResultKind { APP, SHORTCUT, CALC, UNIT, TIMER, ALARM, SETTING, WEB, NOTICE }

/** One line of a "Why this?" breakdown: what contributed, in words, and by how much. */
data class Reason(val label: String, val detail: String, val factor: Double)

/** A row of results. [action] is null for NOTICE rows; [app] is set for APP rows. */
data class SearchResult(
    val id: String,
    val title: String,
    val subtitle: String?,
    val kind: ResultKind,
    val action: Action?,
    val app: AppEntry?,
    val score: Double,
    val reasons: List<Reason>,
)

/** An app shortcut to index; it is kept only while an indexed app has the same package and user. */
data class SearchShortcut(val packageName: String, val id: String, val label: String, val userSerial: Long)

/** Everything a search needs besides the text. */
data class SearchContext(
    val nowMillis: Long,
    val signals: SearchSignals = SearchSignals(),
    /** Off: ranking is match quality only (parent §11a.3 "Learning off"). */
    val learning: Boolean = true,
    /** False when nothing on the phone handles a web search: the WEB row is left out. */
    val webSearchAvailable: Boolean = true,
)

/** A ranking factor (design §5.2). Returns null to stay neutral. */
fun interface ResultScorer {
    fun factor(result: SearchResult, ctx: SearchContext): Reason?
}
