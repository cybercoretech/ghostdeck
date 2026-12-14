package net.cybercoretech.ghostdeck.settings

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WallpaperTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val both = WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
    private val written = mutableListOf<Int>()

    /** Runs a "both" request through the seam, recording every target written and its outcome. */
    private fun setBoth(write: (Int) -> Result<Unit>): Result<Unit> =
        applyWallpaperFlags(both) { which -> written += which; write(which) }

    @Test fun badUriReturnsFailureInsteadOfThrowing() {
        // A file URI to a file that isn't there: the stream cannot be opened.
        val result = setWallpaper(ctx, Uri.fromFile(java.io.File(ctx.cacheDir, "missing.png")), WallpaperManager.FLAG_SYSTEM)
        assertTrue(result.isFailure)
    }

    /** A tiny real PNG, so the wallpaper manager has something it can decode. */
    private fun pngBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    @Test fun setWallpaperWritesTheImageAndClosesTheStream() {
        val uri = Uri.parse("content://ghostdeck.test/wall.png")
        var closed = false
        val stream = object : ByteArrayInputStream(pngBytes()) {
            override fun close() {
                closed = true
                super.close()
            }
        }
        shadowOf(ctx.contentResolver).registerInputStream(uri, stream)
        val result = setWallpaper(ctx, uri, WallpaperManager.FLAG_SYSTEM)
        assertTrue("set succeeds: ${result.exceptionOrNull()}", result.isSuccess)
        assertTrue("the input stream is closed", closed)
        assertNotNull("the home wallpaper is written", shadowOf(WallpaperManager.getInstance(ctx)).getBitmap(WallpaperManager.FLAG_SYSTEM))
    }

    @Test fun bothFlagsWriteHomeThenLockAndSucceed() {
        val result = setBoth { Result.success(Unit) }
        assertEquals(listOf(WallpaperManager.FLAG_SYSTEM, WallpaperManager.FLAG_LOCK), written)
        assertTrue(result.isSuccess)
    }

    @Test fun bothFlagsAttemptLockEvenWhenHomeFails() {
        val result = setBoth { which -> if (which == WallpaperManager.FLAG_SYSTEM) Result.failure(IOException("home")) else Result.success(Unit) }
        assertEquals("lock is still attempted after a failed home write", listOf(WallpaperManager.FLAG_SYSTEM, WallpaperManager.FLAG_LOCK), written)
        assertTrue(result.isFailure)
        assertEquals("Couldn't set home wallpaper; lock screen set", result.exceptionOrNull()?.message)
    }

    @Test fun bothFlagsReportHomeOnlyWhenLockFails() {
        val result = setBoth { which -> if (which == WallpaperManager.FLAG_LOCK) Result.failure(IOException("lock")) else Result.success(Unit) }
        assertEquals(listOf(WallpaperManager.FLAG_SYSTEM, WallpaperManager.FLAG_LOCK), written)
        assertEquals("Home wallpaper set; lock screen failed", result.exceptionOrNull()?.message)
    }

    @Test fun bothFlagsReportNeitherWhenBothFail() {
        val result = setBoth { Result.failure(IOException("nope")) }
        assertEquals(listOf(WallpaperManager.FLAG_SYSTEM, WallpaperManager.FLAG_LOCK), written)
        assertEquals("Couldn't set wallpaper: home and lock screen both failed", result.exceptionOrNull()?.message)
    }

    @Test fun singleFlagIsOneWrite() {
        val result = applyWallpaperFlags(WallpaperManager.FLAG_LOCK) { which -> written += which; Result.success(Unit) }
        assertEquals(listOf(WallpaperManager.FLAG_LOCK), written)
        assertTrue(result.isSuccess)
    }
}
