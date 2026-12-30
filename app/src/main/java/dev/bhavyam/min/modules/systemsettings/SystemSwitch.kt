package dev.bhavyam.min.modules.systemsettings

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/**
 * A setting switched right from its row: tapping flips it, the detail says how it is. [flip] returns
 * false when Android won't let min change it yet; then the page that allows it opens.
 */
internal class SystemSwitch(
    override val id: String,
    override val title: String,
    words: List<String>,
    glyph: Icons.Icon,
    private val state: () -> String,
    private val on: (() -> Boolean)? = null,
    private val allowPage: (Context) -> Intent,
    private val flip: () -> Boolean,
) : SearchItem {
    override val isLive get() = true
    override val isSwitch get() = on != null
    override val isOn get() = on?.invoke() == true
    override val detail get() = state()
    override val keys = (listOf(title, "Settings $title") + words).map(::SearchKey).toTypedArray()
    override val actions = listOf(
        ItemAction("toggle", "Switch", glyph, opens = false) { context, source ->
            if (!flip()) Launch.start(context, source, allowPage(context), TAG)
        },
    )

    companion object {
        private const val TAG = "min/settings"

        /** Auto-rotate: needs "Modify system settings". */
        fun autoRotate(context: Context): SystemSwitch {
            val resolver = context.contentResolver
            val on = { Settings.System.getInt(resolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1 }
            return SystemSwitch(
                "setting:auto_rotate", "Auto-rotate", listOf("rotation", "screen rotation", "rotate"), Icons.rotate,
                state = { if (on()) "On" else "Off" },
                on = on,
                allowPage = { Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.fromParts("package", it.packageName, null)) },
            ) {
                Settings.System.canWrite(context) && Settings.System.putInt(resolver, Settings.System.ACCELEROMETER_ROTATION, if (on()) 0 else 1)
            }
        }

        /** Ring → vibrate → silent → ring. Silent needs Do Not Disturb access. */
        fun ringer(audio: AudioManager): SystemSwitch = SystemSwitch(
            "setting:ringer", "Ringer", listOf("ring", "vibrate", "silent", "sound mode", "ringer mode"), Icons.vibrate,
            state = {
                when (audio.ringerMode) {
                    AudioManager.RINGER_MODE_SILENT -> "Silent"
                    AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
                    else -> "Ring"
                }
            },
            allowPage = { Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) },
        ) {
            val next = when (audio.ringerMode) {
                AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
                AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
                else -> AudioManager.RINGER_MODE_NORMAL
            }
            try {
                audio.ringerMode = next
                true
            } catch (_: SecurityException) {
                false
            }
        }
    }
}
