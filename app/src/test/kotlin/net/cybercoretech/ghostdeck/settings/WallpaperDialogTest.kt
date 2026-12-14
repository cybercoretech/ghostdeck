package net.cybercoretech.ghostdeck.settings

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import net.cybercoretech.ghostdeck.model.Prefs
import net.cybercoretech.ghostdeck.testutil.RobolectricMotion
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckTheme
import net.cybercoretech.ghostdeck.ui.theme.ThemeRepository
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WallpaperDialogTest {
    @get:Rule val rule = createComposeRule()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val setFlags = mutableListOf<Int>()
    private var dismissed = 0

    @Before fun setUp() = RobolectricMotion.disableAnimations(ctx)

    private fun show(preview: ImageBitmap? = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).asImageBitmap()) {
        val pack = ThemeRepository(ctx).load(Prefs().themePack)
        rule.setContent {
            GhostdeckTheme(pack) {
                WallpaperDialog(preview = preview, onSet = { setFlags += it }, onDismiss = { dismissed++ })
            }
        }
    }

    @Test fun wallpaperDialogOffersHomeLockAndBoth() {
        show()
        // The preview box sits inside the dialog's merged semantics, so it is only a node of its own unmerged.
        rule.onNodeWithTag("wallpaper-preview", useUnmergedTree = true).assertIsDisplayed()
        listOf(
            "wallpaper-home" to WallpaperManager.FLAG_SYSTEM,
            "wallpaper-lock" to WallpaperManager.FLAG_LOCK,
            "wallpaper-both" to (WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK),
        ).forEach { (tag, flags) ->
            rule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().performClick()
            assertEquals("$tag sends its flags", flags, setFlags.last())
        }
        assertEquals(0, dismissed)
    }

    @Test fun wallpaperCancelSetsNothing() {
        show()
        rule.onNodeWithTag("wallpaper-cancel").performClick()
        assertEquals(emptyList<Int>(), setFlags)
        assertEquals(1, dismissed)
    }

    @Test fun noPreviewShowsTheUnavailablePlaceholder() {
        show(preview = null)
        rule.onNodeWithText("Preview unavailable").assertIsDisplayed()
    }

    @Test fun tappingTheScrimDismisses() {
        show()
        // The dialog is centred; the top-left corner of the root is scrim.
        rule.onRoot().performTouchInput { click(Offset(2f, 2f)) }
        assertEquals(1, dismissed)
        assertEquals(emptyList<Int>(), setFlags)
    }
}
