package net.cybercoretech.ghostdeck.home

import net.cybercoretech.ghostdeck.model.HOME_DECK_ID
import net.cybercoretech.ghostdeck.model.DeckPin
import net.cybercoretech.ghostdeck.model.DeckSwitch
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.Prefs
import net.cybercoretech.ghostdeck.model.SmartGroups

/** [apps] holds every known entry, including those of unavailable profiles (kept for their labels). */
data class HomeUiState(
    val layout: Layout,
    val apps: Map<AppKey, AppEntry>,
    val unavailableUsers: Set<Long>,
    val currentPage: Int = 0,
    val editing: Boolean = false,
    val badges: Map<String, Int> = emptyMap(),
    val loadIssue: String? = null,
    val prefs: Prefs = Prefs(),
    /** False until the config has been read, so first-run screens do not flash before the saved prefs arrive. */
    val loaded: Boolean = false,
    /** Kind of every profile a catalog snapshot has arrived for. A user missing here has not been read yet. */
    val profiles: Map<Long, ProfileKind> = emptyMap(),
    /** Smart Groups choices from the config (design §5.10). */
    val groups: SmartGroups = SmartGroups(),
    /** Context Decks (M4a), in priority order, Home last. */
    val decks: List<DeckSummary> = emptyList(),
    val activeDeckId: String = HOME_DECK_ID,
    /** Why the active deck is active, in the words the deck sheet shows. */
    val deckReason: String = "Home is the default",
    /** Newest first, at most 50. */
    val deckHistory: List<DeckSwitch> = emptyList(),
    val pinned: DeckPin? = null,
    /** The active deck's dimmed and boosted apps. */
    val dimmed: Set<AppKey> = emptySet(),
    val boosted: Set<AppKey> = emptySet(),
    /** Said once by TalkBack after a switch ("Car deck. Picked by you."), then cleared with [HomeViewModel.announced]. */
    val announcement: String? = null,
)

/** A deck as home's chip, sheet and switcher show it. [icon] is the glyph. */
data class DeckSummary(val id: String, val name: String, val icon: String, val accentArgb: Long?, val hasRules: Boolean)
