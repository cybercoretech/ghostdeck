package net.cybercoretech.ghostdeck.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The fallback deck: always last in priority, no rules, never deleted (design M4 §5.2). */
const val HOME_DECK_ID = "home"

/** A deck rule: every condition must hold (parent §7.2). A deck's rules are ORed. */
@Serializable
data class DeckRule(val conditions: List<Condition>)

/** One trigger condition. A null field is a template blank the user has yet to fill. */
@Serializable
sealed interface Condition

/** Minutes after midnight; [endMin] < [startMin] crosses midnight. [days]: 1 = Monday … 7 = Sunday, the start day. */
@Serializable @SerialName("time")
data class TimeWindow(val startMin: Int, val endMin: Int, val days: Set<Int>) : Condition

@Serializable @SerialName("wifi")
data class WifiSsid(val ssid: String?) : Condition

@Serializable @SerialName("bluetooth")
data class BluetoothDevice(val address: String?, val name: String?) : Condition

@Serializable @SerialName("charging")
data object Charging : Condition

@Serializable @SerialName("headphones")
data object Headphones : Condition

/** When a pin ends (parent §7.3). */
@Serializable
sealed interface PinUntil

@Serializable @SerialName("at")
data class PinAt(val millis: Long) : PinUntil

/** Ends when the set of decks with a matching rule differs from [matchingAtPin]. A manual switch is this pin. */
@Serializable @SerialName("nextChange")
data class PinNextChange(val matchingAtPin: Set<String>) : PinUntil

@Serializable @SerialName("forever")
data object PinForever : PinUntil

@Serializable
data class DeckPin(val deckId: String, val until: PinUntil, val sinceMillis: Long)

/** One applied switch, for the deck sheet's history. */
@Serializable
data class DeckSwitch(val atMillis: Long, val fromId: String, val toId: String, val reason: String)

/** App-private deck state (`deck-state.json`): never in the config or its export. */
@Serializable
data class DeckState(val pin: DeckPin? = null, val history: List<DeckSwitch> = emptyList())

/** The deck's emoji; configs from before M4 stored the word "home". */
fun Deck.iconGlyph(): String = if (icon == "home") "🏠" else icon

private fun List<Deck>.homeLast(): List<Deck> = filter { it.id != HOME_DECK_ID } + filter { it.id == HOME_DECK_ID }

fun GhostdeckConfig.addDeck(deck: Deck): GhostdeckConfig = copy(decks = (decks + deck).homeLast())

fun GhostdeckConfig.updateDeck(id: String, f: (Deck) -> Deck): GhostdeckConfig =
    copy(decks = decks.map { if (it.id == id) f(it) else it })

fun GhostdeckConfig.editDeck(id: String, name: String, icon: String, accentArgb: Long?): GhostdeckConfig =
    updateDeck(id) { it.copy(name = name, icon = icon, accentArgb = accentArgb) }

/** Moves [id] by [by] places among the non-Home decks, clamped; Home never moves and stays last. */
fun GhostdeckConfig.moveDeck(id: String, by: Int): GhostdeckConfig {
    if (id == HOME_DECK_ID) return this
    val others = decks.filter { it.id != HOME_DECK_ID }.toMutableList()
    val from = others.indexOfFirst { it.id == id }
    if (from < 0) return this
    val to = (from + by).coerceIn(0, others.lastIndex)
    if (to == from) return this
    others.add(to, others.removeAt(from))
    return copy(decks = others + decks.filter { it.id == HOME_DECK_ID })
}

/** Removes [id] (never Home); deleting the active deck makes Home active. */
fun GhostdeckConfig.deleteDeck(id: String): GhostdeckConfig {
    if (id == HOME_DECK_ID || decks.none { it.id == id }) return this
    return copy(decks = decks.filter { it.id != id }, activeDeckId = if (activeDeckId == id) HOME_DECK_ID else activeDeckId)
}

fun Deck.toggleDimmed(app: AppKey): Deck = copy(dimmed = if (app in dimmed) dimmed - app else dimmed + app)

fun Deck.toggleBoost(app: AppKey): Deck = copy(searchBoost = if (app in searchBoost) searchBoost - app else searchBoost + app)
