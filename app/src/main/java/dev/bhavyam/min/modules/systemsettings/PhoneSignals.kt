package dev.bhavyam.min.modules.systemsettings

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.Network
import android.provider.Settings
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.signals.Signal

/**
 * What the phone itself puts in home's corner: its hotspot on, no internet, headphones on, an app
 * listening through the microphone. None of it needs a permission.
 */
internal class PhoneSignals(private val host: ModuleHost) {

    private val audio = host.context.getSystemService(AudioManager::class.java)

    init {
        watchHotspot()
        watchInternet()
        watchHeadphones()
        watchMicrophone()
    }

    private fun watchHotspot() {
        // Android tells everyone, though it names it only in its own source; the last one is kept for whoever asks.
        host.context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.getIntExtra(HOTSPOT_STATE, 0) == HOTSPOT_ON) {
                    host.signals.raise(Signal(HOTSPOT, Signal.Rank.Hotspot, Icons.hotspot, "Hotspot", opens = true) { from, view ->
                        val page = Intent(HOTSPOT_PAGE).takeIf { it.resolveActivity(from.packageManager) != null }
                        Launch.start(from, view, page ?: Intent(Settings.ACTION_WIRELESS_SETTINGS), TAG)
                    })
                } else {
                    host.signals.drop(HOTSPOT)
                }
            }
        }, IntentFilter(HOTSPOT_CHANGED))
    }

    private fun watchInternet() {
        val connectivity = host.context.getSystemService(ConnectivityManager::class.java)
        val gone = Runnable {
            host.signals.raise(Signal(OFFLINE, Signal.Rank.Offline, Icons.offline, "No internet", isOn = false, opens = true) { from, view ->
                Launch.start(from, view, Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY), TAG)
            })
        }
        connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                host.main.removeCallbacks(gone)
                host.signals.drop(OFFLINE)
            }

            override fun onLost(network: Network) {
                host.main.postDelayed(gone, OFFLINE_AFTER_MS)
            }
        }, host.main)
        if (connectivity.activeNetwork == null) host.main.postDelayed(gone, OFFLINE_AFTER_MS)
    }

    private fun watchHeadphones() = audio.registerAudioDeviceCallback(object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<AudioDeviceInfo>) = look()
        override fun onAudioDevicesRemoved(removed: Array<AudioDeviceInfo>) = look()

        private fun look() {
            val on = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type in HEADPHONE_KINDS }
            if (on == null) return host.signals.drop(HEADPHONES)
            val name = if (on.type in WIRED_KINDS) "Headphones" else on.productName.toString()
            host.signals.raise(Signal(HEADPHONES, Signal.Rank.Headphones, Icons.headphones, name, opens = true) { from, view ->
                Launch.start(from, view, Intent(Settings.ACTION_BLUETOOTH_SETTINGS), TAG)
            })
        }
    }, host.main)

    private fun watchMicrophone() = audio.registerAudioRecordingCallback(object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(now: List<AudioRecordingConfiguration>) {
            // Typing by voice and the assistant's own listening are no news.
            val listening = now.any { !it.isClientSilenced && it.clientAudioSource != MediaRecorder.AudioSource.VOICE_RECOGNITION && it.clientAudioSource != HOTWORD }
            if (listening) host.signals.raise(Signal(MICROPHONE, Signal.Rank.Microphone, Icons.microphone, "Microphone on")) else host.signals.drop(MICROPHONE)
        }
    }, host.main)

    private companion object {
        const val HOTSPOT = "hotspot"
        const val OFFLINE = "offline"
        const val HEADPHONES = "headphones"
        const val MICROPHONE = "microphone"

        const val HOTSPOT_CHANGED = "android.net.wifi.WIFI_AP_STATE_CHANGED"
        const val HOTSPOT_STATE = "wifi_state"
        const val HOTSPOT_ON = 13
        const val HOTSPOT_PAGE = "android.settings.TETHER_SETTINGS"

        /** MediaRecorder's own number for "listening for its name". */
        const val HOTWORD = 1999

        /** Between two networks there is often none for a moment: only a longer gap counts. */
        const val OFFLINE_AFTER_MS = 5_000L

        val WIRED_KINDS = intArrayOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET)
        val HEADPHONE_KINDS = WIRED_KINDS + intArrayOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET)
        const val TAG = "min/phone"
    }
}
