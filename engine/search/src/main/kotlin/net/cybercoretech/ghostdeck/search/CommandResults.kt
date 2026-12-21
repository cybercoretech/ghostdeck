package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.model.CopyText
import net.cybercoretech.ghostdeck.model.SetAlarm
import net.cybercoretech.ghostdeck.model.SetTimer

/** Parsed commands rank above every fuzzy match (design §5.6). */
internal const val COMMAND_SCORE = 2.0

private fun command(id: String, title: String, kind: ResultKind, action: net.cybercoretech.ghostdeck.model.Action?, detail: String) =
    SearchResult(id, title, null, kind, action, null, COMMAND_SCORE, listOf(Reason("command", detail, COMMAND_SCORE)))

/** "10 min", "1 h 30 min", "1 min 30 s". */
internal fun durationText(seconds: Int): String {
    val h = seconds / 3600
    val m = seconds % 3600 / 60
    val s = seconds % 60
    return listOfNotNull(h.takeIf { it > 0 }?.let { "$it h" }, m.takeIf { it > 0 }?.let { "$it min" }, s.takeIf { it > 0 }?.let { "$it s" })
        .joinToString(" ")
}

/**
 * The rows a parsed command puts first: a calculator or unit answer for free text, the timer or alarm, a forced
 * calculation, or the "comes later" notice for a reserved verb. The WEB row is added by the engine, last.
 */
internal fun commandResults(parsed: ParsedQuery, ctx: SearchContext, contacts: List<IndexedContact> = emptyList()): List<SearchResult> = when (parsed) {
    is ParsedQuery.FreeText -> listOfNotNull(calcRow(parsed.text), unitRow(parsed.text))
    is ParsedQuery.Calc -> listOfNotNull(calcRow(parsed.text))
    is ParsedQuery.Timer -> listOf(
        command(
            "timer:${parsed.seconds}", "Timer ${durationText(parsed.seconds)}" + (parsed.label?.let { ": $it" } ?: ""),
            ResultKind.TIMER, SetTimer(parsed.seconds, parsed.label), "timer",
        ),
    )
    is ParsedQuery.Alarm -> listOf(
        command(
            "alarm:${parsed.hour}:${parsed.minute}", "Alarm %02d:%02d".format(parsed.hour, parsed.minute),
            ResultKind.ALARM, SetAlarm(parsed.hour, parsed.minute), "alarm",
        ),
    )
    is ParsedQuery.Reserved -> listOf(
        command("notice:${parsed.verb}", "Comes with Context Decks (${parsed.milestone})", ResultKind.NOTICE, null, "reserved verb"),
    )
    is ParsedQuery.Call -> callRows(parsed.target, contacts, ctx)
    is ParsedQuery.Text -> textRows(parsed.rest, contacts, ctx)
    is ParsedQuery.Deck, is ParsedQuery.Pin, ParsedQuery.Unpin, ParsedQuery.Why -> deckResults(parsed, ctx)
    is ParsedQuery.Web, ParsedQuery.AppsView, is ParsedQuery.Handoff -> emptyList()
}

private fun calcRow(text: String): SearchResult? {
    val value = Calculator.evaluate(text) ?: return null
    val shown = formatNumber(value)
    return command("calc:$text", "= $shown", ResultKind.CALC, CopyText(shown), "calculator")
}

private fun unitRow(text: String): SearchResult? {
    val c = Units.convert(text) ?: return null
    val shown = formatNumber(c.result)
    return command("unit:$text", "$shown ${c.to.symbol}", ResultKind.UNIT, CopyText(shown), "unit conversion")
}
