package net.cybercoretech.ghostdeck.tiles

import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Pure formatting for tile values. No Android types, so it is unit-testable on the JVM. */
object TileFormat {
    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR

    /** "1d 2h 3m", dropping leading zero units: "2h 3m", "0m". */
    fun uptime(ms: Long): String {
        val d = ms / DAY
        val h = ms % DAY / HOUR
        val m = ms % HOUR / MINUTE
        return when {
            d > 0 -> "${d}d ${h}h ${m}m"
            h > 0 -> "${h}h ${m}m"
            else -> "${m}m"
        }
    }

    /** Binary units (1 KB = 1024 B), one decimal above bytes: "1.5 GB". */
    fun bytes(n: Long): String {
        if (n < 1024) return "$n B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var v = n.toDouble()
        var i = -1
        while (v >= 1024 && i < units.lastIndex) {
            v /= 1024
            i++
        }
        return String.format(Locale.ROOT, "%.1f %s", v, units[i])
    }

    /** "in 7h 5m", "in 1d 2h", "in 12m", "in <1m". */
    fun alarmRelative(nowMs: Long, alarmMs: Long): String {
        val diff = (alarmMs - nowMs).coerceAtLeast(0)
        val d = diff / DAY
        val h = diff % DAY / HOUR
        val m = diff % HOUR / MINUTE
        return when {
            d > 0 -> "in ${d}d ${h}h"
            h > 0 -> "in ${h}h ${m}m"
            m > 0 -> "in ${m}m"
            else -> "in <1m"
        }
    }

    fun percent(p: Int): String = "${p.coerceIn(0, 100)}%"

    fun time(ms: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms))

    fun date(ms: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))

    /** Time-to-full as "45m" or "1h 5m". */
    fun duration(ms: Long): String {
        val h = ms / HOUR
        val m = ms % HOUR / MINUTE
        return if (h > 0) "${h}h ${m}m" else "${m}m"
    }
}
