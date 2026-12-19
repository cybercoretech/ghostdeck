package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.Dial
import net.cybercoretech.ghostdeck.model.Lexicon
import net.cybercoretech.ghostdeck.model.OpenApp
import net.cybercoretech.ghostdeck.model.OpenSettings
import net.cybercoretech.ghostdeck.model.OpenShortcut
import net.cybercoretech.ghostdeck.model.WebSearch

/** A lexicon match scores this times the synonym's EXACT or PREFIX quality (design §5.6). */
const val LEXICON_FACTOR = 0.70
/** Under a strong match, subsequence matches below this quality are dropped. */
private const val WEAK_SUBSEQUENCE = 0.55
/** Ghostdeck's own app row: half its match, so "Ghostdeck settings" comes first. */
private const val SELF_FACTOR = 0.5
private const val SELF_REASON = "self"
/** Shorter queries never use the lexicon: two letters prefix too many words. */
private const val LEXICON_MIN_QUERY = 3

/** Settings titles and keywords, prepared once. */
private val SETTINGS = SETTINGS_KEYWORDS.map { (target, words) -> target to (listOf(settingsTitle(target)) + words).map(::Prepared) }

/**
 * The Command Bar's engine: an in-memory index of apps and shortcuts, searched per keystroke (design §5.2).
 * [index] and [search] may run on different threads: each index is swapped in whole.
 */
class SearchEngine(private val scorers: List<ResultScorer> = emptyList()) {
    private class IndexedApp(val entry: AppEntry, val label: Prepared, val aliases: List<Prepared>, val capabilities: Set<String>)
    private class LexiconWord(val word: Prepared, val capability: String)
    private class IndexedShortcut(val shortcut: SearchShortcut, val label: Prepared, val appLabel: String)
    private class Index(
        val apps: List<IndexedApp>,
        val shortcuts: List<IndexedShortcut>,
        val lexicon: List<LexiconWord> = emptyList(),
        val handoff: List<IndexedTarget> = emptyList(),
        val selfPackage: String? = null,
    )

    @Volatile private var current = Index(emptyList(), emptyList())
    @Volatile private var contacts: List<IndexedContact> = emptyList()

    /** Swaps in the contacts to search (opt-in, design §5.6); they are only ever held in memory. */
    fun indexContacts(contacts: List<SearchContact>) {
        this.contacts = contacts.map { IndexedContact(it, Prepared(it.name)) }
    }

    /** The indexed apps, for Recent (Task 8). */
    internal val indexedApps: List<AppEntry> get() = current.apps.map { it.entry }

    /**
     * Callers pass only visible, non-hidden apps; shortcuts of any other app are dropped. [capabilities] says what
     * each app can do, so [lexicon] words ("selfie") can find it.
     */
    fun index(
        apps: List<AppEntry>,
        shortcuts: List<SearchShortcut>,
        lexicon: Lexicon = Lexicon(),
        capabilities: Map<AppKey, Set<String>> = emptyMap(),
        /** Apps that accept shared text, for `@target text` (AI Handoff, design §5.6). */
        handoffTargets: List<HandoffTarget> = emptyList(),
        /** Ghostdeck's own package: its app row ranks below "Ghostdeck settings", which is what people want. */
        selfPackage: String? = null,
    ) {
        val labels = apps.associate { (it.key.packageName to it.key.userSerial) to it.label }
        current = Index(
            apps.map { IndexedApp(it, Prepared(it.label), aliasesFor(it.key).map(::Prepared), capabilities[it.key].orEmpty()) },
            shortcuts.mapNotNull { s -> labels[s.packageName to s.userSerial]?.let { IndexedShortcut(s, Prepared(s.label), it) } },
            lexicon.entries.flatMap { e -> e.words.map { LexiconWord(Prepared(it), e.capability) } },
            handoffTargets.map(::IndexedTarget),
            selfPackage,
        )
    }

    /**
     * Commands first (calculator, units, timer, alarm, notice), then ranked apps, shortcuts and settings, then
     * the WEB row last when something handles it; at most [MAX_RESULTS] rows, the WEB row kept.
     */
    fun search(raw: String, context: SearchContext): List<SearchResult> {
        val ctx = context.copy(query = raw)
        val parsed = QueryParser.parse(raw)
        // Handoff rows stand alone: no fuzzy rows and no web row under an @ query.
        if (parsed is ParsedQuery.Handoff) return handoffRows(parsed.rest, current.handoff).take(MAX_RESULTS)
        val commands = commandResults(parsed, ctx, contacts)
        val fuzzyText = when (parsed) {
            is ParsedQuery.FreeText -> parsed.text
            // Apps named after the verb ("Timer Pro") still show under the command row.
            is ParsedQuery.Timer -> parsed.text.substringBefore(' ')
            is ParsedQuery.Alarm -> parsed.text.substringBefore(' ')
            else -> null
        }
        val ranked = fuzzyText?.let { rank(textResults(it, ctx), ctx) }.orEmpty()
        val webText = when (parsed) {
            is ParsedQuery.Web -> parsed.text
            is ParsedQuery.FreeText -> parsed.text.takeIf { it.isNotBlank() }
            else -> null
        }
        val web = webText?.takeIf { ctx.webSearchAvailable }?.let { text ->
            SearchResult("web:$text", "Search web for \"$text\"", null, ResultKind.WEB, WebSearch(text), null, 0.0, emptyList())
        }
        val body = (commands + ranked).take(if (web == null) MAX_RESULTS else MAX_RESULTS - 1)
        return if (web == null) body else body + web
    }

