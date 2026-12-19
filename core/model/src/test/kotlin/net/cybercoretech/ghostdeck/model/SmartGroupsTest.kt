package net.cybercoretech.ghostdeck.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartGroupsTest {
    private val signal = AppKey("org.thoughtcrime.securesms", "Main", 0)

    @Test fun pinIntoPurposeGroupLeavesOtherPurposeGroups() {
        val g = SmartGroups().pin("media", signal).pin("social", signal)
        assertTrue(signal in g.overrides.getValue("social").pinned)
        assertFalse(signal in g.overrides["media"]?.pinned.orEmpty())
    }

    @Test fun pinIntoRuleGroupKeepsPurposePin() {
        val g = SmartGroups().addRule("Mine", "package^=org.", "r1").pin("social", signal).pin("r1", signal)
        assertTrue(signal in g.overrides.getValue("social").pinned)
        assertTrue(signal in g.overrides.getValue("r1").pinned)
    }

    @Test fun excludeDropsAPin() {
        val g = SmartGroups().pin("social", signal).exclude("social", signal)
        assertFalse(signal in g.overrides.getValue("social").pinned)
        assertTrue(signal in g.overrides.getValue("social").excluded)
    }

    @Test fun pinClearsAnExclude() {
        val g = SmartGroups().exclude("social", signal).pin("social", signal)
        assertFalse(signal in g.overrides.getValue("social").excluded)
        assertTrue(signal in g.overrides.getValue("social").pinned)
    }

    @Test fun renameBlankRestoresDefault() {
        val g = SmartGroups().rename("social", "Chat")
        assertEquals("Chat", g.overrides.getValue("social").name)
        assertNull(g.rename("social", "  ").overrides.getValue("social").name)
    }

    @Test fun moveWritesTheFullOrderAndClampsAtTheEnds() {
        val ids = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), SmartGroups().move("b", -1, ids).order)
        assertEquals(listOf("a", "b", "c"), SmartGroups().move("a", -1, ids).order)
        assertEquals(listOf("a", "b", "c"), SmartGroups().move("c", 5, ids).order)
        assertEquals(listOf("b", "c", "a"), SmartGroups().move("a", 5, ids).order)
    }

    @Test fun removeRuleDropsItsOverrideAndOrder() {
        val g = SmartGroups().addRule("Mine", "package^=org.", "r1").rename("r1", "M").move("r1", -1, listOf("social", "r1"))
        val gone = g.removeRule("r1")
        assertTrue(gone.rules.isEmpty())
        assertFalse("r1" in gone.overrides)
        assertFalse("r1" in gone.order)
    }

    @Test fun updateRuleChangesNameAndRule() {
        val g = SmartGroups().addRule("Mine", "package^=org.", "r1").updateRule("r1", "Yours", "label=x")
        assertEquals(RuleGroup("r1", "Yours", "label=x"), g.rules.single())
    }
}
