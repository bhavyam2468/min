package dev.bhavyam.min.modules.systemsettings

import android.content.Intent
import android.provider.Settings
import dev.bhavyam.min.icons.Icons
import java.util.concurrent.Executor

/**
 * The phone's settings pages that every Android (12+) can open directly, with the everyday words
 * for each. Android doesn't let other apps search its own settings index, so this is the list.
 * Pages that are about how the phone is (battery, storage, Wi-Fi…) say it, from [PhoneState], read
 * on [background]; each new reading runs [changed].
 */
internal class SettingsCatalog(private val background: Executor, private val changed: () -> Unit) {

    private fun s(action: String, title: String, vararg words: String, glyph: Icons.Icon = Icons.sliders, state: (() -> String?)? = null) =
        SystemSetting(action, title, words.toList(), glyph, state = reading(state))

    /** A quick panel that floats over the current screen, with the full settings page as its second action. */
    private fun panel(panel: String, fullPage: String, title: String, vararg words: String, glyph: Icons.Icon = Icons.sliders, state: (() -> String?)? = null) =
        SystemSetting(panel, title, words.toList(), glyph, fullPage, reading(state))

    private fun reading(read: (() -> String?)?) = read?.let { Reading(it, background, changed) }

    fun all(phone: PhoneState) = listOf(
        s(Settings.ACTION_SETTINGS, "Settings", "phone settings", "system"),
        panel(Settings.Panel.ACTION_WIFI, Settings.ACTION_WIFI_SETTINGS, "Wi-Fi", "wifi", "wireless", "hotspot", glyph = Icons.wifi, state = phone::wifi),
        panel(Settings.Panel.ACTION_INTERNET_CONNECTIVITY, Settings.ACTION_WIRELESS_SETTINGS, "Internet", "network & internet", "connections", "network", "mobile data", "online", glyph = Icons.globe, state = phone::internet),
        panel(Settings.Panel.ACTION_VOLUME, Settings.ACTION_SOUND_SETTINGS, "Volume", "sound", "ringer", "media volume", "silent", "vibrate", glyph = Icons.volume, state = phone::sound),
        s(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth", "pair", "headphones", "earbuds", glyph = Icons.bluetooth, state = phone::bluetooth),
        s(Settings.ACTION_AIRPLANE_MODE_SETTINGS, "Airplane mode", "flight mode", "aeroplane", state = phone::airplane),
        s(Settings.ACTION_DATA_ROAMING_SETTINGS, "Mobile network", "roaming", "sim", "carrier"),
        s(Settings.ACTION_DATA_USAGE_SETTINGS, "Data usage", "mobile data", "data saver"),
        s(Settings.ACTION_VPN_SETTINGS, "VPN"),
        panel(Settings.Panel.ACTION_NFC, Settings.ACTION_NFC_SETTINGS, "NFC", "contactless", state = phone::nfc),
        s(Settings.ACTION_NFC_PAYMENT_SETTINGS, "Tap & pay", "contactless payments"),
        s(Settings.ACTION_CAST_SETTINGS, "Cast", "screen mirroring", "smart view", "chromecast"),
        s(Settings.ACTION_DISPLAY_SETTINGS, "Display", "brightness", "screen", "dark mode", "font size"),
        s(Settings.ACTION_NIGHT_DISPLAY_SETTINGS, "Night light", "eye comfort", "blue light"),
        s(Settings.ACTION_AUTO_ROTATE_SETTINGS, "Auto-rotate", "rotation", "screen rotation"),
        s(Settings.ACTION_DREAM_SETTINGS, "Screen saver", "daydream"),
        s(Settings.ACTION_SOUND_SETTINGS, "Sound", "ringtone", "vibration"),
        s(Intent.ACTION_POWER_USAGE_SUMMARY, "Battery", "charge", "charging", "battery usage", "power", glyph = Icons.battery, state = phone::battery),
        s(Settings.ACTION_BATTERY_SAVER_SETTINGS, "Battery saver", "power saving", "battery"),
        s(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, "Battery optimisation", "background usage", "optimization"),
        s(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, "Notification access"),
        s(Settings.ACTION_APPLICATION_SETTINGS, "Apps", "applications", "app settings"),
        s(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS, "All apps", "installed apps", "uninstall"),
        s(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, "Default apps", "default browser", "default launcher"),
        s(Settings.ACTION_USAGE_ACCESS_SETTINGS, "Usage access"),
        s(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "Display over other apps", "overlay", "draw over"),
        s(Settings.ACTION_MANAGE_WRITE_SETTINGS, "Modify system settings"),
        s(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "Install unknown apps", "apk", "sideload"),
        s(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION, "All files access", "storage permission"),
        s(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "Alarms & reminders"),
        s(Settings.ACTION_LOCALE_SETTINGS, "Language", "languages", "locale"),
        s(Settings.ACTION_INPUT_METHOD_SETTINGS, "Keyboard", "input method", "gboard", "typing"),
        s(Settings.ACTION_VOICE_INPUT_SETTINGS, "Voice input", "speech", "assistant"),
        s(Settings.ACTION_DATE_SETTINGS, "Date & time", "time zone", "clock"),
        s(Settings.ACTION_ACCESSIBILITY_SETTINGS, "Accessibility", "talkback", "magnification"),
        s(Settings.ACTION_CAPTIONING_SETTINGS, "Captions", "subtitles"),
        s(Settings.ACTION_PRIVACY_SETTINGS, "Privacy", "permissions"),
        s(Settings.ACTION_SECURITY_SETTINGS, "Security", "lock screen", "screen lock", "password", "pin"),
        s(Settings.ACTION_BIOMETRIC_ENROLL, "Fingerprint & face", "biometrics", "face unlock"),
        s(Settings.ACTION_LOCATION_SOURCE_SETTINGS, "Location", "gps", glyph = Icons.pin, state = phone::location),
        s(Settings.ACTION_INTERNAL_STORAGE_SETTINGS, "Storage", "space", "free up space", "free space", glyph = Icons.drive, state = phone::storage),
        s(Settings.ACTION_DEVICE_INFO_SETTINGS, "About phone", "android version", "build number", "model", "device", state = phone::device),
        s(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, "Developer options", "usb debugging", "adb"),
        s(Settings.ACTION_SYNC_SETTINGS, "Accounts", "sync", "google account"),
        s(Settings.ACTION_PRINT_SETTINGS, "Printing", "printer"),
        s(Settings.ACTION_QUICK_ACCESS_WALLET_SETTINGS, "Wallet", "cards"),
        s(Settings.ACTION_HOME_SETTINGS, "Home app", "launcher"),
    )
}
