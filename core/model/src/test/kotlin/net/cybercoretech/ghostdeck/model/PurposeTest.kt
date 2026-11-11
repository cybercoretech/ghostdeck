package net.cybercoretech.ghostdeck.model

import org.junit.Assert.assertEquals
import org.junit.Test

class PurposeTest {
    private val game = 0
    private val audio = 1
    private val video = 2
    private val image = 3
    private val social = 4
    private val news = 5
    private val maps = 6
    private val productivity = 7
    private val undefined = -1

    @Test fun socialIsTalk() = assertEquals(Purpose.TALK, purposeFor(social, false, false))

    @Test fun audioVideoImageGameIsLook() {
        for (c in listOf(audio, video, image, game)) assertEquals(Purpose.LOOK, purposeFor(c, false, false))
    }

    @Test fun mapsAndBrowsersAreGo() {
        assertEquals(Purpose.GO, purposeFor(maps, false, false))
        assertEquals(Purpose.GO, purposeFor(undefined, handlesBrowsing = true, handlesMaps = false))
        assertEquals(Purpose.GO, purposeFor(undefined, handlesBrowsing = false, handlesMaps = true))
    }

    @Test fun unknownIsTools() {
        for (c in listOf(undefined, news, productivity, 99)) assertEquals(Purpose.TOOLS, purposeFor(c, false, false))
    }
}
