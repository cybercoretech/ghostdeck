package net.cybercoretech.ghostdeck.commandbar

import android.app.Application
import android.app.SearchManager
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.provider.AlarmClock
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import net.cybercoretech.ghostdeck.home.FakeLauncher
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.CopyText
import net.cybercoretech.ghostdeck.model.OpenApp
import net.cybercoretech.ghostdeck.model.OpenSettings
import net.cybercoretech.ghostdeck.model.SetAlarm
import net.cybercoretech.ghostdeck.model.SetTimer
import net.cybercoretech.ghostdeck.model.SettingsTarget
import net.cybercoretech.ghostdeck.model.WebSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ActionRunnerTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val launcher = FakeLauncher()
    private val runner = ActionRunner(app, launcher)

    /** Makes [action] resolvable, as the clock app, a browser or Settings would on a phone. */
    private fun handles(action: String) {
        shadowOf(app.packageManager).addResolveInfoForIntent(
            Intent(action),
            ResolveInfo().apply { activityInfo = ActivityInfo().apply { packageName = "com.handler"; name = "com.handler.Main" } },
        )
    }

    private fun started(): Intent = shadowOf(app).nextStartedActivity

    @Test fun timerIntent() {
        handles(AlarmClock.ACTION_SET_TIMER)
        assertTrue(runner.run(SetTimer(600), null))
        val i = started()
        assertEquals(AlarmClock.ACTION_SET_TIMER, i.action)
        assertEquals(600, i.getIntExtra(AlarmClock.EXTRA_LENGTH, -1))
    }

    @Test fun alarmIntent() {
        handles(AlarmClock.ACTION_SET_ALARM)
        assertTrue(runner.run(SetAlarm(6, 30), null))
        val i = started()
        assertEquals(AlarmClock.ACTION_SET_ALARM, i.action)
        assertEquals(6, i.getIntExtra(AlarmClock.EXTRA_HOUR, -1))
        assertEquals(30, i.getIntExtra(AlarmClock.EXTRA_MINUTES, -1))
    }

    @Test fun webSearchIntent() {
        handles(Intent.ACTION_WEB_SEARCH)
        assertTrue(runner.webSearchAvailable())
        assertTrue(runner.run(WebSearch("ramen"), null))
        assertEquals("ramen", started().getStringExtra(SearchManager.QUERY))
    }

    @Test fun bluetoothSettings() {
        handles(Settings.ACTION_BLUETOOTH_SETTINGS)
        assertTrue(runner.run(OpenSettings(SettingsTarget.BLUETOOTH), null))
        assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, started().action)
    }

    @Test fun copyTextPutsItOnTheClipboard() {
        assertTrue(runner.run(CopyText("322"), null))
        val clip = app.getSystemService(ClipboardManager::class.java).primaryClip!!
        assertEquals("322", clip.getItemAt(0).text.toString())
    }

    @Test fun openAppGoesThroughTheLauncher() {
        val k = AppKey("com.signal", "com.signal.Main", 0)
        assertTrue(runner.run(OpenApp(k), null))
        assertEquals(listOf(k), launcher.launched)
    }

    @Test fun nothingHandlesItReturnsFalse() {
        assertFalse(runner.webSearchAvailable())
        assertFalse(runner.run(WebSearch("x"), null))
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test fun dialOpensTheDialerWithTheNumber() {
        val intent = Intent(Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", "+1 555 0101", null))
        shadowOf(app.packageManager).addResolveInfoForIntent(
            intent, ResolveInfo().apply { activityInfo = ActivityInfo().apply { packageName = "com.dialer"; name = "com.dialer.Main" } },
        )
        assertTrue(runner.run(net.cybercoretech.ghostdeck.model.Dial("+1 555 0101"), null))
        val i = started()
        assertEquals(Intent.ACTION_DIAL, i.action)
        assertEquals("tel", i.data?.scheme)
        assertEquals("+1 555 0101", i.data?.schemeSpecificPart)
    }

    @Test fun smsCarriesTheBody() {
        val intent = Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:" + android.net.Uri.encode("555 0101")))
        shadowOf(app.packageManager).addResolveInfoForIntent(
            intent, ResolveInfo().apply { activityInfo = ActivityInfo().apply { packageName = "com.sms"; name = "com.sms.Main" } },
        )
        assertTrue(runner.run(net.cybercoretech.ghostdeck.model.Sms("555 0101", "I'm late"), null))
        val i = started()
        assertEquals(Intent.ACTION_SENDTO, i.action)
        assertEquals("smsto", i.data?.scheme)
        assertEquals("I'm late", i.getStringExtra("sms_body"))
    }

    @Test fun allowContactsIsNotAnIntent() {
        assertFalse(runner.run(net.cybercoretech.ghostdeck.model.AllowContactsSearch, null))
        assertNull(shadowOf(app).nextStartedActivity)
    }

    private fun handlesText(action: String, pkg: String) {
        shadowOf(app.packageManager).addResolveInfoForIntent(
            Intent(action).setType("text/plain").setPackage(pkg),
            ResolveInfo().apply { activityInfo = ActivityInfo().apply { packageName = pkg; name = "$pkg.Share" } },
        )
    }

    @Test fun handoffUsesProcessTextWhenSupported() {
        handlesText(Intent.ACTION_PROCESS_TEXT, "com.anthropic.claude")
        assertTrue(runner.run(net.cybercoretech.ghostdeck.model.Handoff("com.anthropic.claude", "hi", processText = true), null))
        val i = started()
        assertEquals(Intent.ACTION_PROCESS_TEXT, i.action)
        assertEquals("com.anthropic.claude", i.`package`)
        assertEquals("hi", i.getStringExtra(Intent.EXTRA_PROCESS_TEXT))
        assertTrue(i.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false))
        assertTrue(i.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test fun handoffFallsBackToSend() {
        handlesText(Intent.ACTION_SEND, "com.openai.chatgpt")
        assertTrue(runner.run(net.cybercoretech.ghostdeck.model.Handoff("com.openai.chatgpt", "hi", processText = false), null))
        val i = started()
        assertEquals(Intent.ACTION_SEND, i.action)
        assertEquals("text/plain", i.type)
        assertEquals("com.openai.chatgpt", i.`package`)
        assertEquals("hi", i.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test fun handoffIntentCarriesTheWholeText() {
        handlesText(Intent.ACTION_SEND, "com.openai.chatgpt")
        val text = "x".repeat(5_000) + "\nlast line"
        assertTrue(runner.run(net.cybercoretech.ghostdeck.model.Handoff("com.openai.chatgpt", text, processText = false), null))
        assertEquals(text, started().getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test fun missingHandoffTargetReturnsFalse() {
        assertFalse(runner.run(net.cybercoretech.ghostdeck.model.Handoff("gone.app", "hi", processText = false), null))
    }
}
