package net.cybercoretech.ghostdeck.commandbar

import android.app.AppOpsManager
import android.app.Application
import android.app.usage.UsageStatsManager
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowUsageStatsManager.UsageStatsBuilder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UsageAccessTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_000 * day

    private fun allow() = shadowOf(app.getSystemService(AppOpsManager::class.java))
        .setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, AppOpsManager.MODE_ALLOWED)

    @Test fun readWithoutAccessReturnsNull() {
        // A phone's default for this op is MODE_DEFAULT (Robolectric's is allowed): only MODE_ALLOWED counts as granted.
        shadowOf(app.getSystemService(AppOpsManager::class.java))
            .setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, AppOpsManager.MODE_DEFAULT)
        val access = UsageAccess(app)
        assertFalse(access.granted())
        assertNull(access.read(now))
    }

    @Test fun readKeepsDaysWithAMinuteOfUse() {
        allow()
        val usm = shadowOf(app.getSystemService(UsageStatsManager::class.java))
        val noon1 = now - 2 * day + day / 2
        val noon2 = now - day + day / 2
        usm.addUsageStats(UsageStatsManager.INTERVAL_DAILY, UsageStatsBuilder.newBuilder().setPackageName("p.a")
            .setFirstTimeStamp(noon1).setLastTimeStamp(noon1 + 1000).setTotalTimeInForeground(120_000).build())
        usm.addUsageStats(UsageStatsManager.INTERVAL_DAILY, UsageStatsBuilder.newBuilder().setPackageName("p.a")
            .setFirstTimeStamp(noon2).setLastTimeStamp(noon2 + 1000).setTotalTimeInForeground(10_000).build())
        val start1 = Instant.ofEpochMilli(noon1).atZone(ZoneId.systemDefault()).toLocalDate().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(mapOf("p.a" to listOf(start1)), UsageAccess(app).read(now))
    }
}
