package net.cybercoretech.ghostdeck.tiles

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.StatFs
import android.os.SystemClock
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** [timeToFullMs] is null when the system can't say (or the battery isn't charging). */
data class BatteryInfo(val pct: Int, val charging: Boolean, val timeToFullMs: Long?)

data class EventInfo(val title: String, val startMs: Long, val endMs: Long, val allDay: Boolean)

enum class NetworkKind { WIFI, CELLULAR, NONE }

/** The honest set (spec 9.1.1). Deliberately no IP, SSID, MAC or any other identifier. */
data class SystemInfo(
    val batteryPct: Int,
    val charging: Boolean,
    val storageUsed: Long,
    val storageFree: Long,
    val ramUsed: Long,
    val ramTotal: Long,
    val uptimeMs: Long,
    val network: NetworkKind,
)

/**
 * Every flow is cold: it registers its listener or starts its timer when collected and releases it when the
 * collector goes away, so nothing runs while no tile is being observed (spec 13).
 */
interface TileSources {
    val battery: Flow<BatteryInfo>
    val nextAlarm: Flow<Long?>

    /** Null without READ_CALENDAR, and when nothing starts or runs in the next 24 hours. */
    val nextEvent: Flow<EventInfo?>
    val system: Flow<SystemInfo>

    /** Emits the current time in epoch millis, on the minute. */
    fun clock(): Flow<Long>

    fun calendarGranted(): Boolean
}

fun networkKindOf(caps: NetworkCapabilities?): NetworkKind = when {
    caps == null -> NetworkKind.NONE
    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkKind.WIFI
    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkKind.CELLULAR
    else -> NetworkKind.NONE
}

class AndroidTileSources(context: Context) : TileSources {
    private val app = context.applicationContext

    override fun calendarGranted(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    override fun clock(): Flow<Long> = flow {
        while (true) {
            val now = System.currentTimeMillis()
            emit(now)
            delay(60_000L - now % 60_000L)
        }
    }

    override val battery: Flow<BatteryInfo> = callbackFlow {
        val manager = app.getSystemService(BatteryManager::class.java)
        fun read(i: Intent?) {
            if (i == null) return
            val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            val toFull = if (charging) manager?.computeChargeTimeRemaining()?.takeIf { it > 0 } else null
            trySend(BatteryInfo((level * 100 / scale).coerceIn(0, 100), charging, toFull))
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = read(i)
        }
        read(registerSystem(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
        awaitClose { app.unregisterReceiver(receiver) }
    }.distinctUntilChanged()

    override val nextAlarm: Flow<Long?> = callbackFlow {
        val manager = app.getSystemService(AlarmManager::class.java)
        fun read() { trySend(manager?.nextAlarmClock?.triggerTime) }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = read()
        }
        registerSystem(receiver, IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED))
        read()
        awaitClose { app.unregisterReceiver(receiver) }
    }.distinctUntilChanged()

    // Needs ACCESS_NETWORK_STATE (a normal permission, no prompt), which the manifest owner declares in the
    // integration task; a SecurityException is handled below so the tile degrades instead of crashing.
    @SuppressLint("MissingPermission")
    private val network: Flow<NetworkKind> = callbackFlow {
        val cm = app.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(n: Network, caps: NetworkCapabilities) { trySend(networkKindOf(caps)) }
            override fun onLost(n: Network) { trySend(NetworkKind.NONE) }
        }
        val registered = try {
            // The callback stays silent when there is no default network at registration, so seed the state.
            trySend(networkKindOf(cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }))
            cm.registerDefaultNetworkCallback(callback)
            true
        } catch (_: SecurityException) {
            // ACCESS_NETWORK_STATE not declared: the tile still works, it just can't tell.
            trySend(NetworkKind.NONE)
            false
        }
        awaitClose { if (registered) cm.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()

    override val system: Flow<SystemInfo> =
        combine(battery, network, ticker(SYSTEM_REFRESH_MS)) { b, net, _ -> snapshot(b, net) }
            .flowOn(Dispatchers.Default)

    private fun snapshot(b: BatteryInfo, net: NetworkKind): SystemInfo {
        val stat = StatFs(app.filesDir.absolutePath)
        val total = stat.totalBytes
        val free = stat.availableBytes
        val mem = ActivityManager.MemoryInfo()
        app.getSystemService(ActivityManager::class.java)?.getMemoryInfo(mem)
        return SystemInfo(
            batteryPct = b.pct,
            charging = b.charging,
            storageUsed = (total - free).coerceAtLeast(0),
            storageFree = free,
            ramUsed = (mem.totalMem - mem.availMem).coerceAtLeast(0),
            ramTotal = mem.totalMem,
            uptimeMs = SystemClock.elapsedRealtime(),
            network = net,
        )
    }

    override val nextEvent: Flow<EventInfo?> = flow {
        while (true) {
            emit(if (calendarGranted()) queryNextEvent() else null)
            delay(EVENT_REFRESH_MS)
        }
    }.flowOn(Dispatchers.IO) // not de-duplicated: the tile re-reads the grant on every emission

    private fun queryNextEvent(): EventInfo? {
        val now = System.currentTimeMillis()
        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
        )
        return try {
            CalendarContract.Instances.query(app.contentResolver, projection, now, now + DAY_MS).use { c ->
                var best: EventInfo? = null
                while (c.moveToNext()) {
                    val e = EventInfo(c.getString(0).orEmpty(), c.getLong(1), c.getLong(2), c.getInt(3) != 0)
                    if (e.endMs > now && (best == null || e.startMs < best.startMs)) best = e
                }
                best
            }
        } catch (_: SecurityException) {
            null
        }
    }

    private fun registerSystem(receiver: BroadcastReceiver, filter: IntentFilter): Intent? =
        ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

    private fun ticker(periodMs: Long): Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            delay(periodMs)
        }
    }

    private companion object {
        const val SYSTEM_REFRESH_MS = 30_000L
        const val EVENT_REFRESH_MS = 60_000L
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
