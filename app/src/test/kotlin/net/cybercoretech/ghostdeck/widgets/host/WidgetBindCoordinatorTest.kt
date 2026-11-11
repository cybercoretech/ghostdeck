package net.cybercoretech.ghostdeck.widgets.host

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.UserHandle
import net.cybercoretech.ghostdeck.model.AppWidgetItem
import net.cybercoretech.ghostdeck.testutil.FakeHostOps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetBindCoordinatorTest {
    private val user: UserHandle = android.os.Process.myUserHandle()
    private val entry = ProviderEntry(ComponentName("com.example", "com.example.W"), user, "W", 3 to 2, 0, appLabel = "Example", userSerial = 0)

    private class Manager(var binds: Boolean = true, var configure: Boolean = false) : WidgetManagerOps {
        override fun bindIfAllowed(id: Int, user: UserHandle, provider: ComponentName) = binds
        override fun needsConfigure(id: Int) = configure
        override fun userSerial(user: UserHandle) = 0L
    }

    private val host = FakeHostOps()
    private val manager = Manager()
    private val flow = WidgetBindFlow(host, manager)
    private val bindIntents = mutableListOf<Intent>()
    private val configured = mutableListOf<Int>()
    private val added = mutableListOf<Triple<AppWidgetItem, Int, Int>>()
    private var commit: ((Boolean) -> Unit)? = null
    private var launchThrows = false
    private val failures = mutableListOf<String>()

    private fun coordinator() = WidgetBindCoordinator(
        flow,
        launchBind = { if (launchThrows) throw android.content.ActivityNotFoundException() else bindIntents += it },
        launchConfigure = { if (launchThrows) throw SecurityException() else configured += it },
        addWidget = { item, sx, sy, done -> added += Triple(item, sx, sy); commit = done },
        onFailed = { failures += it },
    )

    @Test fun permissionThenConfigureThenDoneAddsAtTheProvidersMinSpan() {
        manager.binds = false
        manager.configure = true
        val c = coordinator()
        c.start(entry)
        assertEquals(AppWidgetManager.ACTION_APPWIDGET_BIND, bindIntents.single().action)
        assertTrue(c.busy)
        manager.binds = true
        c.onBindResult(true)
        assertEquals(listOf(100), configured)
        c.onConfigureResult(true)
        val (item, sx, sy) = added.single()
        assertEquals(100, item.appWidgetId)
        assertEquals(6 to 4, sx to sy) // 3x2 cells, in half-cell units
        assertTrue("the id is protected until the save is done", c.busy && flow.inFlightId == 100)
        commit!!(true)
        assertNull(flow.inFlightId)
        assertFalse(c.busy)
        assertTrue(host.deleted.isEmpty())
    }

    @Test fun anAddThatDidNotSaveGivesTheIdBack() {
        val c = coordinator()
        c.start(entry)
        commit!!(false)
        assertEquals(listOf(100), host.deleted)
        assertFalse(c.busy)
    }

    @Test fun aSecondBindIsRefusedWhileOneIsInFlight() {
        manager.binds = false
        val c = coordinator()
        c.start(entry)
        c.start(entry)
        assertEquals("the pending id was not cancelled for a new one", 1, bindIntents.size)
        assertTrue(host.deleted.isEmpty())
    }

    @Test fun deniedPermissionDeletesTheId() {
        manager.binds = false
        val c = coordinator()
        c.start(entry)
        c.onBindResult(false)
        assertEquals(listOf(100), host.deleted)
        assertFalse(c.busy)
        assertTrue(added.isEmpty())
    }

    @Test fun aLaunchThatThrowsCancelsAndSaysSo() {
        manager.binds = false
        launchThrows = true
        val c = coordinator()
        c.start(entry)
        assertEquals(listOf(100), host.deleted)
        assertFalse(c.busy)
        assertEquals(1, failures.size)
    }

    @Test fun aResultAfterProcessDeathIsIgnored() {
        // A new process: the flow knows nothing, the system still delivers the old result.
        val c = coordinator()
        c.onBindResult(true)
        c.onConfigureResult(true)
        assertTrue(added.isEmpty() && host.deleted.isEmpty() && failures.isEmpty())
    }

    @Test fun pendingSpanSurvivesARecreatedActivity() {
        manager.binds = false
        val first = coordinator()
        first.start(entry)
        val saved = first.pendingSpan
        manager.binds = true
        val second = coordinator().also { it.restore(saved) }
        second.onBindResult(true)
        assertEquals(6 to 4, added.single().second to added.single().third)
    }
}
