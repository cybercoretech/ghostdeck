package net.cybercoretech.ghostdeck.icons

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.flow.StateFlow
import net.cybercoretech.ghostdeck.model.AppKey

/**
 * Picks the icon source strictly per `Prefs.iconStyle` (spec 2b.7): `system` is always system icons (a configured pack
 * is ignored), `spectral` draws every app as a Spectral tile, and `pack` uses the chosen pack, which falls back to
 * Spectral for apps it doesn't cover; with no pack chosen every app is uncovered, so Spectral. M1 configs that had
 * a pack are migrated to `pack` once on load (HomeViewModel). All three share one base cache, so
 * invalidating [pack] (which delegates down the chain) and reading [system]'s generation cover everything.
 */
class StyledIconProvider(
    private val system: IconProvider,
    private val pack: IconProvider,
    private val spectral: IconProvider,
    private val style: () -> String,
    private val iconPack: () -> String?,
) : IconProvider {
    override val generation: StateFlow<Int> get() = system.generation

    override fun icon(key: AppKey, sizePx: Int): ImageBitmap = when (style()) {
        STYLE_SPECTRAL -> spectral.icon(key, sizePx)
        STYLE_PACK -> if (iconPack() != null) pack.icon(key, sizePx) else spectral.icon(key, sizePx)
        else -> system.icon(key, sizePx)
    }

    override fun invalidate(userSerial: Long, packageName: String?) {
        pack.invalidate(userSerial, packageName)
        spectral.invalidate(userSerial, packageName)
    }

    companion object {
        const val STYLE_SPECTRAL = "spectral"
        const val STYLE_PACK = "pack"
    }
}
