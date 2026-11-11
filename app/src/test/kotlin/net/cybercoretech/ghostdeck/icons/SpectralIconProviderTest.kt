package net.cybercoretech.ghostdeck.icons

import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.Purpose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class SBmp(override val width: Int) : ImageBitmap {
    override val height = width
    override val colorSpace = ColorSpaces.Srgb
    override val hasAlpha = true
    override val config = ImageBitmapConfig.Argb8888
    override fun readPixels(buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int, bufferOffset: Int, stride: Int) = Unit
    override fun prepareToDraw() = Unit
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SpectralIconProviderTest {
    private val key = AppKey("com.a", "com.a.Main", 0)
    private val tints = mapOf(
        Purpose.TALK to 0xFF111111.toInt(), Purpose.LOOK to 0xFF222222.toInt(),
        Purpose.GO to 0xFF333333.toInt(), Purpose.TOOLS to 0xFF444444.toInt(),
    )

    private class Base : IconProvider {
        val result = SBmp(1)
        override fun icon(key: AppKey, sizePx: Int): ImageBitmap = result
    }

    private class Call(val tint: Int, val glyph: Drawable?, val normal: ImageBitmap?, val size: Int)

    private val calls = mutableListOf<Call>()
    private val drawn = SBmp(99)
    private val drawer = SpectralDrawer { tint, glyph, normal, size -> calls += Call(tint, glyph, normal, size); drawn }
    private val base = Base()

    private fun provider(mono: Drawable?, purpose: Purpose) =
        SpectralIconProvider(base, { mono }, { purpose }, { tints }, drawer)

    @Test fun usesMonochromeLayerWhenPresent() {
        val mono = ColorDrawable(0)
        val bmp = provider(mono, Purpose.GO).icon(key, 96)
        assertSame(drawn, bmp)
        assertSame(mono, calls.single().glyph)
        assertNull(calls.single().normal)
        assertEquals(0xFF333333.toInt(), calls.single().tint)
        assertEquals(96, calls.single().size)
    }

    @Test fun fallsBackToNormalIconOnTile() {
        provider(null, Purpose.TALK).icon(key, 96)
        val c = calls.single()
        assertNull(c.glyph)
        assertSame(base.result, c.normal)
        assertEquals(0xFF111111.toInt(), c.tint)
    }

    @Test fun purposeOverrideWins() {
        // The purpose lambda is where the override is applied: it is asked per key and its answer picks the tint.
        val p = SpectralIconProvider(base, { null }, { if (it == key) Purpose.TOOLS else Purpose.LOOK }, { tints }, drawer)
        p.icon(key, 48)
        p.icon(AppKey("com.b", "com.b.Main", 0), 48)
        assertEquals(listOf(0xFF444444.toInt(), 0xFF222222.toInt()), calls.map { it.tint })
    }
}
