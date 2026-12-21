package net.cybercoretech.ghostdeck.decks

import net.cybercoretech.ghostdeck.model.BluetoothDevice
import net.cybercoretech.ghostdeck.model.Deck
import net.cybercoretech.ghostdeck.model.DeckRule
import net.cybercoretech.ghostdeck.model.Headphones
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.TimeWindow
import net.cybercoretech.ghostdeck.model.WifiSsid

/** The starter decks (design M4 §5.6). Rules with null fields are blanks the user fills in. */
enum class DeckTemplate(val label: String, val icon: String, val accentArgb: Long) {
    PERSONAL("Personal", "👤", 0xFFA78BFAL),
    WORK("Work", "💼", 0xFF60A5FAL),
    CAR("Car", "🚗", 0xFFFF4FD8L),
    NIGHT("Night", "🌙", 0xFF818CF8L),
    GYM("Gym", "🏋️", 0xFF34D399L),
    GAMING("Gaming", "🎮", 0xFFF87171L),
    TRAVEL("Travel", "✈️", 0xFFFBBF24L),
}

object DeckTemplates {
    private val WEEKDAYS = (1..5).toSet()
    private val EVERY_DAY = (1..7).toSet()

    /** A deck from [t]; its home starts as a copy of [layoutFrom] (the active deck's). */
    fun create(t: DeckTemplate, id: String, layoutFrom: Layout): Deck =
        Deck(id, t.label, t.icon, t.accentArgb, layoutFrom, rules = rulesOf(t))

    /** A copy of [source] under a new id and name: same home (widget ids shared), rules and app sets. */
    fun clone(source: Deck, id: String, name: String): Deck = source.copy(id = id, name = name)

    private fun rulesOf(t: DeckTemplate): List<DeckRule> = when (t) {
        DeckTemplate.WORK -> listOf(DeckRule(listOf(TimeWindow(9 * 60, 17 * 60, WEEKDAYS), WifiSsid(null))))
        DeckTemplate.CAR -> listOf(DeckRule(listOf(BluetoothDevice(null, null))))
        DeckTemplate.NIGHT -> listOf(DeckRule(listOf(TimeWindow(22 * 60, 7 * 60, EVERY_DAY))))
        DeckTemplate.GYM -> listOf(DeckRule(listOf(Headphones)))
        DeckTemplate.PERSONAL, DeckTemplate.GAMING, DeckTemplate.TRAVEL -> emptyList()
    }
}
