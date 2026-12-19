package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.Handoff
import net.cybercoretech.ghostdeck.model.OpenApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HandoffTest {
    private fun app(label: String, pkg: String) = AppEntry(AppKey(pkg, "Main", 0), label, ProfileKind.PERSONAL)
    private val claude = app("Claude", "com.anthropic.claude")
    private val chatgpt = app("ChatGPT", "com.openai.chatgpt")
    private val leChat = app("Le Chat", "ai.mistral.chat")
    private val notes = app("Notes", "org.notes")

    private fun target(e: AppEntry, processText: Boolean = false) =
        HandoffTarget(e, processText, HandoffAliases.KNOWN[e.key.packageName].orEmpty())

    private val engine = SearchEngine().apply {
        index(
            apps = listOf(claude, chatgpt, leChat, notes),
            shortcuts = emptyList(),
            handoffTargets = listOf(target(claude, processText = true), target(chatgpt), target(leChat)),
        )
    }
    private fun search(q: String) = engine.search(q, SearchContext(nowMillis = 0))

    @Test fun atClaudeMakesOneRow() {
        val rows = search("@claude what's up")
        assertEquals(1, rows.size)
        assertEquals("Ask Claude", rows[0].title)
        assertEquals("what's up", rows[0].subtitle)
        assertEquals(ResultKind.HANDOFF, rows[0].kind)
        assertEquals(Handoff("com.anthropic.claude", "what's up", processText = true), rows[0].action)
    }

    @Test fun aliasGptFindsChatGpt() {
        assertEquals(Handoff("com.openai.chatgpt", "hi", processText = false), search("@gpt hi").single().action)
        assertEquals("Ask ChatGPT", search("@ChatGPT hi").single().title)
    }

    @Test fun multiWordLabel() {
        assertEquals(Handoff("ai.mistral.chat", "hi", false), search("@le chat hi").single().action)
        assertEquals(Handoff("ai.mistral.chat", "hi", false), search("@lechat hi").single().action)
    }

    @Test fun prefixTarget() {
        assertEquals("Ask Claude", search("@cla hi").single().title)
    }

    @Test fun handoffKeepsTextExactly() {
        val text = "line1\n  line2 🚀"
        assertEquals(Handoff("com.anthropic.claude", text, true), search("@claude $text").single().action)
        val long = "x".repeat(4_990) + " end."
        assertEquals(long, (search("@claude $long").single().action as Handoff).text)
    }

    @Test fun bareAtListsTargets() {
        val rows = search("@")
        assertEquals(listOf("Ask ChatGPT", "Ask Claude", "Ask Le Chat"), rows.map { it.title })
        assertTrue(rows.all { it.action is OpenApp && it.kind == ResultKind.HANDOFF })
    }

    @Test fun emptyTextOpensTheApp() {
        val row = search("@claude").single()
        assertEquals(OpenApp(claude.key), row.action)
        assertEquals("type your message", row.subtitle)
    }

    @Test fun unknownTargetFallsBackToNoRows() {
        assertTrue(search("@zzz hi").isEmpty())
    }

    @Test fun targetsOnlyFromIndex() {
        // Notes was indexed as an app but is not a handoff target.
        assertTrue(search("@notes hi").isEmpty())
    }

    @Test fun whyThisSaysNothingLeavesUntilTap() {
        val lines = whyLines(search("@claude hi").single())
        assertTrue(lines.toString(), lines.first() == "Handoff: sends this text to Claude; nothing leaves until you tap")
    }
}
