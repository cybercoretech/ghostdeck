package net.cybercoretech.ghostdeck.platform

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.net.toUri
import java.util.concurrent.ConcurrentHashMap
import net.cybercoretech.ghostdeck.model.Purpose
import net.cybercoretech.ghostdeck.model.purposeFor

/**
 * The spectral purpose of an installed package (spec 2b.7), from its `ApplicationInfo.category` and whether it
 * handles web or map links. Cached per package; [forget] drops an entry when the package changes.
 */
class AndroidAppPurposes(context: Context) {
    private val pm = context.applicationContext.packageManager
    private val cache = ConcurrentHashMap<String, Purpose>()

    fun of(packageName: String): Purpose = cache.getOrPut(packageName) { compute(packageName) }

    fun forget(packageName: String? = null) {
        if (packageName == null) cache.clear() else cache.remove(packageName)
    }

    private fun compute(packageName: String): Purpose {
        val category = runCatching { pm.getApplicationInfo(packageName, 0).category }.getOrNull() ?: return Purpose.TOOLS
        return purposeFor(category, handles(packageName, "http://example.com"), handles(packageName, "geo:0,0"))
    }

    private fun handles(packageName: String, uri: String): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, uri.toUri()).setPackage(packageName)
        pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
    }.getOrDefault(false)
}
