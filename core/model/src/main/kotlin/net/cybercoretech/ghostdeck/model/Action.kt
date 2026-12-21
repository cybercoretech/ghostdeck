package net.cybercoretech.ghostdeck.model

/**
 * The one action type shared by every input (parent spec §2a L3): the Command Bar now, gestures and the radial
 * menu from M5. M3a's cases plus M3b's dial, SMS and contacts row; M3c adds handoff. Not serialised: the config keeps [ItemAction].
 */
sealed interface Action

data class OpenApp(val app: AppKey) : Action
data class OpenShortcut(val packageName: String, val shortcutId: String, val userSerial: Long, val label: String) : Action
data class SetTimer(val seconds: Int, val label: String? = null) : Action
data class SetAlarm(val hour: Int, val minute: Int) : Action
data class OpenSettings(val target: SettingsTarget) : Action
data class WebSearch(val text: String) : Action
data class CopyText(val text: String) : Action
/** Opens the dialer with [number]; never places the call (no CALL_PHONE). */
data class Dial(val number: String) : Action
/** Opens the SMS app with [body] written to [number]; never sends it (no SMS permission). */
data class Sms(val number: String, val body: String) : Action
/** The "Allow contacts search" row: home asks for READ_CONTACTS. Not an intent. */
data object AllowContactsSearch : Action
/** AI Handoff (Layer 0): opens [packageName] with [text]; the app decides what to do, nothing is sent by Ghostdeck. */
data class Handoff(val packageName: String, val text: String, val processText: Boolean) : Action
/** Context Decks (M4): a manual switch, a pin, ending a pin, and the deck sheet ("why"). Handled by home, not an intent. */
data class SwitchDeck(val deckId: String) : Action
data class PinDeck(val deckId: String, val until: PinUntil) : Action
data object Unpin : Action
data object ShowDeckWhy : Action

/** A system settings panel or screen, or Ghostdeck's own settings. */
enum class SettingsTarget {
    INTERNET_PANEL, WIFI_PANEL, VOLUME_PANEL, NFC_PANEL,
    BLUETOOTH, BATTERY, DND, DISPLAY, SOUND, LOCATION, APPS, STORAGE, GHOSTDECK,
}

/** The swipe-up action as an [Action]; the shortcut list has no single action, so it maps to null. */
fun ItemAction.toAction(): Action? = when (this) {
    is LaunchApp -> OpenApp(app)
    is LaunchShortcut -> OpenShortcut(packageName, shortcutId, userSerial, shortcutId)
    ShowShortcuts -> null
}
