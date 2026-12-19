package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.model.AllowContactsSearch
import net.cybercoretech.ghostdeck.model.Dial
import net.cybercoretech.ghostdeck.model.Sms

/** A contact with its name prepared once at index time. */
internal class IndexedContact(val contact: SearchContact, val name: Prepared)

/** Phone rows show at most this many lines, so one common name can't fill the list. */
private const val MAX_PHONE_ROWS = 6
private val NUMBER_CHARS = Regex("""[0-9+()\-. ]+""")
private val WORD = Regex("""\S+""")

/** Only digits, spaces and `+ - ( ) .`, with at least 3 digits. */
fun looksLikeNumber(text: String): Boolean = NUMBER_CHARS.matches(text) && text.count(Char::isDigit) >= 3

/** Matches a name strongly enough to act on: exact, prefix, word prefix or initials. */
private fun strong(q: String, c: IndexedContact): Match? =
    Matcher.matchPrepared(q, c.name)?.takeIf { it.kind.ordinal <= MatchKind.INITIALS.ordinal }

private fun allowRow() = SearchResult(
    "permission:contacts", "Allow contacts search", "Find people by name for call and text", ResultKind.PERMISSION,
    AllowContactsSearch, null, COMMAND_SCORE, listOf(Reason("command", "contacts permission", COMMAND_SCORE)),
)

private fun phoneRow(id: String, title: String, subtitle: String?, kind: ResultKind, action: net.cybercoretech.ghostdeck.model.Action) =
    SearchResult(id, title, subtitle, kind, action, null, COMMAND_SCORE, listOf(Reason("command", kind.name.lowercase(), COMMAND_SCORE)))

/** The rows of "call <target>": a dialled number, the allow row, or one row per number of each matching contact. */
internal fun callRows(target: String, contacts: List<IndexedContact>, ctx: SearchContext): List<SearchResult> {
    if (looksLikeNumber(target)) return listOf(phoneRow("call:number", "Call $target", null, ResultKind.CALL, Dial(target)))
    if (!ctx.contactsAccess) return listOf(allowRow())
    val q = normalize(target)
    return contacts.mapNotNull { c -> strong(q, c)?.let { c to it.quality } }.sortedByDescending { it.second }
        .flatMap { (c, _) ->
            c.contact.numbers.mapIndexed { n, num ->
                phoneRow("call:${c.contact.id}:$n", "Call ${c.contact.name}", "${num.label} · ${num.number}", ResultKind.CALL, Dial(num.number))
            }
        }.take(MAX_PHONE_ROWS)
}

/**
 * The rows of "text <rest>". A leading run of number-only words is the number; otherwise the name is the longest
 * of the first 1–3 words that matches a contact. The body is the rest, with its case kept.
 */
internal fun textRows(rest: String, contacts: List<IndexedContact>, ctx: SearchContext): List<SearchResult> {
    val words = WORD.findAll(rest).map { it.value }.toList()
    val numberWords = words.takeWhile { NUMBER_CHARS.matches(it) }
    val number = numberWords.joinToString(" ")
    if (numberWords.isNotEmpty() && looksLikeNumber(number)) {
        val body = words.drop(numberWords.size).joinToString(" ")
        return listOf(phoneRow("sms:number", if (body.isEmpty()) "Text $number" else "Text $number: $body", null, ResultKind.SMS, Sms(number, body)))
    }
    if (!ctx.contactsAccess) return listOf(allowRow())
    for (n in minOf(3, words.size) downTo 1) {
        val q = normalize(words.take(n).joinToString(" "))
        val matched = contacts.mapNotNull { c -> strong(q, c)?.let { c to it.quality } }.sortedByDescending { it.second }
        if (matched.isEmpty()) continue
        val body = words.drop(n).joinToString(" ")
        return matched.flatMap { (c, _) ->
            c.contact.numbers.mapIndexed { i, num ->
                val name = c.contact.name
                phoneRow("sms:${c.contact.id}:$i", if (body.isEmpty()) "Text $name" else "Text $name: $body", "${num.label} · ${num.number}", ResultKind.SMS, Sms(num.number, body))
            }
        }.take(MAX_PHONE_ROWS)
    }
    return emptyList()
}
