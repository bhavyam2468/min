package dev.bhavyam.min.modules.systemsettings

import android.app.usage.StorageStatsManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.location.LocationManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.nfc.NfcManager
import android.os.BatteryManager
import android.os.Build
import android.os.storage.StorageManager
import android.provider.Settings
import android.text.format.Formatter
import java.io.IOException

/**
 * How the phone is right now, in a few words, for the settings page it belongs to: battery "84% ·
 * charging, full in 40 min", storage "41 GB free of 128 GB", Wi-Fi "Connected". Read when a row is
 * shown, so it is never stale. Null when the phone won't say, and the row reads "Settings" instead.
 */
internal class PhoneState(private val context: Context) {

    fun battery(): String? {
        val battery = context.getSystemService(BatteryManager::class.java) ?: return null
        val level = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..PERCENT } ?: return null
        if (!battery.isCharging) return "$level%"
        val left = battery.computeChargeTimeRemaining()
        return if (left > 0) "$level% · charging, full in ${duration(left)}" else "$level% · charging"
    }

    fun storage(): String? {
        val stats = context.getSystemService(StorageStatsManager::class.java) ?: return null
        return try {
            val free = stats.getFreeBytes(StorageManager.UUID_DEFAULT)
            val total = stats.getTotalBytes(StorageManager.UUID_DEFAULT)
            "${size(free)} free of ${size(total)}"
        } catch (_: IOException) {
            null
        }
    }

    fun wifi(): String? {
        val wifi = context.getSystemService(WifiManager::class.java) ?: return null
        return when {
            !wifi.isWifiEnabled -> OFF
            transport() == NetworkCapabilities.TRANSPORT_WIFI -> "Connected"
            else -> "On, not connected"
        }
    }

    fun internet(): String? {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val now = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return "Offline"
        val via = when (transport()) {
            NetworkCapabilities.TRANSPORT_WIFI -> "Wi-Fi"
            NetworkCapabilities.TRANSPORT_CELLULAR -> "mobile data"
            NetworkCapabilities.TRANSPORT_ETHERNET -> "ethernet"
            else -> null
        }
        return when {
            !now.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) -> "Connected, no internet"
            via != null -> "Online on $via"
            else -> "Online"
        }
    }

    fun bluetooth(): String? = context.getSystemService(BluetoothManager::class.java)?.adapter?.let { onOff(it.isEnabled) }

    fun nfc(): String? = context.getSystemService(NfcManager::class.java)?.defaultAdapter?.let { onOff(it.isEnabled) }

    fun airplane(): String = onOff(Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0)

    fun location(): String? = context.getSystemService(LocationManager::class.java)?.let { onOff(it.isLocationEnabled) }

    fun sound(): String? {
        val audio = context.getSystemService(AudioManager::class.java) ?: return null
        val ringer = when (audio.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "Silent"
            AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
            else -> "Ring"
        }
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return "$ringer · media ${audio.getStreamVolume(AudioManager.STREAM_MUSIC) * PERCENT / max}%"
    }

    fun device(): String = "${Build.MODEL} · Android ${Build.VERSION.RELEASE}"

    /** How the phone is online now: one of NetworkCapabilities' transports, or -1 when it isn't. */
    private fun transport(): Int {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return NONE
        val now = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return NONE
        return TRANSPORTS.firstOrNull(now::hasTransport) ?: NONE
    }

    private fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)

    private fun onOff(on: Boolean) = if (on) ON else OFF

    /** "1 h 20 min", "40 min". */
    private fun duration(ms: Long): String {
        val minutes = (ms / MINUTE_MS).coerceAtLeast(1)
        val hours = minutes / MINUTES_PER_HOUR
        val rest = minutes % MINUTES_PER_HOUR
        return when {
            hours == 0L -> "$minutes min"
            rest == 0L -> "$hours h"
            else -> "$hours h $rest min"
        }
    }

    private companion object {
        const val ON = "On"
        const val OFF = "Off"
        const val PERCENT = 100
        const val NONE = -1
        const val MINUTE_MS = 60_000L
        const val MINUTES_PER_HOUR = 60L
        val TRANSPORTS = intArrayOf(NetworkCapabilities.TRANSPORT_WIFI, NetworkCapabilities.TRANSPORT_CELLULAR, NetworkCapabilities.TRANSPORT_ETHERNET)
    }
}
