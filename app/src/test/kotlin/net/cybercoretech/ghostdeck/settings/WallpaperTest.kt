package net.cybercoretech.ghostdeck.settings

import android.app.WallpaperManager
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WallpaperTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Test fun badUriReturnsFailureInsteadOfThrowing() {
        // A file URI to a file that isn't there: the stream cannot be opened.
        val result = setWallpaper(ctx, Uri.fromFile(java.io.File(ctx.cacheDir, "missing.png")), WallpaperManager.FLAG_SYSTEM)
        assertTrue(result.isFailure)
    }
}
