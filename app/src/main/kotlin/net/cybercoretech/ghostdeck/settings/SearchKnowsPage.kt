package net.cybercoretech.ghostdeck.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import java.util.Locale
import net.cybercoretech.ghostdeck.model.Correction
import net.cybercoretech.ghostdeck.model.Prefs
import net.cybercoretech.ghostdeck.search.DayPart
import net.cybercoretech.ghostdeck.search.SearchKnowledge
import net.cybercoretech.ghostdeck.ui.components.GhostButton

/** "Search & suggestions" (design §5.9): the one settings section M3 adds. */
@Composable
internal fun SearchSection(
    prefs: Prefs,
    contactsGranted: Boolean,
    usageAccessGranted: Boolean,
    onPrefs: ((Prefs) -> Prefs) -> Unit,
    onRequestContacts: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    onClearSearchHistory: () -> Unit,
    onKnows: () -> Unit,
) {
    SectionTitle("Search & suggestions")
    ToggleRow("Learning", "Rank results by what you open and when. Off: plain matching, nothing recorded.", prefs.searchLearning, "setting-search-learning") {
        onPrefs { p -> p.copy(searchLearning = it) }
    }
    ToggleRow(
        "Keep search history", "Show your last few searches when the bar opens. Searches for people are never kept.",
        prefs.searchKeepHistory, "setting-search-history",
    ) { on ->
        onPrefs { it.copy(searchKeepHistory = on) }
        if (!on) onClearSearchHistory()
    }
    GhostButton("Clear search history", onClearSearchHistory, tag = "search-clear-history")
    ToggleRow(
        "Search contacts", "Find people for call and text. To take the permission back, use Android's app settings.",
        prefs.searchContacts, "setting-search-contacts",
    ) { on ->
        when {
            !on -> onPrefs { it.copy(searchContacts = false) }
            contactsGranted -> onPrefs { it.copy(searchContacts = true) }
            // The pref is set when the permission comes back granted (MainActivity).
            else -> onRequestContacts()
        }
    }
    val usageSubtitle = if (prefs.searchUsageAccess && !usageAccessGranted) "Not allowed yet: tap to open Usage Access."
    else "Lets Ghostdeck see which days you used each app, including apps opened outside Ghostdeck. Read on the phone only, at most every 15 minutes."
    ToggleRow("Better suggestions (Usage Access)", usageSubtitle, prefs.searchUsageAccess, "setting-search-usage") { on ->
        if (prefs.searchUsageAccess && !usageAccessGranted) {
            // Already on but not granted: the tap is the way back to the system screen, as the subtitle says,
            // and must not switch it off (a tap on an on switch reports off).
            onOpenUsageAccess()
            return@ToggleRow
        }
        onPrefs { it.copy(searchUsageAccess = on) }
        if (on && !usageAccessGranted) onOpenUsageAccess()
    }
    ToggleRow("Search pill in the dock", "A search box above the dock that opens the Command Bar.", prefs.dockSearchPill, "setting-dock-pill") {
        onPrefs { p -> p.copy(dockSearchPill = it) }
    }
    NavRow("What Ghostdeck knows → Search", "search-knows", onKnows)
}

private fun DayPart.title(): String = when (this) {
    DayPart.MORNING -> "Mornings"
    DayPart.AFTERNOON -> "Afternoons"
    DayPart.EVENING -> "Evenings"
    DayPart.NIGHT -> "Nights"
}

/** What Ghostdeck knows → Search (design §5.9, parent §11a.3): every learned thing, readable, removable, resettable. */
@Composable
internal fun SearchKnowsPage(
    knowledge: SearchKnowledge?,
    onRemoveCorrection: (Correction) -> Unit,
    onForgetSearch: () -> Unit,
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    val k = knowledge
    if (k == null) {
        Muted("Nothing learned yet.")
    } else {
        SectionTitle("By time of day")
        val parts = DayPart.entries.filter { k.byDayPart[it].orEmpty().isNotEmpty() }
        if (parts.isEmpty()) Muted("No launches recorded yet.")
        parts.forEach { part -> BodyText("${part.title()}: " + k.byDayPart.getValue(part).joinToString(", ") { it.label }) }

        SectionTitle("Most used lately")
        if (k.frecent.isEmpty()) Muted("No launches recorded yet.")
        k.frecent.forEach { BodyText("${it.label} · ${"%.1f".format(Locale.ROOT, it.value)}") }

        SectionTitle("Learned corrections")
        if (k.corrections.isEmpty()) Muted("None. When you pick something below the top result, Ghostdeck remembers it for that search.")
        k.corrections.forEachIndexed { i, c ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val name = k.targetLabels[c.target] ?: c.target.substringAfter(':').substringBefore('/')
                BodyText("\"${c.query}\" → $name", Modifier.weight(1f))
                GhostButton("Remove", { onRemoveCorrection(c) }, tag = "remove-correction-$i", contentDescription = "Remove the correction for ${c.query}")
            }
        }

        SectionTitle("Recent searches")
        if (k.queries.isEmpty()) Muted("None kept. Turn on Keep search history to keep them.")
        k.queries.forEach { BodyText(it) }

        if (k.usagePackages > 0) {
            SectionTitle("Usage Access")
            BodyText("Usage Access data for ${k.usagePackages} apps (days used only).")
        }
    }
    SectionTitle("Reset")
    Muted("Erases everything search has learned on this phone: launches, corrections, kept searches and Usage Access data.")
    GhostButton(if (confirming) "Tap again to erase everything" else "Reset", {
        if (confirming) { confirming = false; onForgetSearch() } else confirming = true
    }, tag = "search-reset")
}