    private fun textResults(text: String, ctx: SearchContext): List<SearchResult> {
        val index = current
        val q = normalize(text)
        val out = ArrayList<Pair<MatchKind, SearchResult>>()
        val lexiconHits = lexiconHits(q, index.lexicon)
        index.apps.forEach { app ->
            val own = Matcher.matchPrepared(q, app.label, app.aliases)
            val lex = app.capabilities.mapNotNull { lexiconHits[it] }.maxByOrNull { it.quality }
            val m = listOfNotNull(own, lex).maxByOrNull { it.quality } ?: return@forEach
            val key = app.entry.key
            val self = key.packageName == index.selfPackage
            out.add(m.kind to SearchResult(
                id = "app:${key.packageName}/${key.className}/${key.userSerial}",
                title = app.entry.label,
                subtitle = profileLabel(app.entry.profile),
                kind = ResultKind.APP,
                action = OpenApp(key),
                app = app.entry,
                score = if (self) m.quality * SELF_FACTOR else m.quality,
                reasons = listOfNotNull(matchReason(m), if (self) Reason(SELF_REASON, "Ghostdeck itself, below its settings", SELF_FACTOR) else null),
            ))
        }
        SETTINGS.forEach { (target, prepared) ->
            val m = prepared.mapNotNull { Matcher.matchPrepared(q, it) }.maxByOrNull { it.quality } ?: return@forEach
            out.add(m.kind to SearchResult(
                id = "setting:${target.name}",
                title = settingsTitle(target),
                subtitle = "Settings",
                kind = ResultKind.SETTING,
                action = OpenSettings(target),
                app = null,
                score = m.quality,
                reasons = listOf(matchReason(m)),
            ))
        }
        index.shortcuts.forEach { s ->
            val m = Matcher.matchPrepared(q, s.label) ?: return@forEach
            val sc = s.shortcut
            out.add(m.kind to SearchResult(
                id = "shortcut:${sc.packageName}/${sc.id}/${sc.userSerial}",
                title = sc.label,
                subtitle = s.appLabel,
                kind = ResultKind.SHORTCUT,
                action = OpenShortcut(sc.packageName, sc.id, sc.userSerial, sc.label),
                app = null,
                score = m.quality,
                reasons = listOf(matchReason(m)),
            ))
        }
        if (ctx.contactsAccess) contacts.forEach { c ->
            val m = Matcher.matchPrepared(q, c.name) ?: return@forEach
            c.contact.numbers.forEachIndexed { n, num ->
                out.add(m.kind to SearchResult(
                    id = "contact:${c.contact.id}:$n",
                    title = c.contact.name,
                    subtitle = "${num.label} · ${num.number}",
                    kind = ResultKind.CONTACT,
                    action = Dial(num.number),
                    app = null,
                    score = m.quality,
                    reasons = listOf(matchReason(m)),
                ))
            }
        }
        return floor(out)
    }

    /**
     * The ranking floor: when anything matched at INITIALS or better, weak SUBSEQUENCE matches (quality < 0.55) and
     * every TYPO match go, so a strong answer isn't padded with noise. LEXICON matches always stay.
     */
    private fun floor(found: List<Pair<MatchKind, SearchResult>>): List<SearchResult> {
        val strong = found.any { it.first.ordinal <= MatchKind.INITIALS.ordinal }
        return found.filter { (kind, r) ->
            !strong || when (kind) {
                MatchKind.TYPO -> false
                MatchKind.SUBSEQUENCE -> r.score >= WEAK_SUBSEQUENCE
                else -> true
            }
        }.map { it.second }
    }

    /**
     * score = match quality x every scorer's factor (skipped with learning off), best first, ties by title.
     * Ghostdeck's own row gets no factors: launching yourself would lift it back above its settings.
     */
    internal fun rank(results: List<SearchResult>, ctx: SearchContext): List<SearchResult> {
        val scored = if (!ctx.learning || scorers.isEmpty()) results else results.map { r ->
            if (r.reasons.any { it.label == SELF_REASON }) return@map r
            val factors = scorers.mapNotNull { it.factor(r, ctx) }
            if (factors.isEmpty()) r
            else r.copy(score = factors.fold(r.score) { s, f -> s * f.factor }, reasons = r.reasons + factors)
        }
        return scored.sortedWith(compareByDescending<SearchResult> { it.score }.thenBy { it.title.lowercase() })
    }

    /** Per capability, the best lexicon word [q] is an exact or prefix match of, as a LEXICON match ("word means capability"). */
    private fun lexiconHits(q: String, words: List<LexiconWord>): Map<String, Match> {
        if (q.length < LEXICON_MIN_QUERY || words.isEmpty()) return emptyMap()
        val hits = HashMap<String, Match>()
        for (w in words) {
            val m = Matcher.matchPrepared(q, w.word) ?: continue
            if (m.kind != MatchKind.EXACT && m.kind != MatchKind.PREFIX) continue
            val lex = Match(LEXICON_FACTOR * m.quality, MatchKind.LEXICON, "${w.word.text}\u0000${w.capability}")
            if ((hits[w.capability]?.quality ?: 0.0) < lex.quality) hits[w.capability] = lex
        }
        return hits
    }

    private fun matchReason(m: Match): Reason {
        if (m.kind == MatchKind.LEXICON) {
            val (word, capability) = m.matched.split('\u0000')
            return Reason("lexicon", "\"$word\" means $capability", m.quality)
        }
        return Reason("match", "${m.kind.name.lowercase().replace('_', ' ')} on \"${m.matched}\"", m.quality)
    }

    private fun profileLabel(kind: ProfileKind): String? = when (kind) {
        ProfileKind.WORK -> "Work"
        ProfileKind.PRIVATE -> "Private"
        else -> null
    }
}
