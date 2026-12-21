package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.model.Action
import net.cybercoretech.ghostdeck.model.PinAt
import net.cybercoretech.ghostdeck.model.PinDeck
import net.cybercoretech.ghostdeck.model.PinForever
import net.cybercoretech.ghostdeck.model.PinNextChange
import net.cybercoretech.ghostdeck.model.PinUntil
import net.cybercoretech.ghostdeck.model.ShowDeckWhy
import net.cybercoretech.ghostdeck.model.SwitchDeck
import net.cybercoretech.ghostdeck.model.Unpin
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime

private const val HOUR_MS = 3_600_000L
private const val MINUTE_MS = 60_000L
private val DURATION = Regex("""^(?:(\d+)h)?(?:(\d+)m)?$""")
private val CLOCK = Regex("""^(\d{1,2})(?::(\d{2}))?\s*(am|pm)?$""")
/** The trailing duration of `pin <name> <duration>`. */
private val PIN_TAIL = Regex("""^(.*?)\s+(forever|until\s+.+|\d+h(?:\d+m)?|\d+m)$""")

private fun deckRow(id: String, title: String, action: Action?, kind: ResultKind = ResultKind.DECK) =
    SearchResult(id, title, null, kind, action, null, COMMAND_SCORE, listOf(Reason("command", "deck", COMMAND_SCORE)))

/** Decks whose name starts with [name], case- and accent-blind; a blank name lists them all. */
private fun named(name: String, ctx: SearchContext): List<DeckRef> {
    val q = normalize(name)
    return ctx.decks.filter { normalize(it.name).startsWith(q) }
}

/** The rows for the M4 deck verbs (design M4 §5.3). */
internal fun deckResults(parsed: ParsedQuery, ctx: SearchContext): List<SearchResult> = when (parsed) {
    is ParsedQuery.Deck -> named(parsed.name, ctx).map { deckRow("deck:switch:${it.id}", "Switch to ${it.icon} ${it.name}", SwitchDeck(it.id)) }
        .ifEmpty { listOf(noDeck(parsed.name)) }
    is ParsedQuery.Pin -> pinRows(parsed.rest, ctx)
    ParsedQuery.Unpin -> listOf(deckRow("deck:unpin", "Unpin deck", Unpin))
    ParsedQuery.Why -> listOf(deckRow("deck:why", "Why ${ctx.activeDeckName}?", ShowDeckWhy))
    else -> emptyList()
}

private fun noDeck(name: String) = deckRow("deck:none:$name", "No deck called $name", null, ResultKind.NOTICE)

private fun pinRows(rest: String, ctx: SearchContext): List<SearchResult> {
    val tail = PIN_TAIL.matchEntire(rest)
    val until = tail?.let { untilOf(it.groupValues[2], ctx) }
    val name = if (until != null) tail.groupValues[1] else rest
    val decks = named(name, ctx).ifEmpty { return listOf(noDeck(name)) }
    val options = if (until != null) listOf(until) else listOf(
        PinAt(ctx.nowMillis + HOUR_MS) to "for 1 h",
        PinNextChange(emptySet()) to "until next change",
        PinForever to "until you unpin",
    )
    return decks.flatMap { d ->
        options.map { (u, words) -> deckRow("deck:pin:${d.id}:$words", "Pin ${d.icon} ${d.name} $words", PinDeck(d.id, u)) }
    }
}

/** `30m`, `2h`, `1h30m`, `until 18:00`, `until 6pm` (a time already past means tomorrow), `forever`. */
private fun untilOf(text: String, ctx: SearchContext): Pair<PinUntil, String>? {
    if (text == "forever") return PinForever to "until you unpin"
    if (text.startsWith("until")) {
        val m = CLOCK.matchEntire(text.removePrefix("until").trim()) ?: return null
        var h = m.groupValues[1].toInt()
        val min = m.groupValues[2].ifEmpty { "0" }.toInt()
        when (m.groupValues[3]) { "am" -> if (h == 12) h = 0; "pm" -> if (h < 12) h += 12 }
        if (h > 23 || min > 59) return null
        val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(ctx.nowMillis), ctx.zone)
        var at = now.with(LocalTime.of(h, min))
        if (!at.isAfter(now)) at = at.plusDays(1)
        return PinAt(at.toInstant().toEpochMilli()) to "until %02d:%02d".format(h, min)
    }
    val m = DURATION.matchEntire(text) ?: return null
    val hours = m.groupValues[1].ifEmpty { "0" }.toLong()
    val minutes = m.groupValues[2].ifEmpty { "0" }.toLong()
    val ms = hours * HOUR_MS + minutes * MINUTE_MS
    if (ms <= 0) return null
    return PinAt(ctx.nowMillis + ms) to "for ${durationText((ms / 1000).toInt())}"
}
