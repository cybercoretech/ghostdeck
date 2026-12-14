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
 * A "both" request is two writes: `setStream` only ever applies one flag at a time, so both are
 * attempted and the outcome of each is reported. There is no rollback.
 */
fun setWallpaper(context: Context, uri: Uri, flags: Int): Result<Unit> = applyWallpaperFlags(flags) { which ->
    runCatching {
        val manager = WallpaperManager.getInstance(context)
        val stream = context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException("Cannot open $uri")
        stream.use { manager.setStream(it, null, true, which) }
    }
}

/**
 * Applies [flags] through [write], one call per requested target. A "both" request always attempts
 * the home write and then the lock write, even if the first failed, and returns an honest message
 * for the combination: full success, home only, lock only, or neither. Never rolls back.
 */
internal fun applyWallpaperFlags(flags: Int, write: (Int) -> Result<Unit>): Result<Unit> {
    val home = flags and WallpaperManager.FLAG_SYSTEM != 0
    val lock = flags and WallpaperManager.FLAG_LOCK != 0
    if (!home || !lock) return write(flags)
    val homeResult = write(WallpaperManager.FLAG_SYSTEM)
    // Attempted regardless of the home outcome: the lock write can still succeed on its own.
    val lockResult = write(WallpaperManager.FLAG_LOCK)
    return when {
        homeResult.isSuccess && lockResult.isSuccess -> Result.success(Unit)
        homeResult.isSuccess -> Result.failure(IllegalStateException("Home wallpaper set; lock screen failed", lockResult.exceptionOrNull()))
        lockResult.isSuccess -> Result.failure(IllegalStateException("Couldn't set home wallpaper; lock screen set", homeResult.exceptionOrNull()))
        else -> Result.failure(IllegalStateException("Couldn't set wallpaper: home and lock screen both failed", homeResult.exceptionOrNull()))
    }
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
