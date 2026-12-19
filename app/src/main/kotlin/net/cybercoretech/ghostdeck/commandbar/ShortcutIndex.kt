package net.cybercoretech.ghostdeck.commandbar

import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.platform.AppLauncher
import net.cybercoretech.ghostdeck.search.SearchShortcut

/** How long the shortcut list is reused before the bar re-reads it on open (design §5.6). */
private const val REFRESH_MS = 5 * 60_000L

/** Every indexed app's shortcuts, cached. One binder call per app, so call it off the main thread. */
class ShortcutIndex(private val launcher: AppLauncher, private val clock: () -> Long = System::currentTimeMillis) {
    private var cached: List<SearchShortcut>? = null
    private var readAt = 0L

    @Synchronized
    fun shortcuts(apps: List<AppEntry>, force: Boolean = false): List<SearchShortcut> {
        val now = clock()
        cached?.let { if (!force && now - readAt < REFRESH_MS) return it }
        val fresh = apps.flatMap { app ->
            launcher.shortcuts(app.key).map { SearchShortcut(it.packageName, it.id, it.label, it.userSerial) }
        }
        cached = fresh
        readAt = now
        return fresh
    }
}
