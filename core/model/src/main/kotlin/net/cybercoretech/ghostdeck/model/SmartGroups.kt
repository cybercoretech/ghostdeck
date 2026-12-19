package net.cybercoretech.ghostdeck.model

import kotlinx.serialization.Serializable

/**
 * The user's Smart Groups choices (design §5.10): rule groups, overrides and order. They are choices, so they live in
 * the config and are exported, unlike learned signals. An override always beats inference (parent §8.5a).
 */
@Serializable
data class SmartGroups(
    val rules: List<RuleGroup> = emptyList(),
    /** Keyed by group id: a [PurposeGroups.IDS] id or a [RuleGroup.id]. */
    val overrides: Map<String, GroupOverride> = emptyMap(),
    /** User order of group ids; ids not listed follow in the default order. */
    val order: List<String> = emptyList(),
)

@Serializable
data class RuleGroup(val id: String, val name: String, val rule: String)

@Serializable
data class GroupOverride(val name: String? = null, val pinned: Set<AppKey> = emptySet(), val excluded: Set<AppKey> = emptySet())

/** The exclusive purpose groups: each visible app sits in exactly one. */
object PurposeGroups {
    val IDS: List<String> = listOf("social", "media", "games", "maps", "work", "tools", "other")
}

private fun SmartGroups.edit(groupId: String, f: (GroupOverride) -> GroupOverride): SmartGroups =
    copy(overrides = overrides + (groupId to f(overrides[groupId] ?: GroupOverride())))

/** Pins [app] into [groupId]. A purpose-group pin moves the app: it leaves every other purpose group's pins. */
fun SmartGroups.pin(groupId: String, app: AppKey): SmartGroups {
    val cleared = if (groupId in PurposeGroups.IDS) {
        copy(overrides = overrides.mapValues { (id, o) -> if (id in PurposeGroups.IDS && id != groupId) o.copy(pinned = o.pinned - app) else o })
    } else this
    return cleared.edit(groupId) { it.copy(pinned = it.pinned + app, excluded = it.excluded - app) }
}

fun SmartGroups.exclude(groupId: String, app: AppKey): SmartGroups =
    edit(groupId) { it.copy(pinned = it.pinned - app, excluded = it.excluded + app) }

/** A blank [name] goes back to the default name. */
fun SmartGroups.rename(groupId: String, name: String?): SmartGroups =
    edit(groupId) { it.copy(name = name?.trim()?.takeIf { n -> n.isNotEmpty() }) }

/** Moves [groupId] by [by] places within [allIds] (the groups as shown), clamped, and writes the full order. */
fun SmartGroups.move(groupId: String, by: Int, allIds: List<String>): SmartGroups {
    val list = allIds.toMutableList()
    val from = list.indexOf(groupId)
    if (from < 0) return this
    list.removeAt(from)
    list.add((from + by).coerceIn(0, list.size), groupId)
    return copy(order = list)
}

fun SmartGroups.addRule(name: String, rule: String, id: String): SmartGroups = copy(rules = rules + RuleGroup(id, name, rule))

fun SmartGroups.updateRule(id: String, name: String, rule: String): SmartGroups =
    copy(rules = rules.map { if (it.id == id) RuleGroup(id, name, rule) else it })

fun SmartGroups.removeRule(id: String): SmartGroups =
    copy(rules = rules.filterNot { it.id == id }, overrides = overrides - id, order = order - id)
