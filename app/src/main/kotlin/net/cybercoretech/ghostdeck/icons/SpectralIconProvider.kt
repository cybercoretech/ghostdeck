package net.cybercoretech.ghostdeck.icons

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.flow.StateFlow
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.Purpose

private const val CACHE_ENTRIES = 300

/** Renders one Spectral tile: [glyph] (an app's monochrome layer) in white, or else the [normal] icon, on a tile of [tint]. */
fun interface SpectralDrawer {
    fun draw(tint: Int, glyph: Drawable?, normal: ImageBitmap?, sizePx: Int): ImageBitmap
}

/**
 * Ghostdeck's own icon style (spec 2b.7): a frosted glass squircle tinted by purpose with the app's monochrome layer
 * in white on top. Apps without a monochrome layer get their normal icon on the tile.
 *
 * @param monochrome the app's monochrome layer, or null when it has none.
 * @param purpose the purpose of an app (override already applied).
 * @param tints the current tint per purpose (changes with the theme pack).
 */
class SpectralIconProvider(
    private val base: IconProvider,
    private val monochrome: (AppKey) -> Drawable?,
    private val purpose: (AppKey) -> Purpose,
    private val tints: () -> Map<Purpose, Int>,
    private val drawer: SpectralDrawer = DefaultSpectralDrawer,
) : IconProvider {
    private val cache = LruCache<Triple<AppKey, Int, Int>, ImageBitmap>(CACHE_ENTRIES)

    override val generation: StateFlow<Int> get() = base.generation

    override fun invalidate(userSerial: Long, packageName: String?) {
        synchronized(cache) {
            cache.snapshot().keys
                .filter { (k, _, _) -> k.userSerial == userSerial && (packageName == null || k.packageName == packageName) }
                .forEach { cache.remove(it) }
        }
        base.invalidate(userSerial, packageName)
    }

    override fun icon(key: AppKey, sizePx: Int): ImageBitmap {
        val p = purpose(key)
        val tint = tints().getValue(p)
        val cacheKey = Triple(key, sizePx, tint)
        synchronized(cache) { cache.get(cacheKey)?.let { return it } }
        val glyph = monochrome(key)
        val bitmap = drawer.draw(tint, glyph, if (glyph == null) base.icon(key, sizePx) else null, sizePx)
        synchronized(cache) { cache.put(cacheKey, bitmap) }
        return bitmap
    }
}

/** Canvas drawing of the Spectral tile: gradient squircle, 1 dp-style border, top highlight, then the glyph or icon. */
object DefaultSpectralDrawer : SpectralDrawer {
    override fun draw(tint: Int, glyph: Drawable?, normal: ImageBitmap?, sizePx: Int): ImageBitmap {
        val bmp = createBitmap(sizePx, sizePx)
        val canvas = Canvas(bmp)
        val s = sizePx.toFloat()
        val stroke = (s / 48f).coerceAtLeast(1f) // 1 dp at the usual 48 dp tile
        val rect = RectF(stroke / 2, stroke / 2, s - stroke / 2, s - stroke / 2)
        val radius = s * 0.30f

        val fill = SpectralTint.tileFill(tint)
        val alpha = (SpectralTint.TILE_ALPHA * 255).toInt()
        val top = withAlpha(fill, alpha)
        val bottom = withAlpha(darken(fill), alpha)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, s, top, bottom, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(rect, radius, radius, paint)

        // Top highlight: a soft white wash fading out over the upper third.
        paint.shader = LinearGradient(0f, 0f, 0f, s * 0.4f, 0x33FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(rect, radius, radius, paint)

        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.color = 0x3DFFFFFF // rgba(255,255,255,.24)
        canvas.drawRoundRect(rect, radius, radius, paint)

        when {
            glyph != null -> {
                // Adaptive layers are 108 dp with a 72 dp visible window: overscan by a quarter of the glyph area each side.
                val g = glyph.mutate()
                g.colorFilter = PorterDuffColorFilter(0xFFFFFFFF.toInt(), PorterDuff.Mode.SRC_IN)
                val inner = (s * 0.62f).toInt()
                val overscan = inner / 4
                val off = (sizePx - inner) / 2
                g.setBounds(off - overscan, off - overscan, off + inner + overscan, off + inner + overscan)
                g.draw(canvas)
            }
            normal != null -> {
                val inner = (s * 0.66f).toInt()
                val off = (sizePx - inner) / 2
                val src: Bitmap = normal.asAndroidBitmap()
                canvas.drawBitmap(src, null, android.graphics.Rect(off, off, off + inner, off + inner), Paint(Paint.FILTER_BITMAP_FLAG))
            }
        }
        return bmp.asImageBitmap()
    }

    private fun withAlpha(rgb: Int, a: Int) = (a shl 24) or (rgb and 0xFFFFFF)

    private fun darken(rgb: Int): Int {
        fun ch(shift: Int) = (((rgb shr shift) and 0xFF) * 0.82f).toInt()
        return (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}

/** Convenience for callers holding an [AdaptiveIconDrawable]: its monochrome layer, API 33+. */
fun Drawable?.monochromeLayer(): Drawable? =
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) (this as? AdaptiveIconDrawable)?.monochrome else null
