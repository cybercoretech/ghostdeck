package net.cybercoretech.ghostdeck.data

import net.cybercoretech.ghostdeck.model.DeckPin
import net.cybercoretech.ghostdeck.model.DeckState
import net.cybercoretech.ghostdeck.model.DeckSwitch
import net.cybercoretech.ghostdeck.model.PinForever
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DeckStateStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun store() = DeckStateStore(tmp.root, clock = { 7L })
    private val state = DeckState(DeckPin("car", PinForever, 1L), listOf(DeckSwitch(2L, "home", "car", "Picked by you")))

    @Test fun missingFileIsEmptyState() {
        assertEquals(DeckState(), store().load())
    }

    @Test fun saveThenLoadRoundTrips() {
        store().save(state)
        assertEquals("deck-state.json", store().file.name)
        assertEquals(state, store().load())
    }

    @Test fun corruptStateIsMovedAsideAndEmpty() {
        File(tmp.root, "deck-state.json").writeText("{not json")
        assertEquals(DeckState(), store().load())
        assertTrue(File(tmp.root, "deck-state.corrupt-7.json").exists())
        assertFalse(File(tmp.root, "deck-state.json").exists())
    }

    @Test fun writesAreAtomic() {
        store().save(state)
        assertFalse(File(tmp.root, "deck-state.json.tmp").exists())
    }

    @Test fun clearForgetsEverything() {
        store().save(state)
        store().clear()
        assertEquals(DeckState(), store().load())
    }
}
