package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.AppSignal
import net.cybercoretech.ghostdeck.model.SearchSignals
import net.cybercoretech.ghostdeck.model.SmartGroups
import net.cybercoretech.ghostdeck.model.UsageSignal
import net.cybercoretech.ghostdeck.model.addRule
import net.cybercoretech.ghostdeck.model.exclude
import net.cybercoretech.ghostdeck.model.move
import net.cybercoretech.ghostdeck.model.pin
import net.cybercoretech.ghostdeck.model.rename
import net.cybercoretech.ghostdeck.model.signalKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

class GrouperTest {
    private val zone: ZoneId = ZoneId.of("UTC")
    private val today: LocalDate = LocalDate.of(2026, 12, 18)
    private val now = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private fun dayMillis(daysAgo: Long) = today.minusDays(daysAgo).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()

    private fun entry(label: String, pkg: String = "com.${label.lowercase().replace(" ", "")}") =
        AppEntry(AppKey(pkg, "Main", 0), label, ProfileKind.PERSONAL)

    private val signal = entry("Signal")
    private val maps = entry("Maps")
    private val chess = entry("Chess")
    private val notes = entry("Notes")
    private val apps = listOf(signal, maps, chess, notes)
    private val caps = mapOf(
        signal.key to setOf("messaging", "social"),
        maps.key to setOf("maps", "browser"),
        chess.key to setOf("games", "social"),
    )

    private fun group(
        choices: SmartGroups = SmartGroups(),
        signals: SearchSignals = SearchSignals(),
        usageAccess: Boolean = false,
        list: List<AppEntry> = apps,
        capabilities: Map<AppKey, Set<String>> = caps,
    ) = Grouper.group(list, capabilities, choices, signals, usageAccess, now, zone)

    private fun List<AppGroup>.named(id: String) = first { it.id == id }
    private fun List<AppGroup>.labels(id: String) = firstOrNull { it.id == id }?.members?.map { it.entry.label }

    @Test fun purposeFollowsCapabilityOrder() {
        assertEquals("games", Grouper.purposeOf(setOf("games", "social")))
        assertEquals("maps", Grouper.purposeOf(setOf("maps", "browser")))
        assertEquals("social", Grouper.purposeOf(setOf("messaging")))
        assertEquals("media", Grouper.purposeOf(setOf("camera")))
        assertEquals("work", Grouper.purposeOf(setOf("pdf")))
        assertEquals("tools", Grouper.purposeOf(setOf("store")))
        assertEquals("other", Grouper.purposeOf(emptySet()))
    }

    @Test fun browserBeatsPlayCommunicationCategory() {
        // Play files browsers under "Communication", which Android reports as CATEGORY_SOCIAL.
        assertEquals("tools", Grouper.purposeOf(setOf("social", "browser")))
        assertEquals("tools", Grouper.purposeOf(setOf("social", "browser", "pdf")))
        assertEquals("social", Grouper.purposeOf(setOf("social")))
    }

    @Test fun everyAppIsInExactlyOnePurposeGroup() {
        val rnd = Random(7)
        val all = listOf("games", "maps", "social", "music", "pdf", "clock", "browser", "camera")
        val many = (1..50).map { entry("App $it", "p.a$it") }
        val c = many.associate { it.key to all.shuffled(rnd).take(rnd.nextInt(0, 3)).toSet() }
        val groups = group(list = many, capabilities = c).filter { it.kind == GroupKind.PURPOSE }
        many.forEach { e -> assertEquals(e.label, 1, groups.count { g -> g.members.any { it.entry == e } }) }
    }

    @Test fun pinBeatsInference() {
        val g = group(SmartGroups().pin("work", signal.key))
        assertFalse(g.labels("social").orEmpty().contains("Signal"))
        val member = g.named("work").members.single { it.entry == signal }
        assertFalse(member.auto)
        assertTrue(g.named("games").members.single().auto)
    }

    @Test fun excludeSendsToOther() {
        val g = group(SmartGroups().exclude("social", signal.key))
        assertNull(g.labels("social"))
        assertEquals(listOf("Notes", "Signal"), g.labels("other"))
    }

