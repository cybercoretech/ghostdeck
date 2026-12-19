package net.cybercoretech.ghostdeck.commandbar

import android.graphics.Rect
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.platform.AppLauncher

/**
 * Records every app launch made through Ghostdeck (home, dock, folders, the bar) for the launch log
 * (design §5.7), then delegates. Shortcut launches are not app launches and are not recorded.
 */
class RecordingAppLauncher(private val inner: AppLauncher, private val onLaunch: (AppKey) -> Unit) : AppLauncher by inner {
    override fun launch(key: AppKey, bounds: Rect?) {
        inner.launch(key, bounds)
        onLaunch(key)
    }
}
