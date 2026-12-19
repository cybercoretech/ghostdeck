package net.cybercoretech.ghostdeck.commandbar

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.core.net.toUri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.model.AppKey

/**
 * What each installed app can do, for the lexicon (design §5.6): intent-filter probes plus `ApplicationInfo.category`
 * (design §5.5 category aliases). Many package-manager calls: run it off the main thread, on catalog change.
 */
class CapabilityProbe(private val context: Context) {
    companion object {
        /** Every capability a lexicon word may name. */
        val CAPABILITIES = setOf(
            "camera", "video_capture", "maps", "browser", "email", "messaging", "phone", "contacts", "calendar", "clock",
            "calculator", "gallery", "music", "video", "pdf", "store", "settings", "games", "social", "news", "productivity",
        )

        private fun selector(category: String) = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, category)

        // Lazy: building Intents needs the Android runtime, and CAPABILITIES is read by plain JVM tests.
        private val PROBES: List<Pair<String, Intent>> by lazy { listOf(
            "camera" to Intent(MediaStore.ACTION_IMAGE_CAPTURE),
            "video_capture" to Intent(MediaStore.ACTION_VIDEO_CAPTURE),
            "maps" to Intent(Intent.ACTION_VIEW, "geo:0,0".toUri()),
            "browser" to Intent(Intent.ACTION_VIEW, "http://example.com".toUri()).addCategory(Intent.CATEGORY_BROWSABLE),
            "email" to Intent(Intent.ACTION_SENDTO, "mailto:".toUri()),
            "email" to selector(Intent.CATEGORY_APP_EMAIL),
            "messaging" to Intent(Intent.ACTION_SENDTO, "smsto:".toUri()),
            "messaging" to selector(Intent.CATEGORY_APP_MESSAGING),
            "phone" to Intent(Intent.ACTION_DIAL, "tel:".toUri()),
            "contacts" to selector(Intent.CATEGORY_APP_CONTACTS),
            "calendar" to selector(Intent.CATEGORY_APP_CALENDAR),
            "calculator" to selector(Intent.CATEGORY_APP_CALCULATOR),
            "gallery" to selector(Intent.CATEGORY_APP_GALLERY),
            "music" to selector(Intent.CATEGORY_APP_MUSIC),
            "store" to selector(Intent.CATEGORY_APP_MARKET),
            "clock" to Intent(AlarmClock.ACTION_SET_ALARM),
            "pdf" to Intent(Intent.ACTION_VIEW).setType("application/pdf"),
            "settings" to Intent(Settings.ACTION_SETTINGS),
        ) }

        private val CATEGORIES = mapOf(
            ApplicationInfo.CATEGORY_GAME to "games",
            ApplicationInfo.CATEGORY_AUDIO to "music",
            ApplicationInfo.CATEGORY_VIDEO to "video",
            ApplicationInfo.CATEGORY_IMAGE to "gallery",
            ApplicationInfo.CATEGORY_SOCIAL to "social",
            ApplicationInfo.CATEGORY_NEWS to "news",
            ApplicationInfo.CATEGORY_MAPS to "maps",
            ApplicationInfo.CATEGORY_PRODUCTIVITY to "productivity",
        )
    }

    /** Capabilities per app; every AppKey of a package (all profiles) gets that package's set. Apps with none are left out. */
    fun capabilities(apps: List<AppEntry>): Map<AppKey, Set<String>> {
        val pm = context.packageManager
        val byPackage = HashMap<String, MutableSet<String>>()
        for ((cap, intent) in PROBES) {
            // MATCH_ALL: with a default browser set, Android otherwise answers a web query with that browser alone.
            val found = runCatching { pm.queryIntentActivities(intent, PackageManager.MATCH_ALL) }.getOrDefault(emptyList())
            found.mapNotNull { it.activityInfo?.packageName }.forEach { byPackage.getOrPut(it) { mutableSetOf() } += cap }
        }
        apps.map { it.key.packageName }.distinct().forEach { pkg ->
            val category = runCatching { pm.getApplicationInfo(pkg, 0).category }.getOrNull()
            CATEGORIES[category]?.let { byPackage.getOrPut(pkg) { mutableSetOf() } += it }
        }
        return apps.mapNotNull { a -> byPackage[a.key.packageName]?.takeIf { it.isNotEmpty() }?.let { a.key to it.toSet() } }.toMap()
    }
}
