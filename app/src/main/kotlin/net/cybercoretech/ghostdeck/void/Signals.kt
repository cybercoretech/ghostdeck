package net.cybercoretech.ghostdeck.void

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

/** The local signals Void relevance reads. Every flow stops its platform listeners when nobody collects it. */
interface SignalInputs {
    val nextEventInMin: Flow<Int?>
    val nextAlarmInMin: Flow<Int?>
    val headphones: Flow<Boolean>
    val batteryPct: Flow<Int>
    val charging: Flow<Boolean>
}

private const val MINUTE_MS = 60_000L
private const val EVENT_LOOKAHEAD_MS = 24L * 60 * MINUTE_MS

private fun minuteTicks(): Flow<Unit> = flow {
    while (true) {
        emit(Unit)
        delay(MINUTE_MS)
    }
}

private fun Long.minutesFrom(now: Long): Int = ((this - now).coerceAtLeast(0) / MINUTE_MS).toInt()

/** Real device signals. Nothing here needs a permission except the calendar, which is read only if already granted. */
class AndroidSignalInputs(
    private val context: Context,
    private val clock: () -> Long = System::currentTimeMillis,
) : SignalInputs {

    override val nextEventInMin: Flow<Int?> = flow {
        if (!calendarGranted()) {
            emit(null)
            return@flow
        }
        minuteTicks().collect { emit(queryNextEventStart()?.minutesFrom(clock())) }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    override val nextAlarmInMin: Flow<Int?> =
        merge(minuteTicks(), broadcasts(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED).map { })
            .map { context.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime?.minutesFrom(clock()) }
            .distinctUntilChanged()

    override val headphones: Flow<Boolean> = callbackFlow {
        val audio = context.getSystemService(AudioManager::class.java)
        if (audio == null) {
            trySend(false)
            close()
            return@callbackFlow
        }
        fun connected() = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in HEADPHONE_TYPES }
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) { trySend(connected()) }
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) { trySend(connected()) }
        }
        trySend(connected())
        audio.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        awaitClose { audio.unregisterAudioDeviceCallback(callback) }
    }.distinctUntilChanged()

    private val battery: Flow<Intent?> = broadcasts(Intent.ACTION_BATTERY_CHANGED, emitSticky = true)

    override val batteryPct: Flow<Int> = battery.map { i ->
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        if (level < 0 || scale <= 0) 100 else level * 100 / scale
    }.distinctUntilChanged()

    override val charging: Flow<Boolean> = battery.map { i ->
        when (i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING, BatteryManager.BATTERY_STATUS_FULL -> true
            else -> false
        }
    }.distinctUntilChanged()

    private fun broadcasts(action: String, emitSticky: Boolean = false): Flow<Intent?> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) { trySend(intent) }
        }
        val sticky = ContextCompat.registerReceiver(
            context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        if (emitSticky) trySend(sticky)
        awaitClose { context.unregisterReceiver(receiver) }
    }

    private fun calendarGranted() =
        context.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Start of the next event in the coming day that has not started yet, or null. */
    private fun queryNextEventStart(): Long? = try {
        val now = clock()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(now.toString()).appendPath((now + EVENT_LOOKAHEAD_MS).toString()).build()
        context.contentResolver.query(
            uri, arrayOf(CalendarContract.Instances.BEGIN),
            "${CalendarContract.Instances.ALL_DAY} = 0", null, "${CalendarContract.Instances.BEGIN} ASC",
        )?.use { c ->
            var next: Long? = null
            while (c.moveToNext()) {
                val begin = c.getLong(0)
                if (begin >= now) { next = begin; break }
            }
            next
        }
    } catch (_: SecurityException) {
        null
    }

    private companion object {
        val HEADPHONE_TYPES = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID,
        )
        /** AudioDeviceInfo.TYPE_BLE_HEADSET (API 31); minSdk is 30, and an unknown type just never matches. */
        const val TYPE_BLE_HEADSET = 26
    }
}
