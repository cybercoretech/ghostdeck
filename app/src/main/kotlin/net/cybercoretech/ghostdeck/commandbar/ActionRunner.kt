package net.cybercoretech.ghostdeck.commandbar

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import androidx.core.net.toUri
import android.provider.AlarmClock
import android.provider.Settings
import android.util.Log
import net.cybercoretech.ghostdeck.model.Action
import net.cybercoretech.ghostdeck.model.AllowContactsSearch
import net.cybercoretech.ghostdeck.model.PinDeck
import net.cybercoretech.ghostdeck.model.ShowDeckWhy
import net.cybercoretech.ghostdeck.model.SwitchDeck
import net.cybercoretech.ghostdeck.model.Unpin
import net.cybercoretech.ghostdeck.model.Dial
import net.cybercoretech.ghostdeck.model.Handoff
import net.cybercoretech.ghostdeck.model.Sms
import net.cybercoretech.ghostdeck.model.CopyText
import net.cybercoretech.ghostdeck.model.ItemIds
import net.cybercoretech.ghostdeck.model.OpenApp
import net.cybercoretech.ghostdeck.model.OpenSettings
import net.cybercoretech.ghostdeck.model.OpenShortcut
import net.cybercoretech.ghostdeck.model.SetAlarm
import net.cybercoretech.ghostdeck.model.SetTimer
import net.cybercoretech.ghostdeck.model.SettingsTarget
import net.cybercoretech.ghostdeck.model.ShortcutItem
import net.cybercoretech.ghostdeck.model.WebSearch
import net.cybercoretech.ghostdeck.platform.AppLauncher

private const val TAG = "Ghostdeck"

/**
 * Runs an [Action] with Android intents (design §5.3). Ghostdeck never does the work itself: the clock app sets
 * the timer, a browser searches the web. [SettingsTarget.GHOSTDECK] is home's own route, so it returns false here.
 */
class ActionRunner(private val context: Context, private val launcher: AppLauncher) {
    /** Returns false when nothing on the phone handles the action. */
    fun run(action: Action, bounds: Rect?): Boolean = when (action) {
        is OpenApp -> { launcher.launch(action.app, bounds); true }
        is OpenShortcut -> {
            launcher.launchShortcut(ShortcutItem(ItemIds.new(), action.packageName, action.shortcutId, action.userSerial, action.label), bounds)
            true
        }
        is SetTimer -> start(
            Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, action.seconds).putExtra(AlarmClock.EXTRA_SKIP_UI, false),
        )
        is SetAlarm -> start(
            Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, action.hour).putExtra(AlarmClock.EXTRA_MINUTES, action.minute),
        )
        is WebSearch -> start(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, action.text))
        is OpenSettings -> settingsIntent(action.target)?.let(::start) ?: false
        // Opens the dialer or SMS app only: Ghostdeck never places the call or sends the message.
        is Dial -> start(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", action.number, null)))
        is Sms -> start(Intent(Intent.ACTION_SENDTO, ("smsto:" + Uri.encode(action.number)).toUri()).putExtra("sms_body", action.body))
        // The contacts row is home's own route (a permission request), not an intent.
        AllowContactsSearch -> false
        // Deck actions change home, not another app: home handles them before they reach here (M4).
        is SwitchDeck, is PinDeck, Unpin, ShowDeckWhy -> false
        // Opens the app with the text; the app decides what to do. Ghostdeck itself sends nothing anywhere.
        is Handoff -> start(
            if (action.processText) {
                Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").setPackage(action.packageName)
                    .putExtra(Intent.EXTRA_PROCESS_TEXT, action.text).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
            } else {
                Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(action.packageName).putExtra(Intent.EXTRA_TEXT, action.text)
            },
        )
        is CopyText -> {
            context.getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("Ghostdeck result", action.text))
            true
        }
    }

    fun webSearchAvailable(): Boolean = resolves(Intent(Intent.ACTION_WEB_SEARCH))

    private fun settingsIntent(target: SettingsTarget): Intent? = when (target) {
        SettingsTarget.INTERNET_PANEL -> Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        SettingsTarget.WIFI_PANEL -> Intent(Settings.Panel.ACTION_WIFI)
        SettingsTarget.VOLUME_PANEL -> Intent(Settings.Panel.ACTION_VOLUME)
        SettingsTarget.NFC_PANEL -> Intent(Settings.Panel.ACTION_NFC)
        SettingsTarget.BLUETOOTH -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
        SettingsTarget.BATTERY -> Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
        SettingsTarget.DND -> Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS)
        SettingsTarget.DISPLAY -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
        SettingsTarget.SOUND -> Intent(Settings.ACTION_SOUND_SETTINGS)
        SettingsTarget.LOCATION -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        SettingsTarget.APPS -> Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)
        SettingsTarget.STORAGE -> Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
        SettingsTarget.GHOSTDECK -> null
    }

    private fun resolves(intent: Intent): Boolean = context.packageManager.resolveActivity(intent, 0) != null

    private fun start(intent: Intent): Boolean {
        if (!resolves(intent)) return false
        return try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "no handler for ${intent.action}", e)
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "${intent.action} refused", e)
            false
        }
    }
}
