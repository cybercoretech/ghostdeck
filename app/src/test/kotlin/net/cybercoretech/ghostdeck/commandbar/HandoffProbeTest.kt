package net.cybercoretech.ghostdeck.commandbar

import android.app.Application
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import androidx.test.core.app.ApplicationProvider
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.AppKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HandoffProbeTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private fun entry(pkg: String, label: String = pkg, profile: ProfileKind = ProfileKind.PERSONAL, serial: Long = 0) =
        AppEntry(AppKey(pkg, "$pkg.Main", serial), label, profile)

    private fun handles(action: String, pkg: String) {
        shadowOf(app.packageManager).addResolveInfoForIntent(
            Intent(action).setType("text/plain"),
            ResolveInfo().apply { activityInfo = ActivityInfo().apply { packageName = pkg; name = "$pkg.Share" } },
        )
    }

    @Test fun sendTextAppsAreTargets() {
        handles(Intent.ACTION_SEND, "com.anthropic.claude")
        val targets = HandoffProbe(app).targets(listOf(entry("com.anthropic.claude", "Claude"), entry("org.notes")))
        assertEquals(1, targets.size)
        assertEquals("Claude", targets[0].app.label)
        assertEquals(listOf("claude"), targets[0].aliases)
        assertFalse(targets[0].processText)
    }

    @Test fun processTextIsDetected() {
        handles(Intent.ACTION_SEND, "com.openai.chatgpt")
        handles(Intent.ACTION_PROCESS_TEXT, "com.openai.chatgpt")
        val t = HandoffProbe(app).targets(listOf(entry("com.openai.chatgpt", "ChatGPT"))).single()
        assertTrue(t.processText)
        assertEquals(listOf("chatgpt", "gpt"), t.aliases)
    }

    @Test fun workProfileAndSelfAreSkipped() {
        handles(Intent.ACTION_SEND, "com.chat")
        handles(Intent.ACTION_SEND, app.packageName)
        val targets = HandoffProbe(app).targets(listOf(
            entry("com.chat", profile = ProfileKind.WORK, serial = 10),
            entry(app.packageName),
        ))
        assertTrue(targets.isEmpty())
    }

    @Test fun forgetReprobes() {
        val probe = HandoffProbe(app)
        val apps = listOf(entry("com.late"))
        assertTrue(probe.targets(apps).isEmpty())
        handles(Intent.ACTION_SEND, "com.late")
        assertTrue(probe.targets(apps).isEmpty())
        probe.forget("com.late")
        assertEquals(1, probe.targets(apps).size)
    }
}
