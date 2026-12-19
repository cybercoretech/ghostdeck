package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.model.Handoff
import net.cybercoretech.ghostdeck.model.OpenApp

/**
 * An installed app that accepts shared text (AI Handoff, Layer 0, design §5.6). [processText] is true when it also
 * handles ACTION_PROCESS_TEXT, which Ghostdeck then prefers. [aliases] are extra names to type after `@`.
 */
data class HandoffTarget(val app: AppEntry, val processText: Boolean, val aliases: List<String> = emptyList())

/** Short names for AI apps whose package names were checked on a real device (plan call 5). */
object HandoffAliases {
    val KNOWN: Map<String, List<String>> = mapOf(
        "com.anthropic.claude" to listOf("claude"),
        "com.openai.chatgpt" to listOf("chatgpt", "gpt"),
        "com.google.android.apps.bard" to listOf("gemini"),
    )
}

internal class IndexedTarget(val target: HandoffTarget) {
    /** Normalised names: the aliases, the label, and the label without spaces ("lechat"). */
    val keys: Set<String> = buildSet {
        target.aliases.forEach { add(normalize(it)) }
        val label = normalize(target.app.label)
        add(label)
        add(label.replace(" ", ""))
    }
}

private val WORD = Regex("""\S+""")
private const val MAX_TARGET_WORDS = 3

/**
 * Rows for `@<target> <text>` ([rest] is everything after the `@`). The target is the longest run of 1–3 words that
 * names a target exactly (with or without spaces), else the targets the first word starts. The text is kept exactly,
 * apart from the whitespace around it. A bare `@` lists every target.
 */
internal fun handoffRows(rest: String, targets: List<IndexedTarget>): List<SearchResult> {
    val words = WORD.findAll(rest).take(MAX_TARGET_WORDS).toList()
    if (words.isEmpty()) return targets.sortedBy { normalize(it.target.app.label) }.map { row(it, "") }
    for (n in words.size downTo 1) {
        val typed = normalize(rest.substring(words[0].range.first, words[n - 1].range.last + 1))
        val hits = targets.filter { typed in it.keys || typed.replace(" ", "") in it.keys }
        if (hits.isNotEmpty()) {
            val text = rest.substring(words[n - 1].range.last + 1).trim()
            return hits.sortedBy { normalize(it.target.app.label) }.map { row(it, text) }
        }
    }
    val first = normalize(words[0].value)
    val text = rest.substring(words[0].range.last + 1).trim()
    return targets.filter { t -> t.keys.any { it.startsWith(first) } }.sortedBy { normalize(it.target.app.label) }.map { row(it, text) }
}

private fun row(t: IndexedTarget, text: String): SearchResult {
    val app = t.target.app
    val pkg = app.key.packageName
    return SearchResult(
        id = "handoff:$pkg",
        title = "Ask ${app.label}",
        subtitle = text.ifEmpty { "type your message" },
        kind = ResultKind.HANDOFF,
        action = if (text.isEmpty()) OpenApp(app.key) else Handoff(pkg, text, t.target.processText),
        app = app,
        score = 1.0,
        reasons = listOf(
            if (text.isEmpty()) Reason("handoff", "opens ${app.label} so you can type", 1.0)
            else Reason("handoff", "sends this text to ${app.label}; nothing leaves until you tap", 1.0),
        ),
    )
}
