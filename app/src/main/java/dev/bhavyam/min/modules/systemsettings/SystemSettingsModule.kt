package dev.bhavyam.min.modules.systemsettings

import android.Manifest
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import dev.bhavyam.min.core.Module
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.CatalogProvider
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.settings.Group
import dev.bhavyam.min.settings.Permission
import dev.bhavyam.min.settings.SourcePage
import dev.bhavyam.min.settings.Toggle
import dev.bhavyam.min.signals.Signal

/**
 * The phone's settings pages in search ("wifi", "dark mode", "usb debugging"), the ones this phone
 * has, each saying how the phone is where that applies ("battery": 84% · charging); brightness and
 * every volume with a level to drag; and switches flipped right from their rows: auto-rotate, the
 * ringer, and the two quick switches that can be flipped from here: the flashlight and Do Not Disturb.
 */
object SystemSettingsModule : Module {
    override val id = "systemsettings"
    override val order = 300

    private val ENABLED = Toggle("search_system_settings", "Phone settings and switches", null, true)
    private val WRITE_ACCESS = Permission("write_settings", "Modify system settings", "Set brightness and auto-rotate from search", Manifest.permission.WRITE_SETTINGS)
    private val DND_ACCESS = Permission("dnd", "Do Not Disturb access", "Turn Do Not Disturb on and off from search", Manifest.permission.ACCESS_NOTIFICATION_POLICY)

    override fun install(host: ModuleHost) {
        val dnd = DoNotDisturb(host.context.getSystemService(NotificationManager::class.java), host.main)
        // While it is on, home's corner says so, and a tap there turns it off.
        fun tellDnd() = if (dnd.isOn) {
            host.signals.raise(Signal(dnd.id, Signal.Rank.DoNotDisturb, Icons.moon, dnd.title) { context, view -> dnd.actions[0].run(context, view) })
        } else {
            host.signals.drop(dnd.id)
        }
        host.context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                dnd.forget()
                tellDnd()
                host.refreshSearch()
            }
        }, IntentFilter(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED))
        tellDnd()
        PhoneSignals(host)
        val audio = host.context.getSystemService(AudioManager::class.java)
        // Switched and set right from their rows: brightness, every volume, auto-rotate, the ringer.
        val controls = listOf(
            Brightness(host.context),
            VolumeLevel(audio, AudioManager.STREAM_MUSIC, "Media volume", listOf("volume", "music volume", "sound")),
            VolumeLevel(audio, AudioManager.STREAM_RING, "Ring volume", listOf("volume", "ringtone volume")),
            VolumeLevel(audio, AudioManager.STREAM_NOTIFICATION, "Notification volume", listOf("volume")),
            VolumeLevel(audio, AudioManager.STREAM_ALARM, "Alarm volume", listOf("volume")),
            VolumeLevel(audio, AudioManager.STREAM_VOICE_CALL, "Call volume", listOf("volume", "in-call volume")),
            SystemSwitch.autoRotate(host.context),
            SystemSwitch.ringer(audio),
        )
        var items: List<SearchItem> = listOf(dnd) + controls
        host.background.execute {
            val pm = host.context.packageManager
            val pages = SettingsCatalog(host.background, host::refreshSearch).all(PhoneState(host.context)).filter { pm.resolveActivity(it.intent, PackageManager.MATCH_DEFAULT_ONLY) != null }
            val torch = Torch.find(host.context.getSystemService(CameraManager::class.java), host.main, host.signals, host::refreshSearch)
            host.main.post {
                items = pages + listOfNotNull(torch, dnd) + controls
                host.refreshSearch()
            }
        }
        host.searchProvider(object : CatalogProvider() {
            override val category = Category("settings", "Settings")
            override val isAvailable get() = host.settings[ENABLED]
            override val catalog get() = items
        })
        host.settingsSection(SourcePage.Phone, Group(null, listOf(ENABLED, WRITE_ACCESS, DND_ACCESS)))
    }
}
