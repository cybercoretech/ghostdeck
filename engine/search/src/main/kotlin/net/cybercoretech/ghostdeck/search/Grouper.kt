package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.PurposeGroups
import net.cybercoretech.ghostdeck.model.SearchSignals
import net.cybercoretech.ghostdeck.model.SmartGroups
import net.cybercoretech.ghostdeck.model.signalKey
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class GroupKind { RULE, PURPOSE, USAGE }

/** [auto] is true when membership was inferred, false when the user pinned the app there. */
data class GroupMember(val entry: AppEntry, val auto: Boolean)

/** One Smart Group as shown; [error] is set for a rule group whose rule doesn't parse (it then has no members). */
data class AppGroup(val id: String, val name: String, val kind: GroupKind, val members: List<GroupMember>, val error: RuleError? = null)

/**
 * Smart Groups (parent spec §8.5a, design §5.10). Purpose groups are exclusive, rule groups add, usage groups describe
 * how often an app was used. Runs on package or signal changes, never per keystroke.
 */
object Grouper {
    const val USAGE_WINDOW_DAYS = 60
    private const val RECENT_DAYS = 28
    private const val DAILY_MIN = 14
    private const val WEEKLY_MIN = 4

    /** Most specific first: the first group whose capabilities an app has wins. */
    private val PURPOSE_ORDER: List<Pair<String, Set<String>>> = listOf(
        "games" to setOf("games"),
        "maps" to setOf("maps"),
        // Before Social: Play files browsers under "Communication", which Android reports as CATEGORY_SOCIAL.
        "tools" to setOf("browser"),
        "social" to setOf("social", "messaging", "email", "phone", "contacts"),
        "media" to setOf("music", "video", "gallery", "camera", "video_capture", "news"),
        "work" to setOf("calendar", "productivity", "pdf"),
        "tools" to setOf("calculator", "clock", "settings", "browser", "store"),
    )

    private val DEFAULT_NAMES = mapOf(
        "social" to "Social", "media" to "Media", "games" to "Games", "maps" to "Navigation", "work" to "Work",
        "tools" to "Tools", "other" to "Other", "daily" to "Daily", "weekly" to "Weekly", "rarely" to "Rarely", "never" to "Never",
    )

    private val USAGE_IDS = listOf("daily", "weekly", "rarely", "never")

    /** "Social" for "social": the name a purpose or usage group has until the user renames it. */
    fun defaultName(id: String): String = DEFAULT_NAMES[id] ?: id

    fun purposeOf(capabilities: Set<String>): String =
        PURPOSE_ORDER.firstOrNull { (_, caps) -> capabilities.any { it in caps } }?.first ?: "other"

    fun group(
        apps: List<AppEntry>,
        capabilities: Map<AppKey, Set<String>>,
        choices: SmartGroups,
        signals: SearchSignals,
        usageAccess: Boolean,
        now: Long,
        zone: ZoneId,
    ): List<AppGroup> {
        val sorted = apps.sortedBy { sortKey(it.label) }
        val overrides = choices.overrides
        fun nameOf(id: String, fallback: String) = overrides[id]?.name ?: fallback

        // Purpose: a pin wins (first purpose group in default order that pins it), else inference unless excluded.
        val inferred = sorted.associate { it.key to purposeOf(capabilities[it.key].orEmpty()) }
        val purposeMembers = PurposeGroups.IDS.associateWith { mutableListOf<GroupMember>() }
        for (e in sorted) {
            val pinnedIn = PurposeGroups.IDS.firstOrNull { e.key in overrides[it]?.pinned.orEmpty() }
            when {
                pinnedIn != null -> purposeMembers.getValue(pinnedIn) += GroupMember(e, auto = false)
                e.key in overrides[inferred.getValue(e.key)]?.excluded.orEmpty() -> purposeMembers.getValue("other") += GroupMember(e, auto = true)
                else -> purposeMembers.getValue(inferred.getValue(e.key)) += GroupMember(e, auto = true)
            }
        }
        val purposeGroups = PurposeGroups.IDS.mapNotNull { id ->
            purposeMembers.getValue(id).takeIf { it.isNotEmpty() }?.let { AppGroup(id, nameOf(id, DEFAULT_NAMES.getValue(id)), GroupKind.PURPOSE, it) }
        }

        val ruleGroups = choices.rules.map { rg ->
            val o = overrides[rg.id]
            GroupRules.parse(rg.rule).fold(
                onSuccess = { rule ->
                    val members = sorted.mapNotNull { e ->
                        when {
                            e.key in o?.pinned.orEmpty() -> GroupMember(e, auto = false)
                            e.key in o?.excluded.orEmpty() -> null
                            rule.matches(RuleApp(e.label, e.key.packageName, inferred.getValue(e.key), capabilities[e.key].orEmpty())) ->
                                GroupMember(e, auto = true)
                            else -> null
                        }
                    }
                    AppGroup(rg.id, nameOf(rg.id, rg.name), GroupKind.RULE, members)
                },
                onFailure = { err ->
                    val error = (err as? RuleParseException)?.error ?: RuleError(0, err.message.orEmpty())
                    AppGroup(rg.id, nameOf(rg.id, rg.name), GroupKind.RULE, emptyList(), error)
                },
            )
        }

        val defaultOrder = ruleGroups + purposeGroups
        val byId = defaultOrder.associateBy { it.id }
        val ordered = choices.order.mapNotNull { byId[it] } + defaultOrder.filter { it.id !in choices.order }

        return ordered + usageGroups(sorted, signals, usageAccess, now, zone)
    }

    private fun usageGroups(apps: List<AppEntry>, signals: SearchSignals, usageAccess: Boolean, now: Long, zone: ZoneId): List<AppGroup> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val recentFrom = today.minusDays(RECENT_DAYS - 1L)
        val windowFrom = today.minusDays(USAGE_WINDOW_DAYS - 1L)
        fun day(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val buckets = USAGE_IDS.associateWith { mutableListOf<GroupMember>() }
        for (e in apps) {
            val launches = signals.apps[signalKey(e.key)]?.launches.orEmpty()
            val access = if (usageAccess) signals.usage[e.key.packageName]?.days.orEmpty() else emptyList()
            val days = (launches + access).map(::day).filter { !it.isBefore(windowFrom) && !it.isAfter(today) }.toSet()
            val recent = days.count { !it.isBefore(recentFrom) }
            val id = when {
                recent >= DAILY_MIN -> "daily"
                recent >= WEEKLY_MIN -> "weekly"
                days.isNotEmpty() -> "rarely"
                else -> "never"
            }
            buckets.getValue(id) += GroupMember(e, auto = true)
        }
        return USAGE_IDS.mapNotNull { id ->
            buckets.getValue(id).takeIf { it.isNotEmpty() }?.let { AppGroup(id, DEFAULT_NAMES.getValue(id), GroupKind.USAGE, it) }
        }
    }

    /** Accent- and case-blind, so "Émile" sorts with the e's, as the A-Z view files it. */
    private fun sortKey(label: String): String =
        Normalizer.normalize(label, Normalizer.Form.NFD).filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }.lowercase()
}
