package net.cybercoretech.ghostdeck.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TexturesTest {
    @get:Rule val rule = createComposeRule()

    @Test fun modeTable() {
        for (sdk in listOf(30, 33)) for (pref in listOf("on", "subtle", "off")) for (reduce in listOf(false, true)) for (save in listOf(false, true)) {
            val expected = when {
                pref == "off" -> TextureMode.NONE
                reduce || save -> if (pref == "on") TextureMode.STATIC else TextureMode.NONE
                sdk >= 33 -> TextureMode.SHADER
                else -> TextureMode.STATIC
            }
            assertEquals("sdk=$sdk pref=$pref reduce=$reduce save=$save", expected, textureMode(sdk, pref, reduce, save))
        }
    }

    @Test fun streamDelayCapsAt600Total() {
        assertEquals(80L, streamDelayMs(3))
        assertEquals(50L, streamDelayMs(12))
        assertEquals(0L, streamDelayMs(1))
        assertEquals(0L, streamDelayMs(0))
    }

    @Test fun aShaderThatThrowsFallsBackToStatic() {
        rule.setContent {
            GhostdeckTheme(ThemeRepository(ApplicationProvider.getApplicationContext()).load("ghostdeck")) {
                Box(Modifier.size(100.dp).testTag("t").terminalTexture(TextureMode.SHADER, subtle = true, shaderFactory = { error("boom") }))
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("t").assert(SemanticsMatcher.expectValue(TextureModeKey, TextureMode.STATIC))
    }

    @Test fun noneDrawsNothingAndSaysSo() {
        rule.setContent {
            GhostdeckTheme(ThemeRepository(ApplicationProvider.getApplicationContext()).load("ghostdeck")) {
                Box(Modifier.size(100.dp).testTag("t").terminalTexture(TextureMode.NONE, subtle = true))
            }
        }
        rule.onNodeWithTag("t").assert(SemanticsMatcher.expectValue(TextureModeKey, TextureMode.NONE))
    }
}
