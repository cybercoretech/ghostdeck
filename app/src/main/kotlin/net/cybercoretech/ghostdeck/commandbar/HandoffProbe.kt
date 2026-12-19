package net.cybercoretech.ghostdeck.commandbar

import android.content.Context
import android.content.Intent
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.search.HandoffAliases
import net.cybercoretech.ghostdeck.search.HandoffTarget

/**
 * Which installed apps take shared text, for `@target text` (AI Handoff, design §5.6). Personal profile only:
 * the package manager answers for the calling user. Two package-manager queries, cached until [forget].
 */
class HandoffProbe(private val context: Context) {
    @Volatile private var cache: Pair<Set<String>, Set<String>>? = null

    fun targets(apps: List<AppEntry>): List<HandoffTarget> {
        val (send, process) = cache ?: probe().also { cache = it }
        return apps.filter { it.profile == ProfileKind.PERSONAL && it.key.packageName != context.packageName && it.key.packageName in send }
            .distinctBy { it.key.packageName }
            .map { HandoffTarget(it, it.key.packageName in process, HandoffAliases.KNOWN[it.key.packageName].orEmpty()) }
    }

    /** Any package change can add or drop a share target, so the whole cache goes. */
    @Suppress("UNUSED_PARAMETER")
    fun forget(packageName: String? = null) {
        cache = null
    }

    private fun probe(): Pair<Set<String>, Set<String>> = packagesFor(Intent.ACTION_SEND) to packagesFor(Intent.ACTION_PROCESS_TEXT)

    private fun packagesFor(action: String): Set<String> =
        runCatching { context.packageManager.queryIntentActivities(Intent(action).setType("text/plain"), 0) }
            .getOrDefault(emptyList()).mapNotNull { it.activityInfo?.packageName }.toSet()
}
