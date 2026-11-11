package net.cybercoretech.ghostdeck.widgets.host

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.UserHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class FakeHost(var next: Int = 7) : WidgetHostOps {
    val deleted = mutableListOf<Int>()
    var live: Set<Int> = emptySet()
    override fun allocate(): Int = next
    override fun delete(id: Int) { deleted += id }
    override fun allocatedIds(): Set<Int> = live
}

private class FakeManager(
    var bindsImmediately: Boolean = true,
    var needsConfigure: Boolean = false,
    var serial: Long = 0L,
    var throwOnBind: Boolean = false,
) : WidgetManagerOps {
    override fun bindIfAllowed(id: Int, user: UserHandle, provider: ComponentName): Boolean {
        if (throwOnBind) throw SecurityException("provider gone")
        return bindsImmediately
    }
    override fun needsConfigure(id: Int): Boolean = needsConfigure
    override fun userSerial(user: UserHandle): Long = serial
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetBindFlowTest {
    private val provider = ComponentName("com.example", "com.example.W")
    private val user: UserHandle = android.os.Process.myUserHandle()

    @Test fun boundWithoutConfigureIsDone() {
        val host = FakeHost()
        val step = WidgetBindFlow(host, FakeManager()).start(provider, user)
        step as BindStep.Done
        assertEquals(7, step.item.appWidgetId)
        assertEquals(provider.flattenToString(), step.item.provider)
        assertTrue(host.deleted.isEmpty())
    }

    @Test fun needsPermissionThenBound() {
        val flow = WidgetBindFlow(FakeHost(), FakeManager(bindsImmediately = false))
        val step = flow.start(provider, user)
        step as BindStep.NeedBindPermission
        assertEquals(AppWidgetManager.ACTION_APPWIDGET_BIND, step.intent.action)
        assertEquals(7, step.intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1))
        assertEquals(
            provider,
            step.intent.getParcelableExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, ComponentName::class.java),
        )
        assertTrue(flow.onBindResult(true) is BindStep.Done)
    }

    @Test fun cancelledBindDeletesIdAndPlacesNothing() {
        val host = FakeHost()
        val flow = WidgetBindFlow(host, FakeManager(bindsImmediately = false))
        flow.start(provider, user)
        assertEquals(BindStep.Failed(7), flow.onBindResult(false))
        assertEquals(listOf(7), host.deleted)
    }

    @Test fun cancelledConfigureDeletesId() {
        val host = FakeHost()
        val flow = WidgetBindFlow(host, FakeManager(needsConfigure = true))
        assertEquals(BindStep.NeedConfigure(7), flow.start(provider, user))
        assertEquals(BindStep.Failed(7), flow.onConfigureResult(false))
        assertEquals(listOf(7), host.deleted)
    }

    @Test fun configureOkIsDone() {
        val flow = WidgetBindFlow(FakeHost(), FakeManager(needsConfigure = true))
        flow.start(provider, user)
        assertTrue(flow.onConfigureResult(true) is BindStep.Done)
    }

    @Test fun deleteOrphansRemovesIdsNotInLayout() {
        val host = FakeHost().apply { live = setOf(1, 2, 3) }
        val removed = deleteOrphans(host, liveIds = setOf(2), inFlight = emptySet())
        assertEquals(listOf(1, 3), host.deleted.sorted())
        assertEquals(listOf(1, 3), removed.sorted())
    }

    @Test fun inFlightIdIsNotDeleted() {
        val host = FakeHost().apply { live = setOf(1, 2, 3) }
        deleteOrphans(host, liveIds = setOf(2), inFlight = setOf(3))
        assertEquals(listOf(1), host.deleted)
    }

    @Test fun stackMemberIdsKeptWhenPassed() {
        val host = FakeHost().apply { live = setOf(1, 2, 3, 4) }
        deleteOrphans(host, liveIds = setOf(1, 2, 3), inFlight = emptySet())
        assertEquals(listOf(4), host.deleted)
    }

    @Test fun dryRunDeletesNothing() {
        val host = FakeHost().apply { live = setOf(1, 2) }
        val would = deleteOrphans(host, liveIds = emptySet(), inFlight = emptySet(), dryRun = true)
        assertEquals(listOf(1, 2), would.sorted())
        assertTrue(host.deleted.isEmpty())
    }

    @Test fun bindThrowsDeletesId() {
        val host = FakeHost()
        val flow = WidgetBindFlow(host, FakeManager(throwOnBind = true))
        assertEquals(BindStep.Failed(7), flow.start(provider, user))
        assertEquals(listOf(7), host.deleted)
        assertEquals(null, flow.inFlightId)
    }

    @Test fun cancelDeletesInFlightId() {
        val host = FakeHost()
        val flow = WidgetBindFlow(host, FakeManager(bindsImmediately = false))
        flow.start(provider, user)
        assertEquals(7, flow.inFlightId)
        assertEquals(BindStep.Failed(7), flow.cancel())
        assertEquals(listOf(7), host.deleted)
        assertEquals(null, flow.inFlightId)
        assertEquals(BindStep.Failed(null), flow.cancel())
        assertEquals(listOf(7), host.deleted)
    }

    @Test fun configureLaunchFailureCanCancel() {
        val host = FakeHost()
        val flow = WidgetBindFlow(host, FakeManager(needsConfigure = true))
        assertEquals(BindStep.NeedConfigure(7), flow.start(provider, user))
        assertEquals(BindStep.Failed(7), flow.cancel())
        assertEquals(listOf(7), host.deleted)
    }

    @Test fun idStaysInFlightUntilPlaced() {
        val host = FakeHost().apply { live = setOf(7) }
        val flow = WidgetBindFlow(host, FakeManager())
        flow.start(provider, user) as BindStep.Done
        assertEquals(7, flow.inFlightId)
        deleteOrphans(host, liveIds = emptySet(), inFlight = setOfNotNull(flow.inFlightId))
        assertTrue(host.deleted.isEmpty())
        flow.placed(7)
        assertEquals(null, flow.inFlightId)
        assertEquals(listOf(7), deleteOrphans(host, emptySet(), setOfNotNull(flow.inFlightId), dryRun = true))
    }

    @Test fun startTwiceDeletesPreviousInFlightId() {
        val host = FakeHost()
        val flow = WidgetBindFlow(host, FakeManager(bindsImmediately = false))
        flow.start(provider, user)
        host.next = 8
        flow.start(provider, user)
        assertEquals(listOf(7), host.deleted)
        assertEquals(8, flow.inFlightId)
    }
}
