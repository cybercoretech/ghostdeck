package net.cybercoretech.ghostdeck.commandbar

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Process
import android.provider.Settings
import android.util.Log
import java.time.Instant
import java.time.ZoneId

private const val WINDOW_MS = 14L * 24 * 60 * 60 * 1000
/** A day counts as "used" with at least a minute in the foreground. */
private const val MIN_FOREGROUND_MS = 60_000L

/**
 * Opt-in Usage Access (design §5.7): which days each app was used, read from daily buckets. Nothing else is read.
 * Special access, granted only by the user in Android's settings; Ghostdeck never asks for it in a dialog.
 */
class UsageAccess(private val context: Context) {
    fun granted(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
    }

    /** Start-of-day millis of the days each package was used in the last 14 days; null when not granted. */
    fun read(now: Long): Map<String, List<Long>>? {
        if (!granted()) return null
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val stats = try {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - WINDOW_MS, now)
        } catch (e: SecurityException) {
            Log.w("Ghostdeck", "usage stats refused", e)
            return null
        } ?: return null
        val zone = ZoneId.systemDefault()
        return stats.filter { it.totalTimeInForeground >= MIN_FOREGROUND_MS }
            .groupBy({ it.packageName }) { Instant.ofEpochMilli(it.firstTimeStamp).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli() }
            .mapValues { (_, days) -> days.distinct().sorted() }
    }

    fun settingsIntent(): Intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
}
