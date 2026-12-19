package net.cybercoretech.ghostdeck.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupRuleTest {
    private fun app(label: String, pkg: String = "com.example", purpose: String = "other", caps: Set<String> = emptySet()) =
        RuleApp(label, pkg, purpose, caps)

    private fun rule(text: String): GroupRule = GroupRules.parse(text).getOrThrow()
    private fun error(text: String): RuleError =
        (GroupRules.parse(text).exceptionOrNull() as RuleParseException).error

    @Test fun specExamplesParse() {
        val money = rule("purpose=finance OR label~/bank|pay|wallet/i")
        assertTrue(money.matches(app("MyBank")))
        assertFalse(money.matches(app("Maps")))
        val ours = rule("package^=net.cybercoretech")
        assertTrue(ours.matches(app("Nightwatch", "net.cybercoretech.nightwatch")))
        assertFalse(ours.matches(app("Other", "org.cybercoretech")))
    }

    @Test fun andBindsTighterThanOr() {
        // a OR (b AND c)
        val r = rule("label=a OR label=b AND package=x")
        assertTrue(r.matches(app("a", "y")))
        assertFalse(r.matches(app("b", "y")))
        assertTrue(r.matches(app("b", "x")))
    }

    @Test fun notAndParens() {
        val r = rule("NOT (label=a or label=b)")
        assertFalse(r.matches(app("A")))
        assertTrue(r.matches(app("c")))
        assertTrue(rule("not label=a and not label=b").matches(app("c")))
    }

    @Test fun purposeMatchesGroupOrCapability() {
        assertTrue(rule("purpose=social").matches(app("x", purpose = "social")))
        assertTrue(rule("purpose=music").matches(app("x", caps = setOf("music"))))
        assertTrue(rule("capability=music").matches(app("x", caps = setOf("music"))))
        assertFalse(rule("capability=social").matches(app("x", purpose = "social")))
    }

    @Test fun quotedValues() {
        assertTrue(rule("label=\"Le Chat\"").matches(app("le chat")))
        assertFalse(rule("label=\"Le Chat\"").matches(app("Le")))
    }

    @Test fun regexWithoutIFlagIsCaseSensitive() {
        assertFalse(rule("label~/bank/").matches(app("MyBank")))
        assertTrue(rule("label~/Bank/").matches(app("MyBank")))
    }

    @Test fun errorsCarryPosition() {
        assertEquals(RuleError(6, "value expected"), error("label="))
        error("label ~ /x/".replace("/x/", "x"))
        assertEquals("regex only on label or package", error("purpose~/x/").message)
        assertEquals("unknown field 'colour'", error("colour=red").message)
    }

    @Test fun badRegexIsAnErrorNotACrash() {
        assertTrue(error("label~/(/").message.startsWith("bad pattern"))
    }

    @Test fun regexIsCappedAt200Chars() {
        assertEquals("pattern longer than 200", error("label~/" + "a".repeat(201) + "/").message)
        rule("label~/" + "a".repeat(200) + "/")
    }

    @Test fun emptyRuleIsAnError() {
        assertEquals("empty rule", error("   ").message)
    }

    @Test fun trailingJunkIsAnError() {
        assertEquals(RuleError(8, "AND or OR expected"), error("label=a b"))
    }

    @Test fun catastrophicPatternGivesUpQuickly() {
        val r = rule("label~/(.*a){12}$/")
        val start = System.nanoTime()
        assertFalse(r.matches(app("a".repeat(32) + "!")))
        assertTrue("took ${(System.nanoTime() - start) / 1_000_000} ms", System.nanoTime() - start < 1_000_000_000L)
        assertTrue(r.matches(app("a".repeat(12))))
    }
}
