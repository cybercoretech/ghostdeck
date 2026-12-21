package net.cybercoretech.ghostdeck.decks

import net.cybercoretech.ghostdeck.model.DeckState
import net.cybercoretech.ghostdeck.model.DeckSwitch

/** The deck sheet's history: newest first, the last [MAX] switches (parent §7.4). */
object DeckHistory {
    const val MAX = 50

    fun append(state: DeckState, s: DeckSwitch): DeckState = state.copy(history = (listOf(s) + state.history).take(MAX))
}
