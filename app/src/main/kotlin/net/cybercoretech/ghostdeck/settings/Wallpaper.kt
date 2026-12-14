package net.cybercoretech.ghostdeck.settings

import android.app.WallpaperManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.FileNotFoundException

/** Longest side of a decoded preview, in pixels: big enough to judge the image, small enough to hold in memory. */
private const val PREVIEW_MAX_SIDE = 512

/**
 * Sets the wallpaper from [uri] for [flags] (`WallpaperManager.FLAG_SYSTEM`, `FLAG_LOCK`, or both).
 * The stream is always closed, and a bad URI comes back as [Result.failure] rather than an exception.
 *
 * A "both" request is two writes, home first: `setStream` only ever applies one at a time. If the
 * lock screen then fails there is no rollback - the partial result is reported as it is.
 */
fun setWallpaper(context: Context, uri: Uri, flags: Int): Result<Unit> {
    fun apply(which: Int): Result<Unit> = runCatching {
        val manager = WallpaperManager.getInstance(context)
        val stream = context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException("Cannot open $uri")
        stream.use { manager.setStream(it, null, true, which) }
    }
    val home = flags and WallpaperManager.FLAG_SYSTEM != 0
    val lock = flags and WallpaperManager.FLAG_LOCK != 0
    if (home && lock) {
        val homeResult = apply(WallpaperManager.FLAG_SYSTEM)
        if (homeResult.isFailure) return Result.failure(IllegalStateException("Couldn't set wallpaper", homeResult.exceptionOrNull()))
        return apply(WallpaperManager.FLAG_LOCK).fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { Result.failure(IllegalStateException("Home wallpaper set; lock screen failed", it)) },
        )
    }
    return apply(flags)
}

/**
 * Decodes [uri] into a preview sampled down to at most [PREVIEW_MAX_SIDE] on the longest side.
 * Only the header is read first, so a huge image is never fully decoded. Null when it isn't a readable image.
 */
fun decodeWallpaperPreview(context: Context, uri: Uri): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        null
    } else {
        var sample = 1
        while (bounds.outWidth / sample > PREVIEW_MAX_SIDE || bounds.outHeight / sample > PREVIEW_MAX_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }?.asImageBitmap()
    }
}.getOrNull()
