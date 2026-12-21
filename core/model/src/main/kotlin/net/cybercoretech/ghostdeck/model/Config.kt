package net.cybercoretech.ghostdeck.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Shared by tests and the config store. */
val GhostdeckJson: Json = Json {
    classDiscriminator = "type"
    ignoreUnknownKeys = true
    encodeDefaults = true
    prettyPrint = true
}

@Serializable
data class Deck(
    val id: String,
    val name: String,
    val icon: String,
    val accentArgb: Long? = null,
    val layout: Layout,
    /** Automatic triggers (design M4 §5.2): ORed rules of ANDed conditions. Stored in M4a, evaluated from M4b. */
    val rules: List<DeckRule> = emptyList(),
    /** Apps drawn at 40 % opacity in grayscale while this deck is active (parent §7.1). */
    val dimmed: Set<AppKey> = emptySet(),
    /** Apps ranked higher in the Command Bar while this deck is active (parent §7.1). */
    val searchBoost: Set<AppKey> = emptySet(),
)

@Serializable
enum class BadgeStyle { OFF, DOT, NUMERIC }

/** Whether any badge is drawn at all for this style. */
val BadgeStyle.isOn: Boolean get() = this != BadgeStyle.OFF

@Serializable
data class Prefs(
    val iconPack: String? = null,
    /** Legacy M1 flag, migrated into [badgeStyle] once and then written as null. */
    val badges: Boolean? = null,
    val onboardingDone: Boolean = false,
    val themePack: String = "ghostdeck",
    val fineGrid: Boolean = false,
    val swipeMarks: Boolean = true,
    val labsUnlocked: Boolean = false,
    /** Labs: outlines every grid cell on the home screen. */
    val debugGridBounds: Boolean = false,
    /** `system`, `pack` or `spectral` (spec 2b.7), honoured strictly: `system` never applies [iconPack]. */
    val iconStyle: String = "system",
    /** Ghostdeck's own panel, one swipe right of page 1 (spec 6.4). Off by default. */
    val leftPanel: Boolean = false,
    /** Set once the M2 load migration ran (an M1 [iconPack] became `iconStyle = "pack"`), so it never runs again. */
    val iconStyleMigrated: Boolean = false,
    /** How notification badges are drawn; [BadgeStyle.OFF] draws none. */
    val badgeStyle: BadgeStyle = BadgeStyle.OFF,
    /** Command Bar ranking learns from launches, picks and the time of day (design §5.9). Off: plain matching, nothing recorded. */
    val searchLearning: Boolean = true,
    /** Keeps recent searches (never call/text phrases) to show when the bar opens. */
    val searchKeepHistory: Boolean = false,
    /** Contact search; needs READ_CONTACTS, asked only when this is switched on. */
    val searchContacts: Boolean = false,
    /** Better suggestions from Usage Access (special access the user grants in Android's settings). */
    val searchUsageAccess: Boolean = false,
    /** A search pill above the dock that opens the Command Bar. */
    val dockSearchPill: Boolean = false,
    /** Terminal Ghost textures: `on`, `subtle` or `off` (parent §2b.6). */
    val textures: String = "subtle",
    /** The deck chip above home's pages; it shows only when more than one deck exists (design M4 §5.3). */
    val deckChip: Boolean = true,
)

/** M1 had only a badges on/off flag: moves it to the [BadgeStyle.DOT] style it meant, once, and clears the flag. */
fun Prefs.migrateBadgeStyle(): Prefs {
    val legacy = badges ?: return this
    val style = if (badgeStyle == BadgeStyle.OFF && legacy) BadgeStyle.DOT else badgeStyle
    return copy(badgeStyle = style, badges = null)
}

/** M1 had no icon style: a chosen pack simply applied. Keeps that look by moving such configs to the `pack` style, once. */
fun Prefs.migrateIconStyle(): Prefs = when {
    iconStyleMigrated -> this
    iconPack != null && iconStyle == "system" -> copy(iconStyle = "pack", iconStyleMigrated = true)
    else -> copy(iconStyleMigrated = true)
}

@Serializable
data class GhostdeckConfig(
    val schema: Int = 1,
    val decks: List<Deck>,
    val activeDeckId: String,
    val prefs: Prefs = Prefs(),
    /** Smart Groups choices (design §5.10): user choices, so exported with the config. */
    val groups: SmartGroups = SmartGroups(),
)

/** The deck named by [GhostdeckConfig.activeDeckId]; falls back to the first deck so a bad id can never crash home. */
fun GhostdeckConfig.activeDeck(): Deck = decks.firstOrNull { it.id == activeDeckId } ?: decks.first()

/**
 * Why this config can't be used, or null when it can. Checks what decoding can't: at least one deck,
 * an [GhostdeckConfig.activeDeckId] that names one of them, and item ids unique within each deck.
 */
fun GhostdeckConfig.validationError(): String? {
    if (decks.isEmpty()) return "no decks"
    if (decks.none { it.id == activeDeckId }) return "active deck '$activeDeckId' does not exist"
    for (deck in decks) {
        val l = deck.layout
        val top = l.pages.flatMap { p -> p.placed.map { it.item } }
        val dockItems = l.dock.items.filterNotNull()
        if (dockItems.any { it.isWidget }) return "widget in the dock of deck '${deck.id}'"
        for (item in top + dockItems) {
            if (item is FolderItem && item.children.any { it.isWidget }) return "widget inside folder '${item.id}'"
            if (item is FolderItem && item.children.any { it is SmartFolderItem }) return "smart folder inside folder '${item.id}'"
            if (item is StackItem) {
                if (item.members.size < 2) return "stack '${item.id}' has fewer than 2 members"
                if (item.members.any { it !is AppWidgetItem && it !is TileItem }) return "stack '${item.id}' has a non-widget member"
            }
        }
        val ids = (top + dockItems)
            .flatMap {
                when (it) {
                    is FolderItem -> listOf(it) + it.children
                    is StackItem -> listOf(it) + it.members
                    else -> listOf(it)
                }
            }
            .map { it.id }
        val dup = ids.groupingBy { it }.eachCount().entries.firstOrNull { it.value > 1 }
        if (dup != null) return "duplicate item id '${dup.key}' in deck '${deck.id}'"
        val wid = l.allAppWidgetIdList().groupingBy { it }.eachCount().entries.firstOrNull { it.value > 1 }
        if (wid != null) return "duplicate appWidgetId ${wid.key} in deck '${deck.id}'"
    }
    return null
}

private fun Layout.allAppWidgetIdList(): List<Int> =
    pages.flatMap { p -> p.placed.map { it.item } }.flatMap { if (it is StackItem) it.members else listOf(it) }
        .mapNotNull { (it as? AppWidgetItem)?.appWidgetId }

fun GhostdeckConfig.updateActiveLayout(f: (Layout) -> Layout): GhostdeckConfig =
    copy(decks = decks.map { if (it.id == activeDeckId) it.copy(layout = f(it.layout)) else it })
