package dev.bhavyam.min.modules.systemsettings

import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import android.provider.Settings
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.Level
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/**
 * One of the phone's volumes (media, ring, notifications, alarms, calls) as a result with its own
 * level to drag, in the stream's own steps. The action mutes it or brings it back; the detail
 * reads how loud it is. Android won't let ring or notification volume change while Do Not Disturb
 * silences them: then the level simply stays.
 */
internal class VolumeLevel(
    private val audio: AudioManager,
    private val stream: Int,
    override val title: String,
    words: List<String>,
) : SearchItem, Level {
    private val min = audio.getStreamMinVolume(stream)
    private val max = audio.getStreamMaxVolume(stream)
    private var cachedAt = 0L
    private var cachedVol = 0
    private var cachedMuted = false

    private fun refreshCache() {
        val now = SystemClock.elapsedRealtime()
        if (cachedAt != 0L && now - cachedAt < CACHE_MS) return
        cachedAt = now
        cachedVol = audio.getStreamVolume(stream)
        cachedMuted = audio.isStreamMute(stream) || cachedVol == 0
    }

    override val id = "setting:volume:$stream"
    override val isLive get() = true
    override val detail: String
        get() {
            refreshCache()
            return if (cachedMuted) "Muted" else "${(levelOf(cachedVol) * PERCENT).toInt()}%"
        }
    override val keys = (listOf(title, "Settings $title") + words).map(::SearchKey).toTypedArray()
    override val level get() = this
    override val value: Float
        get() {
            refreshCache()
            return levelOf(cachedVol)
        }
    override val steps get() = max - min

    private fun levelOf(vol: Int) = if (max == min) 0f else (vol - min) / (max - min).toFloat()

    override fun set(value: Float): Boolean {
        try {
            val target = min + Math.round(value * (max - min))
            audio.setStreamVolume(stream, target, 0)
            cachedAt = SystemClock.elapsedRealtime()
            cachedVol = target
            cachedMuted = target == 0
        } catch (_: SecurityException) { // Do Not Disturb holds this stream silent
        }
        return true
    }

    override val actions = listOf(
        ItemAction("mute", "Mute", Icons.volume, opens = false) { _, _ ->
            try {
                audio.adjustStreamVolume(stream, AudioManager.ADJUST_TOGGLE_MUTE, 0)
                cachedAt = 0L
            } catch (_: SecurityException) {
            }
        },
        ItemAction("full", "Sound settings", Icons.open) { context, source ->
            Launch.start(context, source, Intent(Settings.ACTION_SOUND_SETTINGS), TAG)
        },
    )

    private companion object {
        const val PERCENT = 100
        const val CACHE_MS = 300L
        const val TAG = "min/settings"
    }
}
