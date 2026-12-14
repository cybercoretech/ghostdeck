package net.cybercoretech.ghostdeck.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastTest {
    private val black = 0x000000
    private val white = 0xFFFFFF

    @Test fun blackOnWhiteIs21() = assertEquals(21.0, Contrast.ratio(black, white), 0.001)

    @Test fun compositeFullAlphaIsTop() = assertEquals(0x0F0D1A, Contrast.composite(0x0F0D1A, 1f, white))

    @Test fun glassAlphaFindsLowestPassing() {
        val a = Contrast.glassAlpha(0xE7E3F4, 0x0F0D1A)
        assertNotNull(a)
        assertTrue(a!! in 0.55f..0.95f)
        // lowest: one step lower must fail (unless already at the floor)
        if (a > 0.55f) {
            val lower = a - 0.01f
            val ok = listOf(white, black).all { Contrast.ratio(0xE7E3F4, Contrast.composite(0x0F0D1A, lower, it)) >= 4.5 }
            assertTrue(!ok)
        }
    }

    @Test fun glassAlphaNullWhenImpossible() = assertNull(Contrast.glassAlpha(0x777777, 0x808080))

    @Test fun sheetAlphaRaisedWithoutBlur() {
        assertEquals(0.85f, Contrast.sheetAlpha(0.64f, blurAvailable = false), 0f)
        assertEquals(0.9f, Contrast.sheetAlpha(0.9f, blurAvailable = false), 0f)
    }

    @Test fun overlaySheetAlphaHasFloorEvenWithBlur() {
        // Blur only softens what is behind the window; home tiles under a sheet stay sharp, so the floor always applies.
        assertEquals(0.85f, Contrast.overlaySheetAlpha(0.6f), 0f)
        assertEquals(0.9f, Contrast.overlaySheetAlpha(0.9f), 0f)
    }

    @Test fun sheetAlphaUnchangedWithBlur() = assertEquals(0.64f, Contrast.sheetAlpha(0.64f, blurAvailable = true), 0f)
}
