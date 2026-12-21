package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.model.Action
import net.cybercoretech.ghostdeck.model.SearchSignals

/** The most rows one search returns (the WEB fallback row included). */
const val MAX_RESULTS = 12

enum class ResultKind { APP, SHORTCUT, CALC, UNIT, TIMER, ALARM, SETTING, WEB, NOTICE, CONTACT, CALL, SMS, PERMISSION, HANDOFF, DECK }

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

/** A phone number of a contact; [label] is how the phone book names it ("Mobile", "Work"). */
data class ContactNumber(val number: String, val label: String)

/** A contact to search, only ever held in memory (design §5.6, opt-in). */
data class SearchContact(val id: Long, val name: String, val numbers: List<ContactNumber>)

/** Everything a search needs besides the text. */
data class SearchContext(
    val nowMillis: Long,
    val signals: SearchSignals = SearchSignals(),
    /** Off: ranking is match quality only (parent §11a.3 "Learning off"). */
    val learning: Boolean = true,
    /** False when nothing on the phone handles a web search: the WEB row is left out. */
    val webSearchAvailable: Boolean = true,
    /** Contact search is on and READ_CONTACTS is granted: contact rows may show. */
    val contactsAccess: Boolean = false,
    /** The zone the time-of-day scorer reads hours in. */
    val zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    /** The typed text; set by [SearchEngine.search] so scorers (corrections) can see it. */
    val query: String = "",
    /** The decks `deck` and `pin` can name, in priority order (M4). */
    val decks: List<DeckRef> = emptyList(),
    /** The active deck's name, for `why` and the boost reason. */
    val activeDeckName: String = "Home",
    /** Apps the active deck boosts ([DeckBoostScorer]). */
    val boosted: Set<net.cybercoretech.ghostdeck.model.AppKey> = emptySet(),
)

/** A deck as the bar sees it: [icon] is the glyph shown in rows. */
data class DeckRef(val id: String, val name: String, val icon: String)

/** A ranking factor (design §5.2). Returns null to stay neutral. */
fun interface ResultScorer {
    fun factor(result: SearchResult, ctx: SearchContext): Reason?
}
