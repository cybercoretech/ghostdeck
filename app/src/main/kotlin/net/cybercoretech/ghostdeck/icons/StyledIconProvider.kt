package net.cybercoretech.ghostdeck.icons

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.flow.StateFlow
import net.cybercoretech.ghostdeck.model.AppKey

/**
 * Picks the icon source per `Prefs.iconStyle` (spec 2b.7): `spectral` draws every app as a Spectral tile; otherwise a
 * chosen icon pack applies (also under `system`, so a pack picked in M1 keeps working) and system icons are the rest.
 * [pack] is expected to fall back to Spectral for apps the pack doesn't cover. All three share one base cache, so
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

    override fun icon(key: AppKey, sizePx: Int): ImageBitmap = when {
        style() == STYLE_SPECTRAL -> spectral.icon(key, sizePx)
        iconPack() != null -> pack.icon(key, sizePx)
        else -> system.icon(key, sizePx)
    }

    override fun invalidate(userSerial: Long, packageName: String?) {
        pack.invalidate(userSerial, packageName)
        spectral.invalidate(userSerial, packageName)
    }

    companion object {
        const val STYLE_SPECTRAL = "spectral"
    }
}
