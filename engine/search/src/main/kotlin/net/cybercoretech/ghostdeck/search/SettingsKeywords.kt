package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.model.SettingsTarget

/** What each settings row is called in the bar. */
internal fun settingsTitle(target: SettingsTarget): String = when (target) {
    SettingsTarget.INTERNET_PANEL -> "Internet"
    SettingsTarget.WIFI_PANEL -> "Wi-Fi"
    SettingsTarget.VOLUME_PANEL -> "Volume"
    SettingsTarget.NFC_PANEL -> "NFC"
    SettingsTarget.BLUETOOTH -> "Bluetooth"
    SettingsTarget.BATTERY -> "Battery"
    SettingsTarget.DND -> "Do Not Disturb"
    SettingsTarget.DISPLAY -> "Display"
    SettingsTarget.SOUND -> "Sound"
    SettingsTarget.LOCATION -> "Location"
    SettingsTarget.APPS -> "Apps"
    SettingsTarget.STORAGE -> "Storage"
    SettingsTarget.GHOSTDECK -> "Ghostdeck settings"
}

/** The words that find each settings row, besides its title (design §5.6). */
internal val SETTINGS_KEYWORDS: Map<SettingsTarget, List<String>> = mapOf(
    SettingsTarget.INTERNET_PANEL to listOf("internet", "mobile data", "data"),
    SettingsTarget.WIFI_PANEL to listOf("wifi", "wi-fi", "wlan"),
    SettingsTarget.VOLUME_PANEL to listOf("volume", "ringer"),
    SettingsTarget.NFC_PANEL to listOf("nfc", "tap to pay"),
    SettingsTarget.BLUETOOTH to listOf("bluetooth", "bt", "pair"),
    SettingsTarget.BATTERY to listOf("battery", "battery saver", "power saving"),
    SettingsTarget.DND to listOf("dnd", "do not disturb", "silence"),
    SettingsTarget.DISPLAY to listOf("display", "brightness", "screen"),
    SettingsTarget.SOUND to listOf("sound", "ringtone"),
    SettingsTarget.LOCATION to listOf("location", "gps"),
    SettingsTarget.APPS to listOf("apps settings", "app list", "applications"),
    SettingsTarget.STORAGE to listOf("storage", "space"),
    SettingsTarget.GHOSTDECK to listOf("ghostdeck", "launcher settings", "home settings"),
)