    @Test fun ruleGroupsAddWithoutRemoving() {
        val g = group(SmartGroups().addRule("Mine", "label~/^[cs]/i", "r1"))
        assertEquals(listOf("Chess", "Signal"), g.labels("r1"))
        assertEquals(listOf("Signal"), g.labels("social"))
        assertEquals(GroupKind.RULE, g.named("r1").kind)
    }

    @Test fun pinnedAndExcludedInRuleGroups() {
        val g = group(SmartGroups().addRule("Mine", "label=Chess", "r1").pin("r1", notes.key).exclude("r1", chess.key))
        assertEquals(listOf("Notes"), g.labels("r1"))
        assertFalse(g.named("r1").members.single().auto)
    }

    @Test fun brokenRuleIsAnEmptyGroupWithItsError() {
        val g = group(SmartGroups().addRule("Bad", "label~/(/", "r1"))
        assertTrue(g.named("r1").members.isEmpty())
        assertNotNull(g.named("r1").error)
    }

    @Test fun renamedGroupUsesTheNewName() {
        assertEquals("Chat", group(SmartGroups().rename("social", "Chat")).named("social").name)
        assertEquals("Social", group().named("social").name)
    }

    @Test fun userOrderComesFirst() {
        val choices = SmartGroups().addRule("Mine", "label=Notes", "r1").move("games", -10, listOf("r1", "social", "games"))
        val ids = group(choices).filter { it.kind != GroupKind.USAGE }.map { it.id }
        assertEquals(listOf("games", "r1", "social", "maps", "other"), ids)
    }

    @Test fun usageThresholds() {
        fun usageOf(vararg daysAgo: Long): String {
            val s = SearchSignals(apps = mapOf(signalKey(signal.key) to AppSignal(daysAgo.map(::dayMillis))))
            return group(signals = s).filter { it.kind == GroupKind.USAGE }.first { g -> g.members.any { it.entry == signal } }.id
        }
        assertEquals("daily", usageOf(*(0L until 14L).toList().toLongArray()))
        assertEquals("weekly", usageOf(*(0L until 13L).toList().toLongArray()))
        assertEquals("weekly", usageOf(1, 5, 9, 27))
        assertEquals("rarely", usageOf(1, 5, 9))
        assertEquals("rarely", usageOf(59))
        assertEquals("never", usageOf(61))
        assertEquals("never", usageOf())
    }

    @Test fun usageAccessDaysCountOnlyWhenOn() {
        val s = SearchSignals(usage = mapOf(signal.key.packageName to UsageSignal((0L until 20L).map(::dayMillis))))
        fun usageOf(on: Boolean) = group(signals = s, usageAccess = on)
            .filter { it.kind == GroupKind.USAGE }.first { g -> g.members.any { it.entry == signal } }.id
        assertEquals("daily", usageOf(true))
        assertEquals("never", usageOf(false))
    }

    @Test fun onlyAppsPassedInAppear() {
        val ghost = AppKey("gone.app", "Main", 0)
        val g = group(SmartGroups().pin("work", ghost))
        assertTrue(g.none { grp -> grp.members.any { it.entry.key == ghost } })
    }

    @Test fun emptyPurposeGroupsAreDropped() {
        val ids = group().map { it.id }
        assertFalse("media" in ids)
        assertFalse("tools" in ids)
        assertTrue(group(SmartGroups().addRule("Empty", "label=zzz", "r1")).any { it.id == "r1" })
    }

    @Test fun membersSortAccentAndCaseBlind() {
        val list = listOf(entry("zeta", "p.z"), entry("Émile", "p.e"), entry("alpha", "p.a"))
        assertEquals(listOf("alpha", "Émile", "zeta"), group(list = list, capabilities = emptyMap()).labels("other"))
    }

    @Test fun groupingIsFastEnough() {
        val many = (1..600).map { entry("App $it", "p.a$it") }
        val c = many.associate { it.key to setOf("social") }
        val choices = (1..5).fold(SmartGroups()) { acc, i -> acc.addRule("R$i", "label~/$i/ OR package^=p.a1", "r$i") }
        repeat(5) { group(choices, list = many, capabilities = c) }
        val start = System.nanoTime()
        repeat(20) { group(choices, list = many, capabilities = c) }
        val avgMs = (System.nanoTime() - start) / 20 / 1_000_000.0
        assertTrue("avg $avgMs ms", avgMs < 50)
    }
}
