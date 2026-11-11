package net.cybercoretech.ghostdeck.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HauntTest {
    @get:Rule val rule = createComposeRule()

    @Test fun hauntInstantFadeWhenReduceMotion() {
        rule.mainClock.autoAdvance = false
        var first: Float? = null
        rule.setContent {
            val p by hauntProgress(visible = true, reduceMotion = true)
            if (first == null) first = p
        }
        assertEquals(1f, first!!, 0f)
    }

    @Test fun hauntSettlesWhenMotionOn() {
        rule.mainClock.autoAdvance = false
        val seen = mutableListOf<Float>()
        rule.setContent {
            val p by hauntProgress(visible = true, reduceMotion = false)
            seen += p
        }
        assertEquals(0f, seen.first(), 0f)
        rule.mainClock.advanceTimeBy(HAUNT_MS + 100L)
        rule.waitForIdle()
        assertEquals(1f, seen.last(), 0.001f)
    }

    @Test fun hauntDurationAtMost600ms() {
        assertTrue(HAUNT_MS <= MAX_MOTION_MS)
        assertEquals(40, HAUNT_DRIFT_DP)
    }
}
