package net.cybercoretech.ghostdeck.tiles

import android.content.Context
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TileSourcesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun systemInfoHasNoAddresses() {
        val names = SystemInfo::class.java.declaredFields.filter { !it.isSynthetic && !it.name.startsWith("$") }.map { it.name }.toSet()
        assertEquals(
            setOf("batteryPct", "charging", "storageUsed", "storageFree", "ramUsed", "ramTotal", "uptimeMs", "network"),
            names,
        )
        names.map { it.lowercase() }.forEach { n ->
            assertFalse("field $n", listOf("ip", "ssid", "mac", "address", "host").any { n.contains(it) })
        }
    }

    @Test fun networkKindFromCapabilities() {
        fun caps(vararg t: Int): NetworkCapabilities {
            val c = NetworkCapabilities::class.java.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
            t.forEach { shadowOf(c).addTransportType(it) }
            return c
        }
        assertEquals(NetworkKind.WIFI, networkKindOf(caps(NetworkCapabilities.TRANSPORT_WIFI)))
        assertEquals(NetworkKind.CELLULAR, networkKindOf(caps(NetworkCapabilities.TRANSPORT_CELLULAR)))
        assertEquals(NetworkKind.NONE, networkKindOf(null))
        assertEquals(NetworkKind.NONE, networkKindOf(caps()))
    }

    @Test fun systemInfoEmitsWhenOffline() = runBlocking {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        context.sendStickyBroadcast(
            android.content.Intent(android.content.Intent.ACTION_BATTERY_CHANGED)
                .putExtra(android.os.BatteryManager.EXTRA_LEVEL, 50).putExtra(android.os.BatteryManager.EXTRA_SCALE, 100),
        )
        shadowOf(cm).setActiveNetworkInfo(null)
        shadowOf(cm).setDefaultNetworkActive(false)
        val info = kotlinx.coroutines.withTimeout(5_000) { AndroidTileSources(context).system.first() }
        assertEquals(NetworkKind.NONE, info.network)
    }

    @Test fun eventFlowEmptyWithoutPermission() = runBlocking {
        val sources = AndroidTileSources(context)
        assertFalse(sources.calendarGranted())
        assertNull(sources.nextEvent.first())
    }
}
