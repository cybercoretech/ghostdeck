package net.cybercoretech.ghostdeck.search

/** What the Command Bar's text means (design §5.4). Anything that isn't a verb is [FreeText]. */
sealed interface ParsedQuery {
    data class FreeText(val text: String) : ParsedQuery
    /** [label] is the "to …" of "remind me in 10m to call Bob", as typed. */
    data class Timer(val seconds: Int, val text: String, val label: String? = null) : ParsedQuery
    data class Alarm(val hour: Int, val minute: Int, val text: String) : ParsedQuery
    data class Web(val text: String) : ParsedQuery
    /** "=" prefix forces the calculator. */
    data class Calc(val text: String) : ParsedQuery
    /** A verb that parses but arrives in a later milestone ("deck car" -> M4). */
    data class Reserved(val verb: String, val milestone: String) : ParsedQuery
    /** "call <target>": a number, or a person's name as typed. */
    data class Call(val target: String, val text: String) : ParsedQuery
    /** "text <name> <body>": the engine splits the name from the body. */
    data class Text(val rest: String, val text: String) : ParsedQuery
    /** "apps": the Recent + A-Z apps view. */
    data object AppsView : ParsedQuery
    /** "@<target> <text>": [rest] is everything after the "@"; the engine knows the targets, so it splits it. */
    data class Handoff(val rest: String) : ParsedQuery
    /** Context Decks (M4): `deck <name>`, `pin <name> [duration]`, `unpin`, `why`. Names are matched by the engine. */
    data class Deck(val name: String) : ParsedQuery
    data class Pin(val rest: String) : ParsedQuery
    data object Unpin : ParsedQuery
    data object Why : ParsedQuery
}

object QueryParser {
    /** Verbs that parse but arrive later (plugin verbs, M5). The M4 deck verbs moved out when decks landed. */
    private val RESERVED = emptyMap<String, String>()
    /** Verbs offered as hints, with the trailing space for those that take arguments. */
    private val HINTED = listOf("timer ", "alarm ", "apps", "call ", "text ", "remind me in ", "wake me at ")
    private val CALL = Regex("""^call\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val TEXT = Regex("""^text\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val WAKE = Regex("""^wake me at\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val REMIND = Regex("""^remind me in\s+(.+?)(?:\s+to\s+(.+))?$""", RegexOption.IGNORE_CASE)
    private val TIMER_FOR = Regex("""^timer for\s+(.+)$""", RegexOption.IGNORE_CASE)
    /** AlarmClock.EXTRA_LENGTH accepts 1..86400 seconds. */
    private const val MAX_TIMER_SECONDS = 86_400
    private val DURATION_PART = Regex("""(\d+)\s*([a-z]*)""")
    private val TIME = Regex("""^(\d{1,2})(?::(\d{2}))?\s*(am|pm)?$""")

    fun parse(raw: String): ParsedQuery {
        // Before trimming: handoff text is kept exactly as typed.
        raw.trimStart().takeIf { it.startsWith("@") }?.let { return ParsedQuery.Handoff(it.drop(1)) }
        val text = raw.trim()
        val lower = text.lowercase()
        if (lower == "apps") return ParsedQuery.AppsView
        if (text.startsWith("?")) text.drop(1).trim().takeIf { it.isNotEmpty() }?.let { return ParsedQuery.Web(it) }
        if (text.startsWith("=")) text.drop(1).trim().takeIf { it.isNotEmpty() }?.let { return ParsedQuery.Calc(it) }
        val verb = lower.substringBefore(' ')
        val rest = lower.substringAfter(' ', "").trim()
        RESERVED[verb]?.let { return ParsedQuery.Reserved(verb, it) }
        when {
            verb == "deck" -> return ParsedQuery.Deck(rest)
            verb == "pin" -> return ParsedQuery.Pin(rest)
            lower == "unpin" -> return ParsedQuery.Unpin
            lower == "why" -> return ParsedQuery.Why
        }
        phrase(text)?.let { return it }
        when (verb) {
            "timer" -> duration(rest)?.let { return ParsedQuery.Timer(it, text) }
            "alarm" -> time(rest)?.let { (h, m) -> return ParsedQuery.Alarm(h, m, text) }
        }
        return ParsedQuery.FreeText(text)
    }

    /** The M3b phrases (design §5.6): call, text, wake me at, remind me in, timer for. */
    private fun phrase(text: String): ParsedQuery? {
        CALL.matchEntire(text)?.let { return ParsedQuery.Call(it.groupValues[1].trim(), text) }
        TEXT.matchEntire(text)?.let { return ParsedQuery.Text(it.groupValues[1].trim(), text) }
        WAKE.matchEntire(text)?.let { m -> time(m.groupValues[1].trim().lowercase())?.let { (h, min) -> return ParsedQuery.Alarm(h, min, text) } }
        REMIND.matchEntire(text)?.let { m ->
            duration(m.groupValues[1].trim().lowercase())?.let { return ParsedQuery.Timer(it, text, m.groupValues[2].trim().ifEmpty { null }) }
        }
        TIMER_FOR.matchEntire(text)?.let { m -> duration(m.groupValues[1].trim().lowercase())?.let { return ParsedQuery.Timer(it, text) } }
        return null
    }

    /** Seconds for "10m", "1h30m", "90s", "10 min" or a bare "10" (minutes); null when it isn't a duration. */
    private fun duration(text: String): Int? {
        if (text.isEmpty()) return null
        val parts = DURATION_PART.findAll(text).toList()
        if (parts.joinToString("") { it.value }.replace(" ", "") != text.replace(" ", "")) return null
        var total = 0L
        for (p in parts) {
            val n = p.groupValues[1].toLongOrNull() ?: return null
            val unit = when (p.groupValues[2]) {
                "" -> if (parts.size == 1) 60 else return null
                "h", "hr", "hrs", "hour", "hours" -> 3600
                "m", "min", "mins", "minute", "minutes" -> 60
                "s", "sec", "secs", "second", "seconds" -> 1
                else -> return null
            }
            total += n * unit
            if (total > MAX_TIMER_SECONDS) return null
        }
        return total.toInt().takeIf { it > 0 }
    }

    /** (hour, minute) for "6:30", "18:05", "6:30pm", "12am"; null when out of range. */
    private fun time(text: String): Pair<Int, Int>? {
        val m = TIME.matchEntire(text) ?: return null
        var hour = m.groupValues[1].toInt()
        val minute = m.groupValues[2].ifEmpty { "0" }.toInt()
        if (minute > 59) return null
        when (m.groupValues[3]) {
            "am" -> { if (hour !in 1..12) return null; if (hour == 12) hour = 0 }
            "pm" -> { if (hour !in 1..12) return null; if (hour != 12) hour += 12 }
            else -> if (hour > 23) return null
        }
        return hour to minute
    }

    /** The rest of the one hinted verb [raw] is a strict prefix of ("tim" -> "er "), else null. */
    fun hint(raw: String): String? {
        val text = raw.trimStart().lowercase()
        if (text.isEmpty() || text.contains(' ')) return null
        val matches = HINTED.filter { it.trimEnd().startsWith(text) && it.trimEnd() != text }
        return matches.singleOrNull()?.removePrefix(text)
    }
}
