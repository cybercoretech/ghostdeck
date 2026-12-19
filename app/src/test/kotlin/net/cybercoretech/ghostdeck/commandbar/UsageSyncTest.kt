package net.cybercoretech.ghostdeck.commandbar

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import net.cybercoretech.ghostdeck.data.SignalsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UsageSyncTest {
    @get:Rule val tmp = TemporaryFolder()
    private var now = 10L * 24 * 60 * 60 * 1000
    private var granted = true
    private var enabled = true
    private var reads = 0
    private val recorder by lazy { SignalsRecorder(SignalsStore(File(tmp.root, "s")), Dispatchers.Unconfined, CoroutineScope(Dispatchers.Unconfined), clock = { now }) }
    private val sync by lazy { UsageSync(
        granted = { granted },
        read = { t -> reads++; mapOf("p" to listOf(t)) },
        recorder = recorder,
        enabled = { enabled },
        clock = { now },
    ) }

    @Test fun readsAtMostEvery15Minutes() {
        sync.onBarOpened()
        now += 5 * 60_000
        sync.onBarOpened()
        assertEquals(1, reads)
        now += 11 * 60_000
        sync.onBarOpened()
        assertEquals(2, reads)
    }

    @Test fun revokedAccessDropsUsageOnNextSync() {
        sync.onBarOpened()
        assertTrue(recorder.signals.value.usage.isNotEmpty())
        granted = false
        sync.onResume()
        assertTrue(recorder.signals.value.usage.isEmpty())
    }

    @Test fun switchedOffDropsUsage() {
        sync.onBarOpened()
        enabled = false
        sync.onBarOpened()
        assertTrue(recorder.signals.value.usage.isEmpty())
        assertEquals(1, reads)
    }
}
